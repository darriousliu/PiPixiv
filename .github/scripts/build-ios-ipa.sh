#!/usr/bin/env bash
set -euo pipefail

# 直接调用 xcodebuild 归档并完成 Ad-hoc 签名与 IPA 打包。
# 在 CI 中避免为调用 xcodebuild 而额外冷启动一层空闲的 Gradle Daemon，
# 使全流程仅在 Xcode 的 Embed Swift Export 阶段执行单次 Gradle 构建。

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
VARIANT=""
SKIP_PACKAGE_UPDATES="false"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --variant)
      VARIANT="${2:-}"
      shift 2
      ;;
    --skip-package-updates)
      SKIP_PACKAGE_UPDATES="true"
      shift
      ;;
    *)
      echo "未知参数: $1" >&2
      exit 2
      ;;
  esac
done

case "$VARIANT" in
  Release)
    FAST_LINK="NO"
    VARIANT_DIR="release"
    EXTRA_BUILD_SETTINGS=()
    ;;
  Development)
    FAST_LINK="YES"
    VARIANT_DIR="development"
    # 开发包不生成和上传 dSYM，同时屏蔽环境变量中的上传凭据。
    export SENTRY_AUTH_TOKEN=""
    EXTRA_BUILD_SETTINGS=("DEBUG_INFORMATION_FORMAT=dwarf")
    ;;
  *)
    echo "用法: $0 --variant <Release|Development> [--skip-package-updates]" >&2
    exit 2
    ;;
esac

EXTRA_XCODE_FLAGS=("-onlyUsePackageVersionsFromResolvedFile")
if [[ "$SKIP_PACKAGE_UPDATES" == "true" ]]; then
  EXTRA_XCODE_FLAGS+=("-skipPackageUpdates")
fi

OUTPUT_DIR="$REPO_ROOT/composeApp/build/archives/$VARIANT_DIR"
ARCHIVE_PATH="$OUTPUT_DIR/PiPixiv.xcarchive"
OUTPUT_IPA="$OUTPUT_DIR/PiPixiv.ipa"

rm -rf "$ARCHIVE_PATH"
mkdir -p "$OUTPUT_DIR"

(
  cd "$REPO_ROOT/iosApp"
  xcodebuild \
    -project PiPixiv.xcodeproj \
    -scheme PiPixiv \
    -destination "generic/platform=iOS" \
    -sdk iphoneos \
    "${EXTRA_XCODE_FLAGS[@]}" \
    CODE_SIGNING_ALLOWED=NO \
    CODE_SIGNING_REQUIRED=NO \
    archive \
    -configuration Release \
    -archivePath "$ARCHIVE_PATH" \
    "PIPIXIV_FAST_IPA=$FAST_LINK" \
    "${EXTRA_BUILD_SETTINGS[@]+"${EXTRA_BUILD_SETTINGS[@]}"}"
)

APP_DIR="$ARCHIVE_PATH/Products/Applications/PiPixiv.app"
if [[ ! -d "$APP_DIR" ]]; then
  echo "归档中未找到应用目录: $APP_DIR" >&2
  exit 1
fi

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

PAYLOAD_DIR="$TMP_DIR/Payload"
DEST_APP="$PAYLOAD_DIR/PiPixiv.app"
ZIP_FILE="$TMP_DIR/PiPixiv.zip"

# 保留主程序、动态库的可执行权限与符号链接结构。
ditto --norsrc "$APP_DIR" "$DEST_APP"

echo "[IPA] Ad-hoc signing PiPixiv.app …"
codesign --force --deep --sign - --timestamp=none "$DEST_APP"

(
  cd "$TMP_DIR"
  zip -q -r -y "$ZIP_FILE" Payload
)

mv -f "$ZIP_FILE" "$OUTPUT_IPA"
echo "[IPA] Created ad-hoc-signed IPA at: $OUTPUT_IPA"
