#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cp "$ROOT_DIR/web/index.html" "$ROOT_DIR/desktop/web/index.html"
cp "$ROOT_DIR/web/index.html" "$ROOT_DIR/desktop/TradeCraftTracker.html"

cd "$ROOT_DIR/desktop"
go test -v ./...

mkdir -p "$ROOT_DIR/dist"
CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o "$ROOT_DIR/dist/TradeCraftTracker-linux-amd64" .
CGO_ENABLED=0 GOOS=windows GOARCH=amd64 go build -trimpath -ldflags="-s -w -H=windowsgui" -o "$ROOT_DIR/dist/TradeCraftTracker-windows-amd64.exe" .

ls -lh "$ROOT_DIR/dist/TradeCraftTracker-linux-amd64" "$ROOT_DIR/dist/TradeCraftTracker-windows-amd64.exe"
