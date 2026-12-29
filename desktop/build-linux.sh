#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

echo "==> Installing dependencies..."
npm install

echo "==> Generating brand icon & building Renderer + Electron..."
npm run build

echo "==> Packaging Linux AppImage, deb, and tar.gz..."
npx electron-builder --linux AppImage deb tar.gz

echo "==> Done! Artifacts are in $(pwd)/release"
