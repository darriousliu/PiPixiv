"""使用锁定的 ORT 源码或预编译 SDK 构建漫画识别 JNI 桥。"""

import argparse
import hashlib
import json
import os
from pathlib import Path
import platform
import re
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent
WINDOWS = sys.platform == "win32"
MAC = sys.platform == "darwin"
CONFIG = "MinSizeRel"
NOTICES = ("LICENSE", "ThirdPartyNotices.txt")
RELEASES = "https://github.com/darriousliu/PiPixiv-ONNXRuntime/releases/download"


def run(*args, cwd=None):
    subprocess.run([str(arg) for arg in args], cwd=cwd, check=True)


def runtime_lock():
    lock = json.loads((ROOT / "runtime-lock.json").read_text(encoding="utf-8"))
    if lock["schemaVersion"] != 1 or not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", lock["ortVersion"]):
        raise ValueError("不支持的 ORT 清单或版本")
    if not re.fullmatch("[0-9a-f]{40}", lock["ortCommit"]):
        raise ValueError("无效的 ORT 源码提交")
    return lock


def source(cache):
    lock = runtime_lock()
    checkout = cache / ("ort-" + lock["ortCommit"][:8])
    if not checkout.exists():
        run("git", "clone", "--depth", "1", "--branch", "v" + lock["ortVersion"], "--single-branch",
            "https://github.com/microsoft/onnxruntime.git", checkout)
    revision = subprocess.check_output(["git", "-C", checkout, "rev-parse", "HEAD"], text=True).strip()
    if revision != lock["ortCommit"]:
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


def prebuilt_sdk(cache, sdk, android, arch, runtime):
    lock = runtime_lock()
    if not re.fullmatch("v" + re.escape(lock["ortVersion"]) + "-[0-9]+", lock["tag"]):
        raise ValueError("预编译 SDK 标签与 ORT 版本不匹配")
    config = (ROOT / "visual.config").read_text(encoding="utf-8").encode()
    if hashlib.sha256(config).hexdigest() != lock["runtimeConfigSha256"]:
        raise ValueError("精简算子配置已变化，请先更新 ORT SDK 或使用源码构建")

    system = "android" if android else {"darwin": "macos", "win32": "windows"}.get(sys.platform, sys.platform)
    filename = f"ort-{system}-{'x86_64' if arch == 'amd64' else arch}.zip"
    if filename not in lock["archives"]:
        raise ValueError(f"缺少 {filename}，请使用源码构建")
    entry = lock["archives"][filename]
    sha, size = entry["sha256"], entry["sizeBytes"]
    if not re.fullmatch("[0-9a-f]{64}", sha) or size <= 0:
        raise ValueError(f"{filename} 的 SHA-256 或大小无效")

    def verified(path):
        return path.is_file() and path.stat().st_size == size and hashlib.sha256(path.read_bytes()).hexdigest() == sha

    # 缓存仅保存原始 ZIP。每次重新校验、解包，避免复用被改写的头文件或动态库。
    archive = cache / "sdk" / sha / filename
    if not verified(archive):
        archive.parent.mkdir(parents=True, exist_ok=True)
        part = sdk / filename
        run("curl", "-fsSL", "--proto", "=https", "--retry", "3", "--connect-timeout", "30",
            "--max-time", "300", "--max-filesize", size, "-o", part, f"{RELEASES}/{lock['tag']}/{filename}")
        if not verified(part):
            raise ValueError(f"{filename} 大小或 SHA-256 与锁定清单不匹配")
        part.replace(archive)

    with ZipFile(archive) as package:
        members = [f"lib/{runtime}", *(f"notices/onnxruntime-{name}" for name in NOTICES)]
        if system == "windows":
            members.append("lib/onnxruntime.lib")
        headers = [path for path in package.namelist() if re.fullmatch(r"include/onnxruntime_\w+\.(h|inc)", path)]
        if "include/onnxruntime_cxx_api.h" not in headers:
            raise ValueError(f"{filename} 缺少 ORT C++ 头文件")
        package.extractall(sdk, members=members + headers)
    print(f"Verified ORT SDK {filename} ({lock['tag']})", flush=True)


