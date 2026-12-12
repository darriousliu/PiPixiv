"""确认应用使用的清单与同一标签的四个 Release 附件一致。"""

import argparse
import hashlib
import json
import re
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parent


def verify(folder, catalog, tag):
    text = catalog.read_text(encoding="utf-8")
    if f'const val tag = "{tag}"' not in text:
        raise ValueError("模型清单版本与发布标签不一致")
    source = json.loads((ROOT / "model-lock.json").read_text(encoding="utf-8"))["sources"]["kha-white/manga-ocr-base"]
    words = next(e for e in source["files"] if e["file"] == "vocab.txt")
    url = f"https://huggingface.co/kha-white/manga-ocr-base/resolve/{source['revision']}/vocab.txt"
    for value in (url, words["sha256"], str(words["bytes"]) + "L"):
        if value not in text:
            raise ValueError("社区词表地址或摘要不匹配")
    expected = {
        "manga-detector-ort-v1.zip": {"detect.ort"},
        "manga-ocr-ort-v1.zip": {"ocr-enc.ort", "ocr-dec.ort"},
        "manga-detector-coreml-v1.zip": {"detect.mlpackage"},
        "manga-ocr-coreml-v1.zip": {"ocr-enc.mlpackage", "kv.mlpackage"},
    }
    rows = re.findall(r'MangaModelArchive\("([^"]+)", (\d+)L, "([0-9a-f]{64})"\)', text)
    if len(rows) != len(expected) or set(r[0] for r in rows) != expected.keys():
        raise ValueError("模型清单不完整")
    if {p.name for p in folder.glob("*.zip")} != expected.keys():
        raise ValueError("发布附件缺失或多余")
    for name, size, sha in rows:
        path = folder / name
        with path.open("rb") as f:
            if path.stat().st_size != int(size) or hashlib.file_digest(f, "sha256").hexdigest() != sha:
                raise ValueError(f"{name} 大小或 SHA-256 不一致")
        with ZipFile(path) as archive:
            names = set(archive.namelist())
            entries = {"NOTICE.txt", "LICENSE.txt"}
            for component in expected[name]:
                if component.endswith(".ort"):
                    entries.add(component)
                else:
                    for file in ("Manifest.json", "Data/com.apple.CoreML/model.mlmodel", "Data/com.apple.CoreML/weights/weight.bin"):
                        entries.add(f"{component}/{file}")
            if names != entries or len(archive.infolist()) != len(entries) or archive.testzip():
                raise ValueError(f"{name} 文件清单或 CRC 不一致")
        print(f"{tag}  {name}  {sha}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", type=Path)
    parser.add_argument("catalog", type=Path)
    parser.add_argument("tag")
    args = parser.parse_args()
    verify(args.folder, args.catalog, args.tag)
