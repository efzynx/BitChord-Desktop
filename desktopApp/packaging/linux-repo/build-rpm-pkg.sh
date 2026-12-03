#!/usr/bin/env bash
#
# Builds a clean x86_64 RPM package directly from the jpackage distributable folder so the
# RPM Version tag uses tilde (~) pre-release ordering, GPL-3.0-or-later license metadata,
# ALSA/GTK runtime requirements, and /usr/bin/bitchord symlink.
#
# Usage: build-rpm-pkg.sh <app-image-dir> <out.rpm> <raw-version>
set -euo pipefail

APP_DIR_SRC=${1:?usage: build-rpm-pkg.sh <app-image-dir> <out.rpm> <raw-version>}
OUT_RPM=${2:?usage: build-rpm-pkg.sh <app-image-dir> <out.rpm> <raw-version>}
RAW_VERSION=${3:?usage: build-rpm-pkg.sh <app-image-dir> <out.rpm> <raw-version>}

[ -x "$APP_DIR_SRC/bin/BitChord" ] || { echo "BitChord launcher not found in $APP_DIR_SRC" >&2; exit 1; }
command -v rpmbuild >/dev/null 2>&1 || { echo "rpmbuild is required to build .rpm" >&2; exit 1; }

format_rpm_version() {
    local v="${1#v}"
    if [[ "$v" == *-* ]]; then
        printf '%s~%s' "${v%%-*}" "${v#*-}"
    else
        printf '%s' "$v"
    fi
}

RPM_VERSION="$(format_rpm_version "$RAW_VERSION")"
ROOT="$(cd "$(dirname "$0")/../../.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

mkdir -p "$WORK"/{BUILD,RPMS,SOURCES,SPECS,SRPMS,STAGE/opt/bitchord,STAGE/usr/bin,STAGE/usr/share/applications,STAGE/usr/share/icons/hicolor/512x512/apps}

cp -a "$APP_DIR_SRC/." "$WORK/STAGE/opt/bitchord/"
CFG_FILE="$WORK/STAGE/opt/bitchord/lib/app/BitChord.cfg"
if [ -f "$CFG_FILE" ]; then
    grep -Ev '^java-options=(-Xms|-Xmx|-XX:\+UseG1GC|-XX:\+UseStringDeduplication|-XX:G1PeriodicGC|-XX:MaxGCPauseMillis|-XX:SoftRefLRUPolicyMSPerMB|-Xshare:)' "$CFG_FILE" > "${CFG_FILE}.tmp"
    mv "${CFG_FILE}.tmp" "$CFG_FILE"
fi
if [ -f "$ROOT/backend/party-server" ]; then
    cp "$ROOT/backend/party-server" "$WORK/STAGE/opt/bitchord/bin/party-server"
    chmod 755 "$WORK/STAGE/opt/bitchord/bin/party-server"
fi
chmod 755 "$WORK/STAGE/opt/bitchord/bin/BitChord"
find "$WORK/STAGE/opt/bitchord" -type f -name "*.so*" -exec chmod 755 {} +
if [ -d "$WORK/STAGE/opt/bitchord/lib/runtime" ]; then
    find "$WORK/STAGE/opt/bitchord/lib/runtime" -type f \( -path "*/bin/*" -o -name "jspawnhelper" -o -name "*.so*" \) -exec chmod 755 {} +
fi

cat > "$WORK/STAGE/usr/bin/bitchord" <<'WRAPPER'
#!/bin/sh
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
exec /opt/bitchord/bin/BitChord "$@"
WRAPPER
chmod 755 "$WORK/STAGE/usr/bin/bitchord"
cp "$ROOT/desktopApp/packaging/linux/bitchord.desktop" "$WORK/STAGE/usr/share/applications/bitchord.desktop"
chmod 644 "$WORK/STAGE/usr/share/applications/bitchord.desktop"
cp "$ROOT/desktopApp/packaging/icons/AppIcon.png" "$WORK/STAGE/usr/share/icons/hicolor/512x512/apps/bitchord.png"
chmod 644 "$WORK/STAGE/usr/share/icons/hicolor/512x512/apps/bitchord.png"

tar -C "$WORK/STAGE" -cf "$WORK/SOURCES/bitchord.tar" .

cat > "$WORK/SPECS/bitchord.spec" <<EOF
%define _rpmformat 4
%define _binary_payload w6.xzdio
%define debug_package %{nil}
%global __os_install_post %{nil}
%global _build_id_links none
AutoReqProv: no

Name: bitchord
Version: ${RPM_VERSION}
Release: 1
Summary: Aesthetic YouTube Music desktop player with lossless audio, lyrics, and spectrum inspector
License: GPL-3.0-or-later
URL: https://github.com/efzynx/BitChord-Desktop
Packager: efzynx <efzynx@users.noreply.github.com>
Requires: alsa-lib, freetype, gtk3, hicolor-icon-theme, libX11, libXext, libXi, libXrender, libXtst, xdg-utils, zlib

%description
BitChord Desktop is a high-performance Compose Multiplatform YouTube Music desktop client
supporting local FLAC/Hi-Res playback, bit-perfect ALSA output, synchronized lyrics, Listen
Together, and an audio spectrum inspector.

%install
mkdir -p %{buildroot}
tar -C %{buildroot} -xf %{_sourcedir}/bitchord.tar

%files
%defattr(-,root,root,-)
/opt/bitchord
/usr/bin/bitchord
/usr/share/applications/bitchord.desktop
/usr/share/icons/hicolor/512x512/apps/bitchord.png
EOF

rpmbuild --define "_topdir $WORK" --target x86_64 -bb "$WORK/SPECS/bitchord.spec"
BUILT_RPM="$(find "$WORK/RPMS" -name '*.rpm' | head -n 1)"
[ -f "$BUILT_RPM" ] || { echo "Expected built RPM missing" >&2; exit 1; }

mkdir -p "$(dirname "$OUT_RPM")"
OUT_ABS="$(cd "$(dirname "$OUT_RPM")" && pwd)/$(basename "$OUT_RPM")"
cp "$BUILT_RPM" "$OUT_ABS"
echo "rpm-pkg: $OUT_ABS (Version=$RPM_VERSION)"
