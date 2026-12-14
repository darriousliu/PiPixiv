#!/usr/bin/env python3
"""从 GitHub Releases 与仓库 iOS 配置生成 AltStore / SideStore / LiveContainer 软件源 JSON。"""

from __future__ import annotations

import argparse
import json
import os
import plistlib
import re
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

REPO = "darriousliu/PiPixiv"
DEFAULT_BRANCH = "master"
SOURCE_IDENTIFIER = "com.mrl.pixiv.source"
SOURCE_NAME = "PiPixiv"
SOURCE_SUBTITLE = "Open-source cross-platform third-party Pixiv client"
SOURCE_DESCRIPTION = (
    "Official AltStore / SideStore / LiveContainer source for PiPixiv — "
    "an open-source third-party Pixiv client built with Compose Multiplatform. "
    "Browse illustrations, manga, UGOIRA animations, and novels with AI translation, "
    "multi-account support, and ECH networking."
)
APP_SUBTITLE = "Open-source third-party Pixiv client"
APP_DESCRIPTION = (
    "PiPixiv is an open-source third-party Pixiv client built with Compose Multiplatform.\n\n"
    "• Illustrations, Manga & UGOIRA: Browse recommendations, rankings, following feeds, "
    "and animations with original-quality and batch downloads.\n"
    "• Novel Reader & AI Translation: Immersive reader with series TOC, bookmarks, TXT export, "
    "and streaming AI translation (OpenAI, Claude, Gemini & compatible APIs).\n"
    "• Multi-Account & Networking: Instant account switching, OAuth / Token / Cookie login, "
    "ECH support, proxy settings, and built-in network check.\n"
    "• Adaptive UI: Material 3 Expressive design with customizable themes, dark mode, and 13 languages.\n\n"
    f"Source code: https://github.com/{REPO}"
)
WEBSITE_URL = "https://pipixiv.com"
TINT_COLOR = "#1689DD"
CATEGORY = "entertainment"
DEVELOPER_NAME = "darriousliu"

# 自 v2.4.0 起，iOS 包的 CFBundleShortVersionString 与 CFBundleVersion 开始与正式版本同步，
# 此前版本（v2.0.0–v2.3.0）内部版本号均为 1.0 (1)，无法通过 SideStore 版本校验。
MIN_SUPPORTED_IOS_VERSION = (2, 4, 0)

SEMVER_TAG_RE = re.compile(r"^v(\d+)\.(\d+)\.(\d+)$")
SHA256_DIGEST_RE = re.compile(r"^sha256:([0-9a-fA-F]{64})$")
HEADING_RE = re.compile(r"^ {0,3}#{1,6}[ \t]+(.+?)\s*#*\s*$")
DIVIDER_RE = re.compile(r"^\s*(?:[-_*]\s*){3,}$")
SKIP_HEADING_RE = re.compile(
    r"^(?:\W+)?(?:下载|Downloads?|Issue\s*(?:处理情况|Status))\b",
    re.IGNORECASE,
)
ENGLISH_ONLY_HEADING_RE = re.compile(r"^(?:\W+)?English\s*$", re.IGNORECASE)
CHANGELOG_LINE_RE = re.compile(
    r"^\s*(?:\*\*)?(?:完整变更(?:\s*/\s*Full Changelog)?|Full Changelog)(?!\w)",
    re.IGNORECASE,
)
MARKDOWN_LINK_RE = re.compile(r"\[([^\]\n]+)\]\((https?://(?:[^()\s]|\([^()\s]*\))+)\)")
BOLD_RE = re.compile(r"\*\*([^*\n]+)\*\*")
INLINE_CODE_RE = re.compile(r"`([^`\n]+)`")
BULLET_RE = re.compile(r"^(\s*)[-*+][ \t]+(.*)$")
PLIST_STRINGS_LINE_RE = re.compile(r'^\s*"([^"]+)"\s*=\s*"((?:\\.|[^"\\])*)"\s*;')
DEPLOYMENT_TARGET_RE = re.compile(r"IPHONEOS_DEPLOYMENT_TARGET\s*=\s*([0-9.]+)\s*;")

RAW_BASE_URL = f"https://raw.githubusercontent.com/{REPO}/{DEFAULT_BRANCH}"
ICON_PATH = "iosApp/iosApp/Assets.xcassets/AppIcon.appiconset/app-icon-1024.png"
SCREENSHOT_SPECS = [
    ("web/assets/screenshots/en/ranking.jpg", 1000, 2172),
    ("web/assets/screenshots/en/detail.jpg", 1000, 2172),
    ("web/assets/screenshots/zh/novel.jpg", 1000, 2172),
    ("web/assets/screenshots/en/search.jpg", 1000, 2172),
    ("web/assets/screenshots/en/network.jpg", 1000, 2172),
]


