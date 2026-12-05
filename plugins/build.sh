#!/usr/bin/env bash
# 把插件模块编译成独立 dex 包：bash plugins/build.sh qqbot
set -euo pipefail
cd "$(dirname "$0")/.."

name="${1:-qqbot}"
module="plugins/$name"
build_tools="${ANDROID_HOME:-$HOME/android-sdk}/build-tools/37.0.0"
d8="$build_tools/d8"

[ -f "$module/package.json" ] || { echo "缺少 $module/package.json"; exit 1; }
[ -x "$d8" ] || { echo "找不到 d8：$d8"; exit 1; }

# zip 用插件显示名命名，便于直接分发；没写 displayName 时退回模块名
display=$(grep -m1 '"displayName"' "$module/package.json" | sed -E 's/.*"displayName"[[:space:]]*:[[:space:]]*"([^"]*)".*/\1/')
zip_name="plugins/${display:-$name}.zip"

./gradlew ":plugins:$name:assembleRelease"

aar="$module/build/outputs/aar/$name-release.aar"
[ -f "$aar" ] || { echo "没有生成 $aar"; exit 1; }

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
unzip -o "$aar" classes.jar -d "$tmp" >/dev/null

mkdir -p "$tmp/pkg"
cp "$module/package.json" "$tmp/pkg/"
if [ -f "$module/icon.png" ]; then
  cp "$module/icon.png" "$tmp/pkg/"
fi
if [ -f "$module/README.md" ]; then
  cp "$module/README.md" "$tmp/pkg/"
fi

"$d8" --release --min-api 26 --output "$tmp" "$tmp/classes.jar"
cp "$tmp/classes.dex" "$tmp/pkg/classes.dex"

rm -f "$zip_name"
(cd "$tmp/pkg" && zip -qr "$OLDPWD/$zip_name" .)
echo "已生成 $(pwd)/$zip_name"
unzip -l "$zip_name"
