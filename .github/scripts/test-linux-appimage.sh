#!/usr/bin/env bash
set -euo pipefail

# 验证 Linux AppImage 的打包结构、Ubuntu 22.04 ABI 兼容性（GLIBC/GLIBCXX）
# 以及在无 GPU（Xvfb）和离线（独立网络命名空间）环境下的窗口启动表现。

readonly MAX_GLIBC="2.35"
readonly MAX_GLIBCXX="3.4.30"

APPIMAGE=""
OUTPUT_DIR=""
RELEASE_NAME=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --appimage)
      APPIMAGE="${2:-}"
      shift 2
      ;;
    --output)
      OUTPUT_DIR="${2:-}"
      shift 2
      ;;
    --release-name)
      RELEASE_NAME="${2:-}"
      shift 2
      ;;
    *)
      echo "未知参数: $1" >&2
      exit 2
      ;;
  esac
done

if [[ -z "$APPIMAGE" || -z "$OUTPUT_DIR" ]]; then
  echo "用法: $0 --appimage <path> --output <dir> [--release-name <filename>]" >&2
  exit 2
fi

if [[ ! -f "$APPIMAGE" ]]; then
  echo "找不到 AppImage 文件: $APPIMAGE" >&2
  exit 1
fi

mkdir -p "$OUTPUT_DIR"
OUTPUT_DIR="$(cd "$OUTPUT_DIR" && pwd)"
APPIMAGE_ABS="$(cd "$(dirname "$APPIMAGE")" && pwd)/$(basename "$APPIMAGE")"
chmod +x "$APPIMAGE_ABS"

STDOUT_LOG="$OUTPUT_DIR/app-stdout.log"
STDERR_LOG="$OUTPUT_DIR/app-stderr.log"
SUMMARY_FILE="$OUTPUT_DIR/summary.txt"
: > "$STDOUT_LOG"
: > "$STDERR_LOG"
: > "$SUMMARY_FILE"

WORK_DIR="$(mktemp -d)"
TEST_HOME="$WORK_DIR/home"
mkdir -p "$TEST_HOME/.config" "$TEST_HOME/.local/share" "$TEST_HOME/.cache"

XVFB_PID=""
WM_PID=""
APID=""

is_alive() {
  local pid="$1"
  [[ -n "$pid" ]] || return 1
  sudo -n kill -0 "$pid" 2>/dev/null || kill -0 "$pid" 2>/dev/null
}

cleanup() {
  local rc=$?
  if [[ -f "$WORK_DIR/app.pid" ]]; then
    local inner_pid
    inner_pid="$(cat "$WORK_DIR/app.pid" 2>/dev/null || true)"
    if [[ -n "$inner_pid" ]]; then
      kill "$inner_pid" 2>/dev/null || true
      sleep 1
      kill -9 "$inner_pid" 2>/dev/null || true
    fi
  fi
  if [[ -n "$APID" ]]; then
    sudo -n kill "$APID" 2>/dev/null || kill "$APID" 2>/dev/null || true
    sleep 1
    sudo -n kill -9 "$APID" 2>/dev/null || kill -9 "$APID" 2>/dev/null || true
  fi
  if [[ -n "$WM_PID" ]]; then
    kill "$WM_PID" 2>/dev/null || true
  fi
  if [[ -n "$XVFB_PID" ]]; then
    kill "$XVFB_PID" 2>/dev/null || true
  fi
  # 保存应用内部日志以便定位启动失败原因。
  if [[ -d "$TEST_HOME/.local/share/PiPixiv/logs" ]]; then
    mkdir -p "$OUTPUT_DIR/app-logs"
    cp -a "$TEST_HOME/.local/share/PiPixiv/logs/." "$OUTPUT_DIR/app-logs/" 2>/dev/null || true
  fi
  rm -rf "$WORK_DIR"
  exit "$rc"
}
trap cleanup EXIT

log_summary() {
  echo "$1" | tee -a "$SUMMARY_FILE"
}

