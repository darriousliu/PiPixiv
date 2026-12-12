"""校验已公开的模型 Release，仅将审核所需的固定清单写入主仓库。"""

import argparse
import hashlib
import json
import re
import shutil
import subprocess
from pathlib import Path

VISION = Path(__file__).resolve().parents[1] / "native/manga-vision"
REPO = "darriousliu/PiPixiv-Models"
TAG = re.compile(r"v[0-9]+\.[0-9]+\.[0-9]+")


def download(url):
    return subprocess.check_output([
        "curl", "-fsSL", "--proto", "=https", "--retry", "3", "--max-time", "90",
        "--max-filesize", "1048576", url,
    ])


def verify(release, tag, raw):
    if release["draft"] or release["prerelease"] or release["tag_name"] != tag:
        raise ValueError("只接受指定版本的公开稳定模型")
    assets = {a["name"]: a for a in release["assets"]}

    def check(name, size, sha256):
        asset = assets[name]
        if asset["state"] != "uploaded" or asset["size"] != size or asset["digest"] != "sha256:" + sha256:
            raise ValueError(f"{name} 与 GitHub 附件不一致")

    check("manifest.json", len(raw), hashlib.sha256(raw).hexdigest())
    data = json.loads(raw)
    config = (VISION / "visual.config").read_text(encoding="utf-8").encode()
    if data["schemaVersion"] != 1 or data["tag"] != tag:
        raise ValueError("模型版本或清单格式不匹配")
    if data["runtimeConfigSha256"] != hashlib.sha256(config).hexdigest():
        raise ValueError("精简算子发生变化，请先复核应用运行时")
    expected = {f"manga-{kind}-{platform}-v1.zip" for kind in ("detector", "ocr") for platform in ("ort", "coreml")}
    if data["archives"].keys() != expected or assets.keys() != expected | {"manifest.json"}:
        raise ValueError("模型附件集合不匹配")
    for name, file in data["archives"].items():
        check(name, file["sizeBytes"], file["sha256"])
    vocab = data["vocabulary"]
    if not re.fullmatch(r"https://huggingface\.co/kha-white/manga-ocr-base/resolve/[a-f0-9]{40}/vocab\.txt", vocab["url"]):
        raise ValueError("词表必须来自固定的 Manga OCR 提交")
    words = download(vocab["url"])
    if vocab["file"] != {"sizeBytes": len(words), "sha256": hashlib.sha256(words).hexdigest()}:
        raise ValueError("词表大小或摘要不匹配")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tag")
    tag = parser.parse_args().tag
    if not TAG.fullmatch(tag):
        parser.error("需要 vX.Y.Z 格式的版本标签")
    endpoint = f"repos/{REPO}/releases/tags/{tag}"
    # 优先复用本地或工作流的 GitHub 身份，避免共享网络的匿名 API 限额。
    if shutil.which("gh") and subprocess.run(
        ["gh", "auth", "status", "--hostname", "github.com"], capture_output=True
    ).returncode == 0:
        release = json.loads(subprocess.check_output(["gh", "api", endpoint]))
    else:
        release = json.loads(download(f"https://api.github.com/{endpoint}"))
    raw = download(f"https://github.com/{REPO}/releases/download/{tag}/manifest.json")
    verify(release, tag, raw)
    (VISION / "manifest.json").write_bytes(raw)
    print(f"已锁定 {REPO} {tag}")


if __name__ == "__main__":
    main()