def parse_semver_tag(tag: str) -> tuple[int, int, int] | None:
    """解析形如 vX.Y.Z 的稳定版本标签。"""
    match = SEMVER_TAG_RE.match(tag.strip())
    if not match:
        return None
    return int(match.group(1)), int(match.group(2)), int(match.group(3))


def compute_build_version(version_tuple: tuple[int, int, int]) -> str:
    """按项目既有规则（X.Y.Z -> X*10000 + Y*100 + Z）推算构建号。"""
    major, minor, patch = version_tuple
    return str(major * 10000 + minor * 100 + patch)


def git_show_text(repo_root: Path, rev_path: str) -> str | None:
    """读取指定 Git 对象中的文本内容，失败时返回 None。"""
    try:
        result = subprocess.run(
            ["git", "show", rev_path],
            cwd=repo_root,
            capture_output=True,
            text=True,
            check=False,
        )
    except OSError:
        return None
    if result.returncode != 0:
        return None
    return result.stdout


def parse_xcconfig(text: str) -> dict[str, str]:
    """解析 Config.xcconfig 中的简单键值对。"""
    values: dict[str, str] = {}
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line or line.startswith("//") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        values[key.strip()] = value.strip()
    return values


def resolve_xcconfig_vars(value: str, variables: dict[str, str]) -> str:
    """展开 $(VAR) 形式的 xcconfig 变量引用。"""
    return re.sub(r"\$\(([^)]+)\)", lambda m: variables.get(m.group(1), ""), value)


def read_ios_metadata(repo_root: Path) -> tuple[str, str, dict[str, str]]:
    """读取仓库当前 iOS Bundle ID、最低系统版本及隐私权限说明。"""
    xcconfig_path = repo_root / "iosApp/Configuration/Config.xcconfig"
    xcconfig = parse_xcconfig(xcconfig_path.read_text(encoding="utf-8"))
    bundle_id = resolve_xcconfig_vars(
        xcconfig.get("PRODUCT_BUNDLE_IDENTIFIER", "com.mrl.pixiv.PiPixiv"),
        xcconfig,
    )

    pbxproj_path = repo_root / "iosApp/PiPixiv.xcodeproj/project.pbxproj"
    pbxproj_text = pbxproj_path.read_text(encoding="utf-8")
    deployment_match = DEPLOYMENT_TARGET_RE.search(pbxproj_text)
    min_os_version = deployment_match.group(1) if deployment_match else "18.0"

    localized_strings: dict[str, str] = {}
    strings_path = repo_root / "iosApp/iosApp/en.lproj/InfoPlist.strings"
    if strings_path.is_file():
        for line in strings_path.read_text(encoding="utf-8").splitlines():
            match = PLIST_STRINGS_LINE_RE.match(line)
            if match:
                key, value = match.group(1), match.group(2)
                localized_strings[key] = value.replace(r"\"", '"').replace(r"\\", "\\")

    info_plist_path = repo_root / "iosApp/iosApp/Info.plist"
    with info_plist_path.open("rb") as fh:
        info_plist = plistlib.load(fh)

    privacy: dict[str, str] = {}
    for key in sorted(info_plist):
        if key.endswith("UsageDescription"):
            raw_value = str(info_plist[key])
            privacy[key] = localized_strings.get(key, raw_value)

    return bundle_id, min_os_version, privacy


def read_tag_ios_version_info(
    repo_root: Path,
    tag: str,
    version_tuple: tuple[int, int, int],
    default_min_os: str,
) -> tuple[str, str]:
    """优先从对应 Git 标签读取构建号与最低系统版本，不可用时回退至约定值。"""
    build_version = compute_build_version(version_tuple)
    xcconfig_text = git_show_text(repo_root, f"{tag}:iosApp/Configuration/Config.xcconfig")
    if xcconfig_text:
        parsed = parse_xcconfig(xcconfig_text)
        if parsed.get("CURRENT_PROJECT_VERSION"):
            build_version = parsed["CURRENT_PROJECT_VERSION"]

    min_os = default_min_os
    pbxproj_text = git_show_text(repo_root, f"{tag}:iosApp/PiPixiv.xcodeproj/project.pbxproj")
    if pbxproj_text:
        match = DEPLOYMENT_TARGET_RE.search(pbxproj_text)
        if match:
            min_os = match.group(1)

    return build_version, min_os


def clean_inline_markdown(text: str) -> str:
    """将常见 Markdown 行内语法转为适合在 SideStore / LiveContainer 中展示的纯文本。"""
    text = MARKDOWN_LINK_RE.sub(r"\1", text)
    text = BOLD_RE.sub(r"\1", text)
    text = INLINE_CODE_RE.sub(r"\1", text)
    return text.strip()