def build_runtime(args, build, arch, generator, jobs):
    src = source(args.cache)
    python = toolchain(args.cache)
    flags = [
        "--config", CONFIG, "--update", "--build", "--parallel", jobs, "--targets", "onnxruntime",
        "--skip_tests", "--skip_submodule_sync", "--skip_pip_install", "--cmake_generator", generator,
        "--build_shared_lib", "--minimal_build", "--include_ops_by_config", ROOT / "visual.config",
        "--enable_reduced_operator_type_support", "--disable_ml_ops", "--disable_generation_ops",
        "--disable_rtti", "--no_telemetry", "--build_dir", build / "ort",
    ]
    defines = ["onnxruntime_BUILD_UNIT_TESTS=OFF", "CMAKE_POLICY_VERSION_MINIMUM=3.5",
               "onnxruntime_USE_KLEIDIAI=OFF"]
    if args.target == "android":
        flags += ["--android", "--android_abi", arch, "--android_api", "26",
                  "--android_sdk_path", args.sdk, "--android_ndk_path", args.ndk]
        defines += ["CMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384"]
    elif MAC:
        defines += ["CMAKE_OSX_DEPLOYMENT_TARGET=12.0", f"CMAKE_OSX_ARCHITECTURES={arch}"]
    run(python, src / "tools/ci_build/build.py", *flags, "--cmake_extra_defines", *defines, cwd=src)
    return src


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=["android", "desktop"])
    parser.add_argument("--cache", type=Path, required=True)
    parser.add_argument("--libs", type=Path, required=True)
    parser.add_argument("--notices", type=Path, required=True)
    parser.add_argument("--sdk", type=Path)
    parser.add_argument("--ndk", type=Path)
    parser.add_argument("--prebuilt", action="store_true", help="仅使用锁定的预编译 ORT SDK")
    args = parser.parse_args()
    android = args.target == "android"
    win = WINDOWS and not android
    mac = MAC and not android
    args.cache = args.cache.resolve()
    args.cache.mkdir(exist_ok=True, parents=True)
    arch = "arm64-v8a" if android else platform.machine().lower()
    build = args.cache / (args.target + "-" + arch)
    libs = args.libs.resolve()
    if android:
        libs /= arch
    libs.mkdir(exist_ok=True, parents=True)
    notices = args.notices.resolve()
    notices.mkdir(exist_ok=True, parents=True)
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
    if android:
        if not args.ndk or not args.sdk:
            parser.error("Android 构建需要 --sdk 和 --ndk")
        cmake += [f"-DCMAKE_TOOLCHAIN_FILE={args.ndk}/build/cmake/android.toolchain.cmake",
                  "-DANDROID_PLATFORM=android-26", f"-DANDROID_ABI={arch}", "-DANDROID_STL=c++_static"]
    elif mac:
        os.environ["MACOSX_DEPLOYMENT_TARGET"] = "12.0"
        cmake += ["-DCMAKE_OSX_DEPLOYMENT_TARGET=12.0", f"-DCMAKE_OSX_ARCHITECTURES={arch}"]
    elif win:
        cmake += ["-A", "x64"]
    suffix = ".dll" if win else ".dylib" if mac else ".so"
    prefix = "" if win else "lib"
    runtime = prefix + "onnxruntime" + suffix
    # Linux 的动态装载器按 SONAME 查找文件，发行目录不依赖符号链接。
    name = runtime + ".1" if sys.platform.startswith("linux") and not android else runtime
    with TemporaryDirectory(dir=args.cache) as tmp:
        if args.prebuilt:
            sdk = Path(tmp)
            prebuilt_sdk(args.cache, sdk, android, arch, name)
            include = sdk / "include"
            ort_dir = sdk / "lib"
            shutil.copyfile(ort_dir / name, libs / name)
            if not WINDOWS:
                (libs / name).chmod(0o755)
            shutil.copytree(sdk / "notices", notices, dirs_exist_ok=True)
        else:
            src = build_runtime(args, build, arch, generator, jobs)
            include = src / "include/onnxruntime/core/session"
            ort_dir = build / "ort" / CONFIG
            if win:
                ort_dir /= CONFIG
            shutil.copy2(ort_dir / runtime, libs / name)
            for notice in NOTICES:
                shutil.copyfile(src / notice, notices / ("onnxruntime-" + notice))
            if mac:
                run("install_name_tool", "-id", "@rpath/" + name, libs / name)
        if win:
            cmake += [f"-DORT_IMPORT_LIB={ort_dir}/onnxruntime.lib"]
        bridge_dir = build / "jni"
        run("cmake", "-S", ROOT, "-B", bridge_dir, *cmake, f"-DCMAKE_BUILD_TYPE={CONFIG}",
            f"-DORT_LIBRARY={libs / name}", f"-DORT_INCLUDE={include}")
        run("cmake", "--build", bridge_dir, "--config", CONFIG, "--parallel", jobs)
    bridge = prefix + "pipixiv_vision" + suffix
    shutil.copy2((bridge_dir / CONFIG if win else bridge_dir) / bridge, libs / bridge)
    # 已发布的运行库已裁剪和签名，保持其字节不变。
    for file in ([libs / bridge] if args.prebuilt else [libs / name, libs / bridge]):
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
