#!/bin/bash
# Tests, builds and signs the app, then zips the NEMESIS package into dist/. Needs Docker and Python 3.
# The first run builds the tool image and makes your own signing key in keys/ (never commit it).
set -euo pipefail
cd "$(dirname "$0")"
D=${DOCKER:-docker}; IMG=carplay-qol-build
$D image inspect $IMG >/dev/null 2>&1 || $D build -t $IMG tools
mkdir -p keys dist package/app; chmod 700 keys
$D run --rm --network none -v "$PWD:/w" $IMG bash /w/tools/build-app.sh
python3 tools/nempkg.py build package -o "dist/carplay.qol-$(sed -n 's/^package-version=//p' package/NEMESIS.data).zip"