def clean_release_notes(body: str | None, fallback: str) -> str:
    """清理 GitHub Release 正文中的下载表与 Issue 表格，保留中英文更新要点。"""
    if not body:
        return fallback

    normalized = body.replace("\r\n", "\n").replace("\r", "\n")
    out_lines: list[str] = []
    skip_section = False

    for raw_line in normalized.split("\n"):
        line = raw_line.rstrip()
        heading_match = HEADING_RE.match(line)
        if heading_match:
            heading_text = clean_inline_markdown(heading_match.group(1))
            if SKIP_HEADING_RE.match(heading_text):
                skip_section = True
                continue
            skip_section = False
            if ENGLISH_ONLY_HEADING_RE.match(heading_text):
                continue
            if out_lines and out_lines[-1] != "":
                out_lines.append("")
            out_lines.append(heading_text)
            continue

        if DIVIDER_RE.match(line):
            skip_section = False
            while out_lines and out_lines[-1] in ("", "────────"):
                out_lines.pop()
            if out_lines:
                out_lines.extend(["", "────────", ""])
            continue

        if skip_section:
            continue

        if CHANGELOG_LINE_RE.match(line):
            continue

        stripped = line.strip()
        if not stripped:
            if out_lines and out_lines[-1] != "":
                out_lines.append("")
            continue

        # 跳过正文中可能残留的 Markdown 表格或引用注脚。
        if stripped.startswith("|") or stripped.startswith(">"):
            continue

        bullet_match = BULLET_RE.match(line)
        if bullet_match:
            indent = bullet_match.group(1)
            content = clean_inline_markdown(bullet_match.group(2))
            if content:
                out_lines.append(f"{indent}• {content}")
            continue

        cleaned = clean_inline_markdown(line)
        if cleaned:
            out_lines.append(cleaned)

    while out_lines and out_lines[-1] in ("", "────────"):
        out_lines.pop()
    while out_lines and out_lines[0] in ("", "────────"):
        out_lines.pop(0)

    result = "\n".join(out_lines).strip()
    return result or fallback


def fetch_github_releases(repo: str, token: str | None) -> list[dict[str, Any]]:
    """分页拉取 GitHub 仓库的全部正式 Release。"""
    headers = {
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "pipixiv-altstore-source-generator",
    }
    if token:
        headers["Authorization"] = f"Bearer {token}"

    releases: list[dict[str, Any]] = []
    for page in range(1, 11):
        url = f"https://api.github.com/repos/{repo}/releases?per_page=100&page={page}"
        request = urllib.request.Request(url, headers=headers)
        try:
            with urllib.request.urlopen(request, timeout=30) as response:
                batch = json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"请求 GitHub Releases 失败（HTTP {exc.code}）：{detail}") from exc
        if not isinstance(batch, list) or not batch:
            break
        releases.extend(batch)
        if len(batch) < 100:
            break

    return releases


def extract_sha256(asset: dict[str, Any]) -> str | None:
    """从 GitHub Release 附件的 digest 字段提取小写 SHA-256 哈希。"""
    digest = asset.get("digest")
    if not isinstance(digest, str):
        return None
    match = SHA256_DIGEST_RE.match(digest.strip())
    if not match:
        return None
    return match.group(1).lower()