version_gt() {
  local required="$1" limit="$2"
  [[ -n "$required" && "$required" != "$limit" &&
    "$(printf '%s\n%s\n' "$required" "$limit" | sort -V | tail -n 1)" == "$required" ]]
}

# 1. 检查发布文件名规则（与 appimage.github.io 一致，文件名中不得包含 Linux）。
if [[ -n "$RELEASE_NAME" ]]; then
  if [[ "$RELEASE_NAME" != *.AppImage ]]; then
    echo "ERROR: AppImage 发布文件名必须以 .AppImage 结尾: $RELEASE_NAME" >&2
    exit 1
  fi
  if echo "$RELEASE_NAME" | grep -qi "linux"; then
    echo "ERROR: AppImage 发布文件名不应包含 Linux: $RELEASE_NAME" >&2
    exit 1
  fi
  log_summary "release_name=$RELEASE_NAME"
fi

# 2. 校验 AppImage Type 2 魔数。
MAGIC="$(od -An -tx1 -j 8 -N 3 "$APPIMAGE_ABS" | tr -d ' \n')"
if [[ "$MAGIC" != "414902" ]]; then
  echo "ERROR: 非 AppImage Type 2 文件（magic=$MAGIC）" >&2
  exit 1
fi
log_summary "appimage_type=2"

# 3. 解包检查目录结构、desktop 文件与 AppStream 元数据。
(
  cd "$WORK_DIR"
  "$APPIMAGE_ABS" --appimage-extract >/dev/null
)
APPDIR="$WORK_DIR/squashfs-root"
if [[ ! -d "$APPDIR" ]]; then
  echo "ERROR: --appimage-extract 未生成 squashfs-root" >&2
  exit 1
fi

[[ -x "$APPDIR/AppRun" ]] || { echo "ERROR: 缺少可执行 AppRun" >&2; exit 1; }
[[ -e "$APPDIR/.DirIcon" ]] || { echo "ERROR: 缺少 .DirIcon" >&2; exit 1; }
DIR_ICON_TARGET="$(readlink -f "$APPDIR/.DirIcon")"
[[ -f "$DIR_ICON_TARGET" ]] || { echo "ERROR: .DirIcon 指向不存在的文件: $DIR_ICON_TARGET" >&2; exit 1; }

mapfile -t ROOT_DESKTOPS < <(find "$APPDIR" -maxdepth 1 -name '*.desktop' | sort)
if [[ "${#ROOT_DESKTOPS[@]}" -ne 1 ]]; then
  echo "ERROR: AppDir 根目录必须且只能包含一个 .desktop 文件，实际数量: ${#ROOT_DESKTOPS[@]}" >&2
  exit 1
fi
desktop-file-validate "${ROOT_DESKTOPS[0]}"

APPDATA_FILE="$APPDIR/usr/share/metainfo/com.mrl.pixiv.appdata.xml"
APP_DESKTOP_FILE="$APPDIR/usr/share/applications/PiPixiv.desktop"
[[ -f "$APPDATA_FILE" ]] || { echo "ERROR: 缺少 AppStream 元数据: $APPDATA_FILE" >&2; exit 1; }
[[ -f "$APP_DESKTOP_FILE" ]] || { echo "ERROR: 缺少 usr/share/applications/PiPixiv.desktop" >&2; exit 1; }
desktop-file-validate "$APP_DESKTOP_FILE"

if appstreamcli validate-tree --help 2>&1 | grep -q -- '--no-net'; then
  appstreamcli validate-tree --no-net "$APPDIR"
else
  appstreamcli validate-tree "$APPDIR"
fi
log_summary "appstream_validate=ok"

# 4. 扫描 AppDir 及 desktopApp.jar 内的全部 ELF，校验 Ubuntu 22.04 ABI 上限。
MMKV_SO="$APPDIR/lib/app/resources/composeResources/files/mmkv/libmmkvc.so"
[[ -f "$MMKV_SO" ]] || { echo "ERROR: AppImage 中缺少 MMKV 动态库: $MMKV_SO" >&2; exit 1; }

