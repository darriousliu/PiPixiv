#include <jni.h>
#include <onnxruntime_cxx_api.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <unordered_map>
#include <vector>

namespace {

constexpr int kDetectorSide = 640;
constexpr int kRecognitionSide = 224;
constexpr int kMaxSide = 2560;
constexpr int kMaxTokens = 64;
constexpr int kVocabularySize = 6144;
constexpr int kMaxBoxes = 128;

void fail(JNIEnv* env, const char* type, const char* message) {
    if (env->ExceptionCheck()) return;
    jclass error = env->FindClass(type);
    if (!error || env->ExceptionCheck()) return;
    env->ThrowNew(error, message);
    env->DeleteLocalRef(error);
}

// 不向虚拟机传递第三方异常中的原始字节，也不让 C++ 异常越过 JNI 边界。
template <typename Result, typename F>
Result guarded(JNIEnv* env, const char* stage, F fn) {
    try {
        return fn();
    } catch (const std::invalid_argument&) {
        fail(env, "java/lang/IllegalArgumentException", "Invalid vision input");
    } catch (const std::bad_alloc&) {
        fail(env, "java/lang/OutOfMemoryError", "Vision allocation failed");
    } catch (...) {
        fail(env, "java/lang/IllegalStateException", stage);
    }
    return Result{};
}

struct Bytes {
    const uint8_t* data;
    size_t size;

    Bytes(JNIEnv* env, jobject buffer, jlong limit) {
        if (!buffer) throw std::invalid_argument("buffer");
        const auto count = env->GetDirectBufferCapacity(buffer);
        if (env->ExceptionCheck() || count <= 0 || count > limit) throw std::invalid_argument("size");
        data = static_cast<const uint8_t*>(env->GetDirectBufferAddress(buffer));
        if (env->ExceptionCheck() || !data) throw std::invalid_argument("address");
        size = static_cast<size_t>(count);
    }
};

Ort::SessionOptions options() {
    Ort::SessionOptions result;
    result.SetIntraOpNumThreads(4);
    result.SetInterOpNumThreads(1);
    // 动态长度解码不为每个前缀建立内存模式，也不长期持有检测器的最大工作区。
    result.DisableMemPattern();
    result.DisableCpuMemArena();
    result.SetGraphOptimizationLevel(GraphOptimizationLevel::ORT_DISABLE_ALL);
    result.AddConfigEntry("session.intra_op.allow_spinning", "0");
    result.AddConfigEntry("session.inter_op.allow_spinning", "0");
    result.AddConfigEntry("session.load_model_format", "ORT");
    // 使用默认的模型字节复制语义，构造结束后不再依赖 JVM 缓冲区。
    return result;
}

struct Models {
    Ort::Env environment{ORT_LOGGING_LEVEL_WARNING, "PiPixiv"};
    Ort::MemoryInfo cpu = Ort::MemoryInfo::CreateCpu(OrtArenaAllocator, OrtMemTypeDefault);
    Ort::SessionOptions settings = options();
    Ort::Session detector;
    Ort::Session encoder;
    Ort::Session decoder;

    Models(Bytes detection, Bytes enc, Bytes dec)
        : detector(environment, detection.data, detection.size, settings),
          encoder(environment, enc.data, enc.size, settings),
          decoder(environment, dec.data, dec.size, settings) {}
};

// 仅向 Kotlin 暴露会话编号，拒绝过期或已释放的编号。执行中由局部引用持有模型。
std::mutex sessionsMutex;
std::unordered_map<jlong, std::shared_ptr<Models>> sessions;
jlong nextId = 1;

std::shared_ptr<Models> session(jlong id) {
    std::lock_guard<std::mutex> guard(sessionsMutex);
    return sessions.at(id);
}

struct Image {
    Bytes pixels;
    int width;
    int height;

    Image(JNIEnv* env, jobject source, int w, int h)
        : pixels(env, source, 4LL * kMaxSide * kMaxSide), width(w), height(h) {
        if (w < 1 || h < 1 || w > kMaxSide || h > kMaxSide || pixels.size != 4ULL * w * h) {
            throw std::invalid_argument("image");
        }
    }