def build_source(
    repo_root: Path,
    releases: list[dict[str, Any]],
    source_url: str,
    raw_base_url: str = RAW_BASE_URL,
) -> dict[str, Any]:
    """组装兼容 AltStore / SideStore / LiveContainer 的软件源字典。"""
    bundle_id, default_min_os, privacy = read_ios_metadata(repo_root)

    candidates: list[tuple[tuple[int, int, int], dict[str, Any]]] = []
    for release in releases:
        if release.get("draft") or release.get("prerelease"):
            continue
        tag = str(release.get("tag_name") or "").strip()
        semver = parse_semver_tag(tag)
        if not semver or semver < MIN_SUPPORTED_IOS_VERSION:
            continue

        ipa_asset = next(
            (
                asset
                for asset in (release.get("assets") or [])
                if str(asset.get("name") or "").lower().endswith(".ipa")
            ),
            None,
        )
        if not ipa_asset:
            continue

        download_url = ipa_asset.get("browser_download_url")
        size = ipa_asset.get("size")
        published_at = release.get("published_at") or release.get("created_at")
        if not download_url or not isinstance(size, int) or size <= 0 or not published_at:
            continue

        version_str = f"{semver[0]}.{semver[1]}.{semver[2]}"
        build_version, min_os = read_tag_ios_version_info(repo_root, tag, semver, default_min_os)
        notes = clean_release_notes(release.get("body"), fallback=f"PiPixiv {tag}")

        version_entry: dict[str, Any] = {
            "version": version_str,
            "buildVersion": build_version,
            "date": published_at,
            "localizedDescription": notes,
            "downloadURL": download_url,
            "size": size,
            "minOSVersion": min_os,
        }
        sha256 = extract_sha256(ipa_asset)
        if sha256:
            version_entry["sha256"] = sha256

        candidates.append((semver, version_entry))

    if not candidates:
        raise RuntimeError("未找到包含有效 iOS IPA 附件的正式 Release。")

    # SideStore 与 AltStore 将 versions 数组的首项视为最新版本，必须按版本号降序排列。
    candidates.sort(key=lambda item: item[0], reverse=True)
    versions = [entry for _, entry in candidates]
    latest = versions[0]

    icon_url = f"{raw_base_url}/{ICON_PATH}"
    screenshot_urls = [f"{raw_base_url}/{path}" for path, _, _ in SCREENSHOT_SPECS]
    screenshots_iphone = [
        {"imageURL": f"{raw_base_url}/{path}", "width": width, "height": height}
        for path, width, height in SCREENSHOT_SPECS
    ]

    app_entry: dict[str, Any] = {
        "name": SOURCE_NAME,
        "bundleIdentifier": bundle_id,
        "developerName": DEVELOPER_NAME,
        "subtitle": APP_SUBTITLE,
        "localizedDescription": APP_DESCRIPTION,
        "iconURL": icon_url,
        "tintColor": TINT_COLOR,
        "category": CATEGORY,
        "beta": False,
        # 同时提供 v1 扁平字段与 v2 结构化字段，确保 SideStore、AltStore 与 LiveContainer 均可完整解析。
        "version": latest["version"],
        "versionDate": latest["date"],
        "versionDescription": latest["localizedDescription"],
        "downloadURL": latest["downloadURL"],
        "size": latest["size"],
        "screenshotURLs": screenshot_urls,
        "screenshots": {
            "iphone": screenshots_iphone,
        },
        "appPermissions": {
            "entitlements": [],
            "privacy": privacy,
        },
        "versions": versions,
    }

    return {
        "name": SOURCE_NAME,
        "identifier": SOURCE_IDENTIFIER,
        "subtitle": SOURCE_SUBTITLE,
        "description": SOURCE_DESCRIPTION,
        "iconURL": icon_url,
        "website": WEBSITE_URL,
        "tintColor": TINT_COLOR,
        "sourceURL": source_url,
        "featuredApps": [bundle_id],
        "apps": [app_entry],
        "news": [],
    }


def main() -> int:
    parser = argparse.ArgumentParser(
        description="生成兼容 AltStore / SideStore / LiveContainer 的 apps.json 软件源。"
    )
    parser.add_argument(
        "--repo",
        default=REPO,
        help=f"GitHub 仓库名（默认 {REPO}）",
    )
    parser.add_argument(
        "--source-url",
        default=f"{RAW_BASE_URL}/apps.json",
        help="写入 JSON 的规范 sourceURL",
    )
    parser.add_argument(
        "--output",
        default="apps.json",
        help="输出文件路径（相对于仓库根目录或绝对路径，默认 apps.json）",
    )
    parser.add_argument(
        "--releases-json",
        help="可选：从本地 JSON 文件读取 GitHub Releases 数据（用于离线调试或测试）",
    )
    parser.add_argument(
        "--check",
        action="store_true",
        help="仅检查输出文件是否已与最新生成结果一致，不写入磁盘",
    )
    args = parser.parse_args()

    repo_root = Path(__file__).resolve().parent.parent
    output_path = Path(args.output)
    if not output_path.is_absolute():
        output_path = repo_root / output_path

    if args.releases_json:
        releases = json.loads(Path(args.releases_json).read_text(encoding="utf-8"))
    else:
        token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
        releases = fetch_github_releases(args.repo, token)

    source = build_source(repo_root=repo_root, releases=releases, source_url=args.source_url)
    rendered = json.dumps(source, ensure_ascii=False, indent=2) + "\n"

    if args.check:
        current = output_path.read_text(encoding="utf-8") if output_path.is_file() else ""
        if current != rendered:
            print(f"{output_path} 与最新生成结果不一致。", file=sys.stderr)
            return 1
        print(f"{output_path} 校验通过。")
        return 0

    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(rendered, encoding="utf-8")
    latest = source["apps"][0]["versions"][0]
    print(
        f"已生成 {output_path}：共 {len(source['apps'][0]['versions'])} 个版本，"
        f"最新版本 {latest['version']} ({latest['buildVersion']})"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
