#!/usr/bin/env bash
# Builds build/bitchord-autodownload-<version>.mpp
# Needs: JDK 17+, kotlinc, ANDROID_JAR, MORPHE_JAR (morphe-desktop all-in-one), d8 or dalvik-exchange.
set -euo pipefail
cd "$(dirname "$0")"
VERSION=$(cat VERSION)
rm -rf build && mkdir -p build/{stubs,ext,extdex,patch,patchdex,bundle/extensions}

dex() { # <out-dir> <class-dir> <lib jars...>
  local out=$1 classes=$2; shift 2
  if command -v "${D8:-d8}" >/dev/null 2>&1; then
    local libs=(); for l in "$@"; do libs+=(--lib "$l"); done
    "${D8:-d8}" --release --min-api 26 "${libs[@]}" --output "$out" $(find "$classes" -name '*.class')
  else
    # dx only reads Java 8 class files, so lower the version number on a copy.
    local tmp=build/dx-input; rm -rf "$tmp"; cp -r "$classes" "$tmp"
    find "$tmp" -name '*.class' -exec sh -c 'for f; do printf "\000\064" | dd of="$f" bs=1 seek=6 conv=notrunc status=none; done' sh {} +
    dalvik-exchange --dex --min-sdk-version=26 --output="$out/classes.dex" "$tmp"
  fi
}

javac --release 8 -Xlint:-options -cp "$ANDROID_JAR" -d build/stubs $(find stubs -name '*.java')
javac --release 8 -Xlint:-options -cp "$ANDROID_JAR:build/stubs" -d build/ext $(find extension/src -name '*.java')
dex build/extdex build/ext "$ANDROID_JAR" build/stubs
kotlinc -Xskip-metadata-version-check -Xlambdas=class -Xsam-conversions=class -Xstring-concat=inline -Xcontext-parameters \
  -jvm-target 11 -cp "$MORPHE_JAR" -d build/patch $(find patches -name '*.kt')
dex build/patchdex build/patch "$ANDROID_JAR" "$MORPHE_JAR"

cp -r build/patch/. build/bundle/
cp build/patchdex/classes.dex build/bundle/
cp build/extdex/classes.dex build/bundle/extensions/autodownload.mpe
mkdir -p build/bundle/META-INF
printf 'Manifest-Version: 1.0\nName: BitChord Auto-download Patch\nVersion: %s\nPatcher-Version: %s\n\n' \
  "$VERSION" "$(cat PATCHER_VERSION)" > build/bundle/META-INF/MANIFEST.MF
(cd build/bundle && zip -qr "../bitchord-autodownload-$VERSION.mpp" .)
echo "Built build/bitchord-autodownload-$VERSION.mpp"
