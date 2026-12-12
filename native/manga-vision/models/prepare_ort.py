"""从本地锁定的权重构建漫画视觉模型并校验精简运行库的算子清单。"""

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

import torch
from onnxruntime.quantization import QuantType, quantize_dynamic
from onnxruntime.tools.ort_format_model import create_config_from_models
from transformers import VisionEncoderDecoderModel

ROOT = Path(__file__).resolve().parent
LOCK = json.loads((ROOT / "model-lock.json").read_text(encoding="utf-8"))


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def copy_inputs(models, work, repo, names):
    directory = repo.split("/")[-1]
    target = work / directory
    target.mkdir()
    entries = {r["file"]: r for r in LOCK["sources"][repo]["files"]}
    for name in names:
        path = models / directory / name
        if digest(path) != entries[name]["sha256"]:
            raise ValueError(f"{repo}/{name} 与锁定版本不符")
        # 只把校验过的文件交给加载器，避免同目录下其他格式的权重被优先选中。
        shutil.copyfile(path, target / name)
    return target


class Encoder(torch.nn.Module):
    def __init__(self, encoder):
        super().__init__()
        self.m = encoder

    def forward(self, src):
        return self.m(src, return_dict=False)[0]


class Decoder(torch.nn.Module):
    def __init__(self, model):
        super().__init__()
        self.m = model.decoder

    def forward(self, ids, memory):
        output = self.m(input_ids=ids, encoder_hidden_states=memory, use_cache=False, return_dict=False)[0]
        return output[:, -1, :]


def export(work, key, module, args, names, axes):
    source = work / f"{key}.onnx"
    torch.onnx.export(
        module.eval(),
        args,
        str(source),
        input_names=names,
        output_names=["result"],
        dynamic_axes=axes,
        opset_version=17,
        dynamo=False,
        do_constant_folding=True,
    )
    quantize_dynamic(
        str(source),
        str(work / "int8" / source.name),
        op_types_to_quantize=["MatMul", "Gemm", "Gather"],
        weight_type=QuantType.QInt8,
        per_channel=True,
        extra_options={"MatMulConstBOnly": True},
    )


@torch.no_grad()
def export_ocr(models, work):
    source = copy_inputs(models, work, "kha-white/manga-ocr-base", ["config.json", "pytorch_model.bin", "vocab.txt"])
    model = VisionEncoderDecoderModel.from_pretrained(
        source, local_files_only=True, weights_only=True, attn_implementation="eager"
    ).eval()
    encoder = Encoder(model.encoder)
    sample = torch.rand((1, 3, 224, 224))
    export(work, "ocr-enc", encoder, (sample,), ["src"], {})
    ids = torch.tensor([[2, 31, 54, 10, 9]])
    export(work, "ocr-dec", Decoder(model), (ids, encoder(sample)), ["ids", "memory"], {"ids": {1: "prefix"}})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("models", type=Path, help="存放各模型子目录的本地路径")
    parser.add_argument("output", type=Path, help="尚不存在的输出目录")
    args = parser.parse_args()
    torch.set_num_threads(4)
    torch.manual_seed(0)
    work = args.output.resolve()
    work.mkdir(parents=True, exist_ok=False)
    (work / "int8").mkdir()
    name = "detector-v4-s_int8.onnx"
    source = copy_inputs(args.models, work, "ogkalu/comic-text-and-bubble-detector", [name])
    shutil.copyfile(source / name, work / "int8" / "detect.onnx")
    export_ocr(args.models, work)
    for expected in LOCK["intermediate"]:
        path = work / "int8" / expected["file"]
        if digest(path) != expected["sha256"]:
            raise ValueError(f"{path.name} 与实测 ONNX 不同，请复核工具版本和导出参数")
    output = work / "ort"
    subprocess.run(
        [
            sys.executable,
            "-m",
            "onnxruntime.tools.convert_onnx_models_to_ort",
            str(work / "int8"),
            "--output_dir",
            str(output),
            "--optimization_style",
            "Fixed",
            "--enable_type_reduction",
            "--target_platform",
            "arm",
        ],
        env={**os.environ, "ORT_CONVERT_ONNX_MODELS_TO_ORT_OPTIMIZATION_LEVEL": "extended"},
        check=True,
    )
    visual = ["detect", "ocr-enc", "ocr-dec"]
    for key in visual:
        (output / f"{key}.extended.ort").rename(output / f"{key}.ort")
    config = output / "visual.config"
    create_config_from_models([output / f"{k}.ort" for k in sorted(visual)], config, True)
    lines = [line for line in config.read_text(encoding="utf-8").splitlines() if not line.startswith("#")]
    text = "".join(f"# {k}.ort\n" for k in sorted(visual)) + "\n".join(lines) + "\n"
    config.write_text(text, encoding="utf-8")
    if text != (ROOT.parent / config.name).read_text(encoding="utf-8"):
        raise ValueError("算子或类型发生变化，须复核后重编运行时")


if __name__ == "__main__":
    main()
