"""从社区固定提交下载视觉源文件。只处理清单中列出的文件，不执行远端代码。"""

import argparse
import hashlib
import json
from pathlib import Path
import subprocess
from concurrent.futures import ThreadPoolExecutor

ROOT = Path(__file__).resolve().parent
LOCK = json.loads((ROOT / "model-lock.json").read_text(encoding="utf-8"))


def valid(file, entry):
    if not file.is_file() or file.stat().st_size != entry["bytes"]:
        return False
    with file.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest() == entry["sha256"]


def fetch(root, repo, revision, entry):
    target = root / repo.split("/")[-1] / entry["file"]
    if valid(target, entry):
        return
    target.parent.mkdir(parents=True, exist_ok=True)
    part = target.with_suffix(target.suffix + ".part")
    url = f"https://huggingface.co/{repo}/resolve/{revision}/{entry['file']}"
    try:
        subprocess.run([
            "curl", "--fail", "--location", "--silent", "--show-error", "--retry", "4",
            "--retry-all-errors", "--connect-timeout", "20", "--max-time", "900",
            "--proto", "=https", "--proto-redir", "=https", "--max-filesize", str(entry["bytes"]),
            "--output", str(part), url,
        ], check=True)
        if not valid(part, entry):
            raise ValueError(f"{target.name} 与锁定的大小或 SHA-256 不一致")
        part.replace(target)
    finally:
        part.unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    output = parser.parse_args().directory
    with ThreadPoolExecutor(max_workers=3) as pool:
        tasks = [
            pool.submit(fetch, output, repo, source["revision"], entry)
            for repo, source in LOCK["sources"].items() for entry in source["files"]
        ]
        for task in tasks:
            task.result()
