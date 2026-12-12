"""从锁定的 ORT 源码构建漫画识别运行库和 JNI 桥，模型权重不参与应用构建。"""

import argparse
import os
from pathlib import Path
import platform
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parent
COMMIT = "fab30a46491a40f5e4c968b80e8a59acbbb91b53"
TAG = "v1.32.0"
WINDOWS = sys.platform == "win32"
MAC = sys.platform == "darwin"
CONFIG = "MinSizeRel"


def run(*args, cwd=None):
    subprocess.run([str(arg) for arg in args], cwd=cwd, check=True)


def source(cache):
    checkout = cache / ("ort-" + COMMIT[:8])
    if not checkout.exists():
        run("git", "clone", "--depth", "1", "--branch", TAG, "--single-branch",
            "https://github.com/microsoft/onnxruntime.git", checkout)
    revision = subprocess.check_output(["git", "-C", checkout, "rev-parse", "HEAD"], text=True).strip()
    if revision != COMMIT:
        raise ValueError("ONNX Runtime 源码版本不匹配")
    return checkout


def toolchain(cache):
    env = cache / "python"
    exe = env / ("Scripts/python.exe" if WINDOWS else "bin/python")
    if not exe.exists():
        run(sys.executable, "-m", "venv", env)
    requirements = ROOT / "requirements.txt"
    marker = env / "vision-requirements.txt"
    if not marker.exists() or marker.read_bytes() != requirements.read_bytes():
        run(exe, "-m", "pip", "install", "--disable-pip-version-check", "--require-hashes", "-r", requirements)
        shutil.copyfile(requirements, marker)
    os.environ["PATH"] = str(exe.parent) + os.pathsep + os.environ["PATH"]
    return exe


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=["android", "desktop"])
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--libs", type=Path, required=True)
    parser.add_argument("--notices", type=Path, required=True)
    parser.add_argument("--sdk", type=Path)
    parser.add_argument("--ndk", type=Path)
    args = parser.parse_args()
    android = args.target == "android"
    win = WINDOWS and not android
    mac = MAC and not android
    cache = args.cache.resolve()
    cache.mkdir(exist_ok=True, parents=True)
    src = source(cache)
    python = toolchain(cache)
    arch = "arm64-v8a" if android else platform.machine().lower()
    build = cache / (args.target + "-" + arch)
    libs = args.libs.resolve()
    if android:
        libs /= arch
    libs.mkdir(exist_ok=True, parents=True)
    notices = args.notices.resolve()
    notices.mkdir(exist_ok=True, parents=True)
    for name in ("LICENSE", "ThirdPartyNotices.txt"):
        shutil.copyfile(src / name, notices / ("onnxruntime-" + name))
    generator = "Ninja"
    if win:
        # 使用当前运行器实际安装的 Visual Studio，兼容 2022 与 2026。
        vswhere = Path(os.environ["ProgramFiles(x86)"]) / "Microsoft Visual Studio/Installer/vswhere.exe"
        vs = subprocess.check_output([vswhere, "-latest", "-products", "*", "-requires",
                                      "Microsoft.VisualStudio.Component.VC.Tools.x86.x64",
                                      "-property", "installationVersion"], text=True).strip()
        generator = "Visual Studio 18 2026" if vs.startswith("18.") else "Visual Studio 17 2022"
    jobs = os.environ.get("PIPIXIV_VISION_JOBS", str(min(os.cpu_count() or 2, 8)))
    cmake = ["-G", generator]
    flags = [
        "--config", CONFIG, "--update", "--build", "--parallel", jobs, "--targets", "onnxruntime",
        "--skip_tests", "--skip_submodule_sync", "--skip_pip_install", "--cmake_generator", generator,
        "--build_shared_lib", "--minimal_build", "--include_ops_by_config", ROOT / "visual.config",
        "--enable_reduced_operator_type_support", "--disable_ml_ops", "--disable_generation_ops",
        "--disable_rtti", "--no_telemetry", "--build_dir", build / "ort",
    ]
    defines = ["onnxruntime_BUILD_UNIT_TESTS=OFF", "CMAKE_POLICY_VERSION_MINIMUM=3.5",
               "onnxruntime_USE_KLEIDIAI=OFF"]
    if android:
        if not args.ndk or not args.sdk:
            parser.error("Android 构建需要 --sdk 和 --ndk")
        flags += ["--android", "--android_abi", arch, "--android_api", "26",
                  "--android_sdk_path", args.sdk, "--android_ndk_path", args.ndk]
        defines += ["CMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384"]
        cmake += [f"-DCMAKE_TOOLCHAIN_FILE={args.ndk}/build/cmake/android.toolchain.cmake",
                  "-DANDROID_PLATFORM=android-26", f"-DANDROID_ABI={arch}", "-DANDROID_STL=c++_static"]
    elif mac:
        os.environ["MACOSX_DEPLOYMENT_TARGET"] = "12.0"
        defines += ["CMAKE_OSX_DEPLOYMENT_TARGET=12.0", f"CMAKE_OSX_ARCHITECTURES={arch}"]
        cmake += ["-DCMAKE_OSX_DEPLOYMENT_TARGET=12.0", f"-DCMAKE_OSX_ARCHITECTURES={arch}"]
    elif win:
        cmake += ["-A", "x64"]
    run(python, src / "tools/ci_build/build.py", *flags, "--cmake_extra_defines", *defines, cwd=src)

    ort_dir = build / "ort" / CONFIG
    if win:
        ort_dir /= CONFIG
        cmake += [f"-DORT_IMPORT_LIB={ort_dir}/onnxruntime.lib"]
    suffix = ".dll" if win else ".dylib" if mac else ".so"
    prefix = "" if win else "lib"
    runtime = prefix + "onnxruntime" + suffix
    # Linux 的动态装载器按 SONAME 查找文件，发行目录不依赖符号链接。
    name = runtime + ".1" if sys.platform.startswith("linux") and not android else runtime
    shutil.copy2(ort_dir / runtime, libs / name)
    if mac:
        run("install_name_tool", "-id", "@rpath/" + name, libs / name)
    bridge_dir = build / "jni"
    run("cmake", "-S", ROOT, "-B", bridge_dir, *cmake, f"-DCMAKE_BUILD_TYPE={CONFIG}",
        f"-DORT_LIBRARY={libs / name}", f"-DORT_INCLUDE={src}/include/onnxruntime/core/session")
    run("cmake", "--build", bridge_dir, "--config", CONFIG, "--parallel", jobs)
    bridge = prefix + "pipixiv_vision" + suffix
    shutil.copy2((bridge_dir / CONFIG if win else bridge_dir) / bridge, libs / bridge)
    for file in (libs / name, libs / bridge):
        if mac:
            run("strip", "-x", file)
            run("codesign", "--force", "--sign", "-", file)
        elif android:
            strip = next((args.ndk / "toolchains/llvm/prebuilt").glob("*/bin/llvm-strip*"))
            run(strip, "--strip-unneeded", file)
        elif not win:
            run("strip", "--strip-unneeded", file)
        print(file.name, file.stat().st_size, flush=True)


if __name__ == "__main__":
    main()
