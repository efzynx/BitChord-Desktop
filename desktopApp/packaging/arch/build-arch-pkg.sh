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
CFG_FILE="$STAGE/opt/bitchord/lib/app/BitChord.cfg"
if [ -f "$CFG_FILE" ]; then
    grep -Ev '^java-options=(-Xms|-Xmx|-XX:\+UseG1GC|-XX:\+UseStringDeduplication|-XX:G1PeriodicGC|-XX:MaxGCPauseMillis|-XX:SoftRefLRUPolicyMSPerMB|-Xshare:)' "$CFG_FILE" > "${CFG_FILE}.tmp"
    mv "${CFG_FILE}.tmp" "$CFG_FILE"
fi
if [ -f "$ROOT/backend/party-server" ]; then
    cp "$ROOT/backend/party-server" "$STAGE/opt/bitchord/bin/party-server"
    chmod 755 "$STAGE/opt/bitchord/bin/party-server"
fi

# Normalize directory permissions cleanly before adding executable bits and .MTREE.
find "$STAGE" -type d -exec chmod 755 {} +
chmod 755 "$STAGE/opt/bitchord/bin/BitChord"
find "$STAGE" -type f -name "*.so*" -exec chmod 755 {} +
if [ -d "$STAGE/opt/bitchord/lib/runtime" ]; then
    find "$STAGE/opt/bitchord/lib/runtime" -type f \( -path "*/bin/*" -o -name "jspawnhelper" -o -name "*.so*" \) -exec chmod 755 {} +
fi

# Install /usr/bin/bitchord wrapper honoring ~/.local/share/bitchord/jvm-profile.flags and Wayland AWT sizing.
cat > "$STAGE/usr/bin/bitchord" <<'WRAPPER'
#!/bin/sh
PROFILE_FILE="${XDG_DATA_HOME:-$HOME/.local/share}/bitchord/jvm-profile.flags"
DEFAULT_JVM_FLAGS="-Xms64m -Xmx768m -XX:+UseG1GC -XX:MaxGCPauseMillis=25 -Xshare:auto"
JVM_PROFILE_FLAGS="$DEFAULT_JVM_FLAGS"
if [ -f "$PROFILE_FILE" ]; then
    CUSTOM_FLAGS="$(cat "$PROFILE_FILE" 2>/dev/null || true)"
    if [ -n "$CUSTOM_FLAGS" ]; then
        JVM_PROFILE_FLAGS="$CUSTOM_FLAGS"
    fi
fi
export JAVA_TOOL_OPTIONS="$JVM_PROFILE_FLAGS ${JAVA_TOOL_OPTIONS:-}"
if [ -n "${WAYLAND_DISPLAY:-}" ] || [ "${XDG_SESSION_TYPE:-}" = "wayland" ]; then
    export _JAVA_AWT_WM_NONREPARENTING="${_JAVA_AWT_WM_NONREPARENTING:-1}"
fi
exec /opt/bitchord/bin/BitChord "$@"
WRAPPER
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
