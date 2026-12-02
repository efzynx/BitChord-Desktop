#!/usr/bin/env bash
#
# Packages the jpackage distributable folder into a native Arch Linux (.pkg.tar.zst) archive.
# Works both on Arch Linux and on Ubuntu/Debian CI runners without requiring root or Docker.
#
# Usage: desktopApp/packaging/arch/build-arch-pkg.sh <app-image-dir> <out.pkg.tar.zst> <version>
set -euo pipefail

APP_DIR_SRC=${1:?usage: build-arch-pkg.sh <app-image-dir> <out.pkg.tar.zst> <version>}
OUT=${2:?usage: build-arch-pkg.sh <app-image-dir> <out.pkg.tar.zst> <version>}
RAW_VERSION=${3:?usage: build-arch-pkg.sh <app-image-dir> <out.pkg.tar.zst> <version>}

[ -x "$APP_DIR_SRC/bin/BitChord" ] || { echo "BitChord launcher not found in $APP_DIR_SRC" >&2; exit 1; }
command -v zstd >/dev/null 2>&1 || { echo "zstd is required to build .pkg.tar.zst" >&2; exit 1; }

# Arch pkgver forbids '-' and sorts alpha/beta/rc letters before empty/numeric only when attached
# without a separator segment (e.g. 1.10.1rc1 < 1.10.1 in pacman vercmp).
format_arch_pkgver() {
    local v="${1#v}"
    printf '%s' "$v" | sed -E 's/-([A-Za-z]+)\.?([0-9]*)/\1\2/g; s/-/_/g'
}

PKGVER="$(format_arch_pkgver "$RAW_VERSION")"
ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
STAGE="$(mktemp -d)"
trap 'rm -rf "$STAGE"' EXIT

mkdir -p \
    "$STAGE/opt/bitchord" \
    "$STAGE/usr/bin" \
    "$STAGE/usr/share/applications" \
    "$STAGE/usr/share/icons/hicolor/512x512/apps"

cp -a "$APP_DIR_SRC/." "$STAGE/opt/bitchord/"
if [ -f "$ROOT/backend/party-server" ]; then
    cp "$ROOT/backend/party-server" "$STAGE/opt/bitchord/bin/party-server"
    chmod 755 "$STAGE/opt/bitchord/bin/party-server"
fi

# Normalize directory permissions cleanly before adding executable bits and .MTREE.
find "$STAGE" -type d -exec chmod 755 {} +
chmod 755 "$STAGE/opt/bitchord/bin/BitChord"
find "$STAGE/opt/bitchord" -type f -name "*.so*" -exec chmod 755 {} +
if [ -d "$STAGE/opt/bitchord/lib/runtime" ]; then
    find "$STAGE/opt/bitchord/lib/runtime" -type f \( -path "*/bin/*" -o -name "jspawnhelper" -o -name "*.so*" \) -exec chmod 755 {} +
fi

# Install wrapper script so Wayland sessions get _JAVA_AWT_WM_NONREPARENTING=1 by default.
cat > "$STAGE/usr/bin/bitchord" <<'EOF'
#!/bin/sh
if [ -n "${WAYLAND_DISPLAY:-}" ] || [ "${XDG_SESSION_TYPE:-}" = "wayland" ]; then
    export _JAVA_AWT_WM_NONREPARENTING="${_JAVA_AWT_WM_NONREPARENTING:-1}"
fi
exec /opt/bitchord/bin/BitChord "$@"
EOF
chmod 755 "$STAGE/usr/bin/bitchord"

cp "$ROOT/desktopApp/packaging/linux/bitchord.desktop" "$STAGE/usr/share/applications/bitchord.desktop"
chmod 644 "$STAGE/usr/share/applications/bitchord.desktop"

cp "$ROOT/desktopApp/packaging/icons/AppIcon.png" "$STAGE/usr/share/icons/hicolor/512x512/apps/bitchord.png"
chmod 644 "$STAGE/usr/share/icons/hicolor/512x512/apps/bitchord.png"

INSTALLED_SIZE="$(du -sb "$STAGE" | awk '{print $1}')"
BUILDDATE="$(date +%s)"

cat > "$STAGE/.PKGINFO" <<EOF
pkgname = bitchord
pkgbase = bitchord
xdata = pkgtype=pkg
pkgver = ${PKGVER}-1
pkgdesc = Aesthetic YouTube Music desktop player with lossless audio, lyrics, and spectrum inspector
url = https://github.com/efzynx/BitChord-Desktop
builddate = ${BUILDDATE}
packager = efzynx <efzynx@users.noreply.github.com>
size = ${INSTALLED_SIZE}
arch = x86_64
license = GPL-3.0-or-later
provides = bitchord
conflict = bitchord-bin
conflict = bitchord-desktop-bin
depend = alsa-lib
depend = freetype2
depend = gtk3
depend = hicolor-icon-theme
depend = libglvnd
depend = libx11
depend = libxext
depend = libxi
depend = libxrender
depend = libxtst
depend = xdg-utils
depend = zlib
EOF
chmod 644 "$STAGE/.PKGINFO"

OUT_ABS="$(mkdir -p "$(dirname "$OUT")" && cd "$(dirname "$OUT")" && pwd)/$(basename "$OUT")"

# Prefer bsdtar when available so we also generate a standard Arch .MTREE manifest owned by root:root.
if command -v bsdtar >/dev/null 2>&1; then
    (
        cd "$STAGE"
        LANG=C bsdtar -czf .MTREE \
            --uid 0 --gid 0 --uname root --gname root \
            --format=mtree \
            --options='!all,use-set,type,uid,gid,mode,time,size,md5,sha256,link' \
            .PKGINFO opt usr
        chmod 644 .MTREE
        LANG=C bsdtar -cf - --uid 0 --gid 0 --uname root --gname root .PKGINFO .MTREE opt usr \
            | zstd -q -T0 -19 -o "$OUT_ABS"
    )
else
    (
        cd "$STAGE"
        tar --sort=name --numeric-owner --owner=0 --group=0 -cf - .PKGINFO opt usr | zstd -q -T0 -19 -o "$OUT_ABS"
    )
fi

echo "arch-pkg: $OUT_ABS (pkgver=${PKGVER}-1, size=${INSTALLED_SIZE} bytes)"