    // 输入固定为小端 ARGB 整数，透明像素合成到白底，避免黑色边缘干扰文字。
    float channel(int x, int y, int c) const {
        const auto* p = pixels.data + (y * width + x) * 4;
        return 255.f + (static_cast<float>(p[2 - c]) - 255.f) * (p[3] / 255.f);
    }

    // 与验证样本一致，半像素中心对齐、双线性插值，检测输入 RGB，识别输入三通道灰度。
    std::vector<float> resize(int left, int top, int right, int bottom, int side, bool gray) const {
        if (left < 0 || top < 0 || right > width || bottom > height || left >= right || top >= bottom) {
            throw std::invalid_argument("crop");
        }
        const int plane = side * side;
        std::vector<float> output(3 * plane);
        auto coordinate = [side](int position, int start, int end) {
            return std::clamp(start + (position + 0.5f) * (end - start) / side - 0.5f,
                              static_cast<float>(start), static_cast<float>(end - 1));
        };
        for (int y = 0; y < side; ++y) {
            const float sy = coordinate(y, top, bottom);
            const int y0 = static_cast<int>(sy), y1 = std::min(y0 + 1, bottom - 1);
            const float fy = sy - y0;
            for (int x = 0; x < side; ++x) {
                const float sx = coordinate(x, left, right);
                const int x0 = static_cast<int>(sx), x1 = std::min(x0 + 1, right - 1);
                const float fx = sx - x0;
                const int index = y * side + x;
                float rgb[3];
                for (int c = 0; c < 3; ++c) {
                    const float a = channel(x0, y0, c) * (1 - fx) + channel(x1, y0, c) * fx;
                    const float b = channel(x0, y1, c) * (1 - fx) + channel(x1, y1, c) * fx;
                    rgb[c] = a * (1 - fy) + b * fy;
                    if (!gray) output[c * plane + index] = rgb[c] / 255.f;
                }
                if (gray) {
                    const float value = (0.299f * rgb[0] + 0.587f * rgb[1] + 0.114f * rgb[2]) / 127.5f - 1;
                    for (int c = 0; c < 3; ++c) output[c * plane + index] = value;
                }
            }
        }
        return output;
    }
};

Ort::Value inputImage(Models& m, std::vector<float>& input, int side) {
    const int64_t shape[] = {1, 3, side, side};
    return Ort::Value::CreateTensor<float>(m.cpu, input.data(), input.size(), shape, 4);
}

template <typename T>
const T* outputData(const Ort::Value& value, ONNXTensorElementDataType type, size_t count) {
    const auto info = value.GetTensorTypeAndShapeInfo();
    if (info.GetElementType() != type || info.GetElementCount() != count) {
        throw std::runtime_error("Unexpected model output");
    }
    return value.GetTensorData<T>();
}

std::vector<float> detect(Models& m, const Image& image) {
    auto input = image.resize(0, 0, image.width, image.height, kDetectorSide, false);
    int64_t size[] = {kDetectorSide, kDetectorSide};
    const int64_t shape[] = {1, 2};
    const char* inputs[] = {"images", "orig_target_sizes"};
    const char* outputs[] = {"labels", "boxes", "scores"};
    Ort::Value values[] = {
        inputImage(m, input, kDetectorSide),
        Ort::Value::CreateTensor<int64_t>(m.cpu, size, 2, shape, 2)
    };
    auto result = m.detector.Run(Ort::RunOptions{}, inputs, values, 2, outputs, 3);
    constexpr int count = 300;
    const auto* labels = outputData<int64_t>(result[0], ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64, count);
    const auto* boxes = outputData<float>(result[1], ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, 4 * count);
    const auto* scores = outputData<float>(result[2], ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, count);
    std::vector<float> found;
    for (int i = 0; i < count && found.size() < kMaxBoxes * 5; ++i) {
        // 类别 0 是外层气泡，1 和 2 才是气泡内外的文字。
        if ((labels[i] != 1 && labels[i] != 2) || !std::isfinite(scores[i]) || scores[i] < 0.5f) continue;
        const auto* box = boxes + 4 * i;
        std::array<float, 4> rect{};
        for (int c = 0; c < 4; ++c) rect[c] = std::clamp(box[c] / kDetectorSide, 0.f, 1.f);
        if (!(rect[2] > rect[0] && rect[3] > rect[1])) continue;
        found.insert(found.end(), rect.begin(), rect.end());
        found.push_back(scores[i]);
    }
    return found;
}

std::vector<jint> recognize(Models& m, const Image& image, int l, int t, int r, int b) {
    auto input = image.resize(l, t, r, b, kRecognitionSide, true);
    const char* encoderName = "src";
    const char* outputName = "result";
    auto img = inputImage(m, input, kRecognitionSide);
    auto memory = m.encoder.Run(Ort::RunOptions{}, &encoderName, &img, 1, &outputName, 1);
    const char* names[] = {"ids", "memory"};
    Ort::Value values[] = {Ort::Value(nullptr), std::move(memory[0])};
    std::array<int64_t, kMaxTokens> ids{2};
    std::vector<jint> tokens;
    for (int64_t n = 1; n <= kMaxTokens; ++n) {
        const int64_t shape[] = {1, n};
        values[0] = Ort::Value::CreateTensor<int64_t>(m.cpu, ids.data(), n, shape, 2);
        auto output = m.decoder.Run(Ort::RunOptions{}, names, values, 2, &outputName, 1);
        const auto* logits = outputData<float>(output[0], ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, kVocabularySize);
        const auto best = std::max_element(logits, logits + kVocabularySize);
        if (!std::isfinite(*best)) throw std::runtime_error("Invalid OCR logits");
        const auto token = static_cast<jint>(best - logits);
        if (token == 3) break;
        tokens.push_back(token);
        if (n < kMaxTokens) ids[n] = token;
    }
    return tokens;
}

}  // 匿名命名空间

