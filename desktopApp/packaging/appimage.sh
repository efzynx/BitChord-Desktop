#!/usr/bin/env bash
#
# Wraps the app image jpackage produced into an AppImage, the one Linux format
# Gradle cannot make itself.
#
# Usage: desktopApp/packaging/appimage.sh <app-image-dir> <out.AppImage> [appimagetool]
set -euo pipefail

APP_DIR_SRC=${1:?usage: appimage.sh <app-image-dir> <out.AppImage> [appimagetool]}
OUT=${2:?usage: appimage.sh <app-image-dir> <out.AppImage> [appimagetool]}
TOOL=${3:-appimagetool}

[ -x "$APP_DIR_SRC/bin/BitChord" ] || { echo "no launcher in $APP_DIR_SRC" >&2; exit 1; }

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
STAGE=$(mktemp -d)
trap 'rm -rf "$STAGE"' EXIT
APPDIR="$STAGE/BitChord.AppDir"

mkdir -p "$APPDIR/usr"
cp -a "$APP_DIR_SRC/." "$APPDIR/usr/"
if [ -f "$APPDIR/usr/lib/app/BitChord.cfg" ]; then
    grep -Ev '^java-options=(-Xms|-Xmx|-XX:\+UseG1GC|-XX:\+UseStringDeduplication|-XX:G1PeriodicGC|-XX:MaxGCPauseMillis|-XX:SoftRefLRUPolicyMSPerMB|-Xshare:)' "$APPDIR/usr/lib/app/BitChord.cfg" > "$APPDIR/usr/lib/app/BitChord.cfg.tmp"
    mv "$APPDIR/usr/lib/app/BitChord.cfg.tmp" "$APPDIR/usr/lib/app/BitChord.cfg"
fi
if [ -f "$ROOT/backend/party-server" ]; then
    echo "Including party-server for Listen Together in AppImage..."
    cp "$ROOT/backend/party-server" "$APPDIR/usr/bin/party-server"
    chmod +x "$APPDIR/usr/bin/party-server"
fi

# The mount point differs every run, so nothing may be hard-coded.
cat > "$APPDIR/AppRun" <<'APPRUN'
#!/bin/sh
HERE="$(dirname "$(readlink -f "$0")")"
PROFILE_FILE="${XDG_DATA_HOME:-$HOME/.local/share}/bitchord/jvm-profile.flags"
DEFAULT_JVM_FLAGS="-Xms64m -Xmx512m -XX:+UseG1GC -XX:MaxGCPauseMillis=25 -Xshare:auto"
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
exec "$HERE/usr/bin/BitChord" "$@"
APPRUN
chmod +x "$APPDIR/AppRun"

cat > "$APPDIR/bitchord.desktop" <<'DESKTOP'
[Desktop Entry]
Type=Application
Name=BitChord Desktop
GenericName=Music Player
Comment=Aesthetic YouTube Music client
Exec=BitChord
Icon=bitchord
Categories=AudioVideo;Audio;Player;
Terminal=false
StartupWMClass=com-music-bitchord-desktop-MainKt
DESKTOP

# appimagetool reads the icon by the desktop entry; the desktop reads .DirIcon.
cp "$ROOT/desktopApp/packaging/icons/AppIcon.png" "$APPDIR/bitchord.png"
cp "$ROOT/desktopApp/packaging/icons/AppIcon.png" "$APPDIR/.DirIcon"

mkdir -p "$(dirname "$OUT")"
# APPIMAGE_EXTRACT_AND_RUN rather than the flag of the same name: it is read by the AppImage
# runtime, so it covers a CI runner with no FUSE, and a natively built appimagetool — which has
# no such flag and would refuse to start — simply ignores it.
if ! ARCH=x86_64 APPIMAGE_EXTRACT_AND_RUN=1 "$TOOL" "$APPDIR" "$OUT"; then
    echo "Retrying appimagetool with explicit --appimage-extract-and-run flag..."
    ARCH=x86_64 "$TOOL" --appimage-extract-and-run "$APPDIR" "$OUT"
fi
echo "appimage: $OUT"
