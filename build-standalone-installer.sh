#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "$0")" && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

mkdir -p "$WORK/project"
tar --exclude=.git --exclude=build --exclude=release -C "$PROJECT_DIR" -cf - . | tar -C "$WORK/project" -xf -
cd "$WORK/project"

find src -type f -name '*.java' -print0 | xargs -0 sed -i \
  's/online\.opentransformers\.apkextractor/online.opentransformers.apkinstaller/g'
sed -i \
  's/package="online\.opentransformers\.apkextractor"/package="online.opentransformers.apkinstaller"/' \
  AndroidManifest.xml

./build.sh
mkdir -p "$PROJECT_DIR/build"
cp "build/APK-Installer-v2.0.1.apk" "$PROJECT_DIR/build/APK-Installer-v2.0.1.apk"
echo "Built $PROJECT_DIR/build/APK-Installer-v2.0.1.apk"