VISION_LIBS="$APPDIR/lib/app/resources/composeResources/files/manga-vision/libs"
for lib in libonnxruntime.so libonnxruntime4j_jni.so; do
  [[ -s "$VISION_LIBS/$lib" ]] || { echo "ERROR: AppImage 中缺少漫画识别库 $lib" >&2; exit 1; }
done

JAR_ELF_DIR="$WORK_DIR/jar-elfs"
mkdir -p "$JAR_ELF_DIR"
python3 - "$APPDIR/lib/app" "$JAR_ELF_DIR" <<'PY'
import os, sys, zipfile
app_dir, out_dir = sys.argv[1], sys.argv[2]
idx = 0
for root, _, files in os.walk(app_dir):
    for name in sorted(files):
        if not name.endswith(".jar"):
            continue
        jar_path = os.path.join(root, name)
        with zipfile.ZipFile(jar_path) as zf:
            for info in zf.infolist():
                if info.is_dir():
                    continue
                if info.filename.endswith(".so") or ".so." in info.filename:
                    data = zf.read(info)
                    if data[:4] == b"\x7fELF":
                        idx += 1
                        safe = info.filename.replace("/", "__")
                        with open(os.path.join(out_dir, f"{idx:03d}__{safe}"), "wb") as out:
                            out.write(data)
PY

ALL_GLIBC=""
ALL_GLIBCXX=""
ABI_FAILED=0

check_elf_abi() {
  local file="$1"
  local label="$2"
  local magic
  magic="$(od -An -tx1 -N4 "$file" 2>/dev/null | tr -d ' \n')"
  [[ "$magic" == "7f454c46" ]] || return 0

  local und
  und="$(objdump -T "$file" 2>/dev/null | grep '\*UND\*' || true)"
  local max_g max_cx
  max_g="$(grep -oE 'GLIBC_[0-9]+(\.[0-9]+)+' <<<"$und" | sed 's/^GLIBC_//' | sort -uV | tail -n 1 || true)"
  max_cx="$(grep -oE 'GLIBCXX_[0-9]+(\.[0-9]+)+' <<<"$und" | sed 's/^GLIBCXX_//' | sort -uV | tail -n 1 || true)"

  if [[ -n "$max_g" ]] && { [[ -z "$ALL_GLIBC" ]] || version_gt "$max_g" "$ALL_GLIBC"; }; then
    ALL_GLIBC="$max_g"
  fi
  if [[ -n "$max_cx" ]] && { [[ -z "$ALL_GLIBCXX" ]] || version_gt "$max_cx" "$ALL_GLIBCXX"; }; then
    ALL_GLIBCXX="$max_cx"
  fi

  if version_gt "$max_g" "$MAX_GLIBC"; then
    echo "ERROR: $label 需要 GLIBC_$max_g（超过 Ubuntu 22.04 上限 GLIBC_$MAX_GLIBC）" >&2
    ABI_FAILED=1
  fi
  if version_gt "$max_cx" "$MAX_GLIBCXX"; then
    echo "ERROR: $label 需要 GLIBCXX_$max_cx（超过 Ubuntu 22.04 上限 GLIBCXX_$MAX_GLIBCXX）" >&2
    ABI_FAILED=1
  fi
}

while IFS= read -r -d '' f; do
  check_elf_abi "$f" "${f#"$APPDIR"/}"
done < <(find "$APPDIR" -type f -print0)

while IFS= read -r -d '' f; do
  check_elf_abi "$f" "jar:$(basename "$f")"
done < <(find "$JAR_ELF_DIR" -type f -print0)

log_summary "max_glibc=${ALL_GLIBC:-none} (limit $MAX_GLIBC)"
log_summary "max_glibcxx=${ALL_GLIBCXX:-none} (limit $MAX_GLIBCXX)"
if [[ "$ABI_FAILED" -ne 0 ]]; then
  exit 1
