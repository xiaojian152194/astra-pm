#!/usr/bin/env bash
# 在 macOS 上一键出 iOS 工程（构建 Web → 同步 → 打开 Xcode）
#
#   ./scripts/build-ios.sh                       # 用默认后端地址
#   ./scripts/build-ios.sh http://1.2.3.4:8080/api
#   ./scripts/build-ios.sh https://pm.example.com/api
#
# 需要：Node 20+、Xcode 16+、Xcode Command Line Tools
set -euo pipefail

API_BASE="${1:-http://117.73.22.90:8080/api}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"

if ! command -v xcodebuild >/dev/null 2>&1; then
  echo "❌ 没有找到 xcodebuild，请先安装 Xcode 并在终端执行："
  echo "   sudo xcode-select --switch /Applications/Xcode.app"
  exit 1
fi

echo "▶ 后端地址：$API_BASE"
echo "▶ 1/4 安装依赖"
npm ci

echo "▶ 2/4 构建 Web 产物"
VITE_API_BASE_URL="$API_BASE" npm run build

echo "▶ 3/4 同步到 iOS 工程"
npx cap sync ios

echo "▶ 4/4 打开 Xcode"
open ios/App/App.xcodeproj

echo
echo "✅ 接下来在 Xcode 里："
echo "   1. 左上角选 target App → Signing & Capabilities → Team 选你的账号"
echo "   2. 连上 iPhone，顶部选择真机 → ⌘R 运行"
echo "   3. 打测试包：Product → Archive → Distribute App → App Store Connect → Upload"
