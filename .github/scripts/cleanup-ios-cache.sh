#!/usr/bin/env bash
set -euo pipefail

# 保存 iOS 依赖缓存前清理已解压的原始归档与跨版本残留的 Kotlin/Native 目录，
# 防止通过 restore-keys 升级 Kotlin 版本后旧预编译包累积占用 10 GB 缓存配额。

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
VERSIONS_TOML="$REPO_ROOT/gradle/libs.versions.toml"

KOTLIN_VERSION="$(sed -n 's/^kotlin = "\([^"]*\)"/\1/p' "$VERSIONS_TOML" | head -n 1)"
if [[ -z "$KOTLIN_VERSION" ]]; then
  echo "无法从 $VERSIONS_TOML 解析当前 Kotlin 版本" >&2
  exit 1
fi

rm -rf "$HOME/.konan/dependencies/cache"
rm -f "$HOME/.konan/dependencies/.lock"

shopt -s nullglob
for bundle_dir in "$HOME"/.konan/kotlin-native-prebuilt-*; do
  [[ -d "$bundle_dir" ]] || continue
  if [[ "$bundle_dir" != *"-$KOTLIN_VERSION" ]]; then
    echo "清理旧版 Kotlin/Native 预编译目录: $bundle_dir"
    rm -rf "$bundle_dir"
  else
    rm -f "$bundle_dir/.lock"
  fi
done