fi

# 5. 在 Xvfb + 离线环境下实际启动 AppImage 并检查窗口与截图（与 appimage.github.io 一致，先检测应用窗口再启动 IceWM）。
export DISPLAY=":99"
Xvfb "$DISPLAY" -screen 0 800x600x24 >"$OUTPUT_DIR/xvfb.log" 2>&1 &
XVFB_PID=$!

for _ in $(seq 1 20); do
  if xdpyinfo -display "$DISPLAY" >/dev/null 2>&1; then
    break
  fi
  sleep 0.5
done
xdpyinfo -display "$DISPLAY" >/dev/null 2>&1 || { echo "ERROR: Xvfb 启动失败" >&2; exit 1; }

has_window() {
  local w
  timeout 5 xdotool search --onlyvisible --name '.' >/dev/null 2>&1 && return 0
  for w in $(timeout 5 xdotool search --onlyvisible --class '.' 2>/dev/null); do
    timeout 5 xprop -id "$w" _NET_WM_NAME 2>/dev/null | grep -q '= "[^"]' && return 0
  done
  return 1
}

EXTRA_ENV=()
if [[ ! -e /dev/fuse ]]; then
  echo "NOTE: /dev/fuse 不可用，回退使用 APPIMAGE_EXTRACT_AND_RUN=1"
  EXTRA_ENV+=(APPIMAGE_EXTRACT_AND_RUN=1)
fi

APP_PID_FILE="$WORK_DIR/app.pid"
if sudo -n unshare --net -- true 2>/dev/null; then
  log_summary "network_isolation=unshare-net"
  sudo -n unshare --net -- bash -c '
    ip link set lo up 2>/dev/null || true
    user="$1"
    pid_file="$2"
    appimage="$3"
    shift 3
    exec sudo -u "$user" env "$@" bash -c "echo \$\$ > \"\$1\"; exec \"\$2\"" _ "$pid_file" "$appimage"
  ' _ "$(id -un)" "$APP_PID_FILE" "$APPIMAGE_ABS" \
    "PATH=$PATH" \
    "DISPLAY=$DISPLAY" \
    "HOME=$TEST_HOME" \
    "XDG_CONFIG_HOME=$TEST_HOME/.config" \
    "XDG_DATA_HOME=$TEST_HOME/.local/share" \
    "XDG_CACHE_HOME=$TEST_HOME/.cache" \
    "LANG=C.UTF-8" \
    "LC_ALL=C.UTF-8" \
    ${EXTRA_ENV[@]+"${EXTRA_ENV[@]}"} >"$STDOUT_LOG" 2>"$STDERR_LOG" &
  APID=$!
else
  echo "ERROR: 无法创建离线网络命名空间（需要免密 sudo unshare --net）" >&2
  exit 1
fi

WINDOW_READY=""
for sec in $(seq 1 35); do
  if ! is_alive "$APID"; then
    echo "ERROR: 应用在启动 ${sec} 秒内提前退出（未显示窗口）" >&2
    echo "=== app-stdout.log ===" >&2
    cat "$STDOUT_LOG" >&2 || true
    echo "=== app-stderr.log ===" >&2
    cat "$STDERR_LOG" >&2 || true
    exit 1
  fi
  if has_window; then
    WINDOW_READY="$sec"
    break
  fi
  sleep 1
done

if [[ -z "$WINDOW_READY" ]]; then
  echo "ERROR: 等待 35 秒仍未检测到可见应用窗口" >&2
  timeout 10 xwininfo -tree -root >&2 || true
  echo "=== app-stdout.log ===" >&2
  cat "$STDOUT_LOG" >&2 || true
  echo "=== app-stderr.log ===" >&2
  cat "$STDERR_LOG" >&2 || true
  exit 1
fi
log_summary "window_ready_seconds=$WINDOW_READY"