#define VISION_JNI(method) Java_com_mrl_pixiv_common_repository_manga_MangaOrt_##method

extern "C" JNIEXPORT jlong JNICALL VISION_JNI(nativeOpen)(
        JNIEnv* env, jobject, jobject detector, jobject encoder, jobject decoder) {
    return guarded<jlong>(env, "Unable to initialize manga models", [&] {
        const Bytes detection(env, detector, 32LL << 20);
        const Bytes enc(env, encoder, 128LL << 20);
        const Bytes dec(env, decoder, 48LL << 20);
        auto models = std::make_shared<Models>(detection, enc, dec);
        std::lock_guard<std::mutex> guard(sessionsMutex);
        const auto id = nextId++;
        sessions.emplace(id, std::move(models));
        return id;
    });
}

extern "C" JNIEXPORT void JNICALL VISION_JNI(nativeClose)(JNIEnv* env, jobject, jlong id) {
    guarded<int>(env, "Unable to release manga models", [&] {
        std::lock_guard<std::mutex> guard(sessionsMutex);
        sessions.erase(id);
        return 0;
    });
}

extern "C" JNIEXPORT jfloatArray JNICALL VISION_JNI(nativeDetect)(
        JNIEnv* env, jobject, jlong id, jobject pixels, jint width, jint height) {
    return guarded<jfloatArray>(env, "Manga detection failed", [&]() -> jfloatArray {
        const auto result = detect(*session(id), Image(env, pixels, width, height));
        const auto size = static_cast<jsize>(result.size());
        auto array = env->NewFloatArray(size);
        if (env->ExceptionCheck() || !array) return nullptr;
        if (size) env->SetFloatArrayRegion(array, 0, size, result.data());
        return env->ExceptionCheck() ? nullptr : array;
    });
}

extern "C" JNIEXPORT jintArray JNICALL VISION_JNI(nativeRecognize)(
        JNIEnv* env, jobject, jlong id, jobject pixels, jint width, jint height,
        jint left, jint top, jint right, jint bottom) {
    return guarded<jintArray>(env, "Manga OCR failed", [&]() -> jintArray {
        const auto result = recognize(*session(id), Image(env, pixels, width, height), left, top, right, bottom);
        const auto size = static_cast<jsize>(result.size());
        auto array = env->NewIntArray(size);
        if (env->ExceptionCheck() || !array) return nullptr;
        if (size) env->SetIntArrayRegion(array, 0, size, result.data());
        return env->ExceptionCheck() ? nullptr : array;
    });
}
