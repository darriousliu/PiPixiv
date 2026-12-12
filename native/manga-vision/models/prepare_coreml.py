"""从相同的本地权重重建 iOS 18 Core ML 对照组和按通道压缩组。"""

import argparse
from pathlib import Path

import coremltools as ct
import numpy as np
import torch
from coremltools.optimize.coreml import OpLinearQuantizerConfig, OptimizationConfig, linear_quantize_weights
from prepare_ort import LOCK, Encoder, copy_inputs, digest
from transformers import RTDetrV2ForObjectDetection, VisionEncoderDecoderModel


class Detector(torch.nn.Module):
    def __init__(self, source):
        super().__init__()
        self.net = RTDetrV2ForObjectDetection.from_pretrained(
            source,
            local_files_only=True,
            anchor_image_size=[640, 640],
            attn_implementation="eager",
        )

    def forward(self, images):
        result = self.net(pixel_values=images)
        return result.logits, result.pred_boxes


class CachedDecoder(torch.nn.Module):
    """仅适配锁定的两层 BERT 解码器。每个裁切框必须使用新的 MLState。"""

    def __init__(self, decoder):
        super().__init__()
        self.decoder = decoder
        for name in ("keys", "values"):
            self.register_buffer(name, torch.zeros((2, 1, 12, 64, 64), dtype=torch.float16))

    @staticmethod
    def split(tensor):
        return tensor.reshape(1, -1, 12, 64).transpose(1, 2)

    def attend(self, block, x, key, value, mask=None):
        scores = (self.split(block.self.query(x)) / 8.0) @ key.transpose(-1, -2)
        if mask is not None:
            scores = scores + mask
        output = (scores.softmax(-1) @ value).transpose(1, 2).reshape(1, -1, 768)
        return block.output.LayerNorm(x + block.output.dense(output))

    def forward(self, ids, memory, position):
        embeddings = self.decoder.bert.embeddings
        x = embeddings.word_embeddings(ids) + embeddings.token_type_embeddings(torch.zeros_like(ids))
        x = embeddings.LayerNorm(x + embeddings.position_embeddings(position.view(1, 1)))
        indices = torch.arange(64, dtype=torch.int32)
        current = (indices == position).reshape(1, 1, 64, 1)
        mask = ((indices > position).float() * -10000.0).reshape(1, 1, 1, 64)
        keys, values = [], []
        for i, layer in enumerate(self.decoder.bert.encoder.layer):
            attention = layer.attention.self
            key = torch.where(current, self.split(attention.key(x)).half(), self.keys[i])
            value = torch.where(current, self.split(attention.value(x)).half(), self.values[i])
            keys.append(key)
            values.append(value)
            x = self.attend(layer.attention, x, key.float(), value.float(), mask)
            cross = layer.crossattention.self
            x = self.attend(
                layer.crossattention, x, self.split(cross.key(memory)), self.split(cross.value(memory))
            )
            x = layer.output.LayerNorm(layer.output.dense(layer.intermediate(x)) + x)
        self.keys[:] = torch.stack(keys)
        self.values[:] = torch.stack(values)
        return self.decoder.cls(x)[:, 0, :]


def convert(work, name, model, sample, inputs, precision, outputs=("result",)):
    model.eval()
    states = [
        ct.StateType(name=k, wrapped_type=ct.TensorType(shape=v.shape, dtype=np.float16))
        for k, v in model.named_buffers()
        if k in ("keys", "values")
    ]
    traced = torch.jit.trace(model, sample, strict=False, check_trace=False)
    converted = ct.convert(
        traced,
        convert_to="mlprogram",
        minimum_deployment_target=ct.target.iOS18,
        inputs=inputs,
        outputs=[ct.TensorType(name=key, dtype=np.float32) for key in outputs],
        compute_precision=precision,
        skip_model_load=True,
        states=states,
    )
    path = work / "coreml" / f"{name}.mlpackage"
    converted.save(str(path))
    config = OpLinearQuantizerConfig(
        mode="linear_symmetric",
        dtype="int8",
        granularity="per_channel",
        weight_threshold=2048,
    )
    original = ct.models.MLModel(str(path), skip_model_load=True)
    compact = linear_quantize_weights(original, config=OptimizationConfig(global_config=config))
    compact.save(str(work / "coreml-q8" / path.name))
    for kind in ("coreml", "coreml-q8"):
        package = work / kind / path.name
        weights = package / "Data" / "com.apple.CoreML" / "weights" / "weight.bin"
        if digest(weights) != LOCK["coreml"][kind][path.name]["weightsSha256"]:
            raise ValueError(f"{kind}/{path.name} 的权重已变化，需重测精度及内存")
        print(kind, path.name, sum(f.stat().st_size for f in package.rglob("*") if f.is_file()))


@torch.no_grad()
def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", type=Path, help="存放各模型子目录的本地路径")
    parser.add_argument("output", type=Path, help="尚不存在的输出目录")
    args = parser.parse_args()
    work = args.output.resolve()
    work.mkdir(parents=True, exist_ok=False)
    (work / "coreml").mkdir()
    (work / "coreml-q8").mkdir()
    torch.set_num_threads(4)
    detector = copy_inputs(
        args.models,
        work,
        "ogkalu/comic-text-and-bubble-detector",
        ["config.json", "model.safetensors"],
    )
    keep = {"linear", "gather", "gather_nd", "gather_along_axis", "resample"}
    precision = ct.transform.FP16ComputePrecision(op_selector=lambda op: op.op_type not in keep)
    page = torch.zeros((1, 3, 640, 640))
    convert(
        work,
        "detect",
        Detector(detector),
        (page,),
        [ct.TensorType(name="images", shape=page.shape)],
        precision,
        ("logits", "boxes"),
    )

    source = copy_inputs(args.models, work, "kha-white/manga-ocr-base", ["config.json", "pytorch_model.bin", "vocab.txt"])
    model = VisionEncoderDecoderModel.from_pretrained(
        source,
        local_files_only=True,
        attn_implementation="eager",
        weights_only=True,
    ).eval()
    image = torch.zeros((1, 3, 224, 224))
    encoder = Encoder(model.encoder).eval()
    memory = encoder(image)
    convert(
        work,
        "ocr-enc",
        encoder,
        (image,),
        [ct.TensorType(name="images", shape=image.shape)],
        ct.precision.FLOAT16,
    )
    features = ct.TensorType(name="memory", shape=memory.shape)
    convert(
        work,
        "kv",
        CachedDecoder(model.decoder),
        (torch.tensor([[2]], dtype=torch.int32), memory, torch.tensor([0], dtype=torch.int32)),
        [
            ct.TensorType(name="ids", shape=(1, 1), dtype=np.int32),
            features,
            ct.TensorType(name="position", shape=(1,), dtype=np.int32),
        ],
        ct.precision.FLOAT32,
    )


if __name__ == "__main__":
    main()