# 等待界面首帧绘制并确认进程保持稳定。
sleep 5
if ! is_alive "$APID"; then
  echo "ERROR: 应用在显示窗口后 5 秒内异常退出" >&2
  cat "$STDERR_LOG" >&2 || true
  exit 1
fi

# 启动 IceWM 以便窗口可被激活和截图（与 appimage.github.io 流程一致）。
mkdir -p "$TEST_HOME/.icewm"
cat > "$TEST_HOME/.icewm/preferences" <<'EOF'
TaskBarShowClock = 0
TaskBarShowMailboxStatus = 0
TaskBarShowCPUStatus = 0
TaskBarShowWindowListMenu = 0
EOF
HOME="$TEST_HOME" icewm >"$OUTPUT_DIR/icewm.log" 2>&1 &
WM_PID=$!
sleep 2

xwininfo -tree -root >"$OUTPUT_DIR/xwininfo.txt" 2>&1 || true

# 6. 截取窗口截图并验证非空白、非报错界面。
SCREENSHOT="$OUTPUT_DIR/screenshot.png"
ACTIVE_WIN="$(timeout 5 xdotool getactivewindow 2>/dev/null || true)"
if [[ -n "$ACTIVE_WIN" ]]; then
  timeout 20 import -window "$ACTIVE_WIN" "$SCREENSHOT" 2>/dev/null || rm -f "$SCREENSHOT"
fi
if [[ ! -s "$SCREENSHOT" ]]; then
  timeout 20 import -window root "$SCREENSHOT"
fi

MIME="$(file -b --mime-type "$SCREENSHOT")"
if [[ "$MIME" != "image/png" ]]; then
  echo "ERROR: 截图格式异常: $MIME" >&2
  exit 1
fi

read -r TOP TOTAL < <(convert "$SCREENSHOT" -alpha off -depth 8 -format "%c" histogram:info:- \
  | sort -rn | awk -v size="$(identify -format '%w %h' "$SCREENSHOT")" \
      'NR == 1 { top = $1 + 0 } END { split(size, s, " "); print top, s[1] * s[2] }')
SHARE="$(awk -v t="$TOP" -v n="$TOTAL" 'BEGIN { printf "%d", (n > 0 ? 100 * t / n : 0) }')"
log_summary "screenshot_top_color_percent=$SHARE"

if command -v tesseract >/dev/null 2>&1; then
  OCR_TEXT="$(convert "$SCREENSHOT" -resize 200% -colorspace Gray png:- \
    | OMP_THREAD_LIMIT=1 timeout 60 tesseract stdin stdout -l eng --psm 11 2>/dev/null \
    | tr -s '[:space:]' ' ' || true)"
  echo "$OCR_TEXT" > "$OUTPUT_DIR/ocr.txt"
  WORDS="$(echo "$OCR_TEXT" | tr 'A-Z' 'a-z' | tr -cs 'a-z' '\n' | awk 'length($0) >= 3' | wc -l | tr -d ' ')"
  log_summary "screenshot_ocr_words=$WORDS"

  if { [[ "$SHARE" -ge 99 && "$WORDS" -lt 5 ]]; } || { [[ "$SHARE" -ge 95 && "$WORDS" -lt 3 ]]; }; then
    echo "ERROR: 窗口截图疑似空白（单色占比 ${SHARE}%，识别词数 ${WORDS}）" >&2
    exit 1
  fi

  HARD_ERR='traceback|exception|segmentation fault|fatal|error while loading|glibc|glibcxx|not installed|cannot open display|core dumped'
  if echo "$OCR_TEXT" | grep -qiE "$HARD_ERR"; then
    echo "ERROR: 窗口截图疑似包含致命报错文本: $OCR_TEXT" >&2
    exit 1
  fi
else
  if [[ "$SHARE" -ge 99 ]]; then
    echo "ERROR: 窗口截图为纯色空白（单色占比 ${SHARE}%）" >&2
    exit 1
  fi
fi

log_summary "status=passed"
echo "Linux AppImage 验证通过"
