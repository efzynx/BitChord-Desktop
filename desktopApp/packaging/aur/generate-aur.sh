#!/usr/bin/env bash
#
# Renders PKGBUILD, .SRCINFO, desktop entry, and icon for the AUR `bitchord-desktop-bin` package.
#
# Usage: generate-aur.sh <out-dir> <raw-version> <tar-sha256>
set -euo pipefail

OUT_DIR=${1:?usage: generate-aur.sh <out-dir> <raw-version> <tar-sha256>}
RAW_VERSION=${2:?usage: generate-aur.sh <out-dir> <raw-version> <tar-sha256>}
TAR_SHA256=${3:?usage: generate-aur.sh <out-dir> <raw-version> <tar-sha256>}

RAW_CLEAN="${RAW_VERSION#v}"
ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
TEMPLATE="$ROOT/desktopApp/packaging/aur/PKGBUILD.template"
DESKTOP_SRC="$ROOT/desktopApp/packaging/linux/bitchord.desktop"
ICON_SRC="$ROOT/desktopApp/packaging/icons/AppIcon.png"

format_arch_pkgver() {
    printf '%s' "$1" | sed -E 's/-([A-Za-z]+)\.?([0-9]*)/\1\2/g; s/-/_/g'
}

PKGVER="$(format_arch_pkgver "$RAW_CLEAN")"
DESKTOP_SHA256="$(sha256sum "$DESKTOP_SRC" | awk '{print $1}')"
ICON_SHA256="$(sha256sum "$ICON_SRC" | awk '{print $1}')"

mkdir -p "$OUT_DIR"
cp "$DESKTOP_SRC" "$OUT_DIR/bitchord.desktop"
cp "$ICON_SRC" "$OUT_DIR/bitchord.png"

sed -e "s|__PKGVER__|${PKGVER}|g" \
    -e "s|__RAW_VERSION__|${RAW_CLEAN}|g" \
    -e "s|__TAR_SHA256__|${TAR_SHA256}|g" \
    -e "s|__DESKTOP_SHA256__|${DESKTOP_SHA256}|g" \
    -e "s|__ICON_SHA256__|${ICON_SHA256}|g" \
    "$TEMPLATE" > "$OUT_DIR/PKGBUILD"

cat > "$OUT_DIR/.SRCINFO" <<EOF
pkgbase = bitchord-desktop-bin
	pkgdesc = Aesthetic YouTube Music desktop player with lossless audio, lyrics, and spectrum inspector
	pkgver = ${PKGVER}
	pkgrel = 1
	url = https://github.com/efzynx/BitChord-Desktop
	arch = x86_64
	license = GPL-3.0-or-later
	depends = alsa-lib
	depends = freetype2
	depends = gtk3
	depends = hicolor-icon-theme
	depends = libglvnd
	depends = libx11
	depends = libxext
	depends = libxi
	depends = libxrender
	depends = libxtst
	depends = xdg-utils
	depends = zlib
	provides = bitchord
	conflicts = bitchord
	options = !strip
	source_x86_64 = BitChord-${RAW_CLEAN}-linux-x64.tar.gz::https://github.com/efzynx/BitChord-Desktop/releases/download/v${RAW_CLEAN}/BitChord-${RAW_CLEAN}-linux-x64.tar.gz
	source_x86_64 = bitchord.desktop
	source_x86_64 = bitchord.png
	sha256sums_x86_64 = ${TAR_SHA256}
	sha256sums_x86_64 = ${DESKTOP_SHA256}
	sha256sums_x86_64 = ${ICON_SHA256}

pkgname = bitchord-desktop-bin
EOF

echo "generated AUR files in $OUT_DIR (pkgver=$PKGVER)"
