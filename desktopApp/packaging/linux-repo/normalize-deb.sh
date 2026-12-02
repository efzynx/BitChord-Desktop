#!/usr/bin/env bash
#
# Normalizes a jpackage .deb so its internal DEBIAN/control version reflects Debian pre-release
# ordering (~ instead of -) and includes Ubuntu 22.04/24.04+ ALSA runtime dependencies.
#
# Usage: normalize-deb.sh <input.deb> <output.deb> <raw-version>
set -euo pipefail

IN_DEB=${1:?usage: normalize-deb.sh <input.deb> <output.deb> <raw-version>}
OUT_DEB=${2:?usage: normalize-deb.sh <input.deb> <output.deb> <raw-version>}
RAW_VERSION=${3:?usage: normalize-deb.sh <input.deb> <output.deb> <raw-version>}

[ -f "$IN_DEB" ] || { echo "Input .deb not found: $IN_DEB" >&2; exit 1; }

format_deb_version() {
    local v="${1#v}"
    if [[ "$v" == *-* ]]; then
        printf '%s~%s' "${v%%-*}" "${v#*-}"
    else
        printf '%s' "$v"
    fi
}

DEB_VERSION="$(format_deb_version "$RAW_VERSION")"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

dpkg-deb -R "$IN_DEB" "$WORK/pkg"
CONTROL="$WORK/pkg/DEBIAN/control"
[ -f "$CONTROL" ] || { echo "Missing DEBIAN/control inside $IN_DEB" >&2; exit 1; }

python3 - "$WORK/pkg" "$DEB_VERSION" <<'PY'
import pathlib, sys

pkg_dir = pathlib.Path(sys.argv[1])
deb_ver = sys.argv[2]
control_path = pkg_dir / "DEBIAN" / "control"
lines = control_path.read_text(encoding="utf-8").splitlines()
out = []
saw_homepage = False
saw_section = False

for line in lines:
    if not line.strip():
        continue
    if line.startswith("Version:"):
        out.append(f"Version: {deb_ver}")
    elif line.startswith("Maintainer:"):
        out.append("Maintainer: efzynx <efzynx@users.noreply.github.com>")
    elif line.startswith("Homepage:"):
        out.append("Homepage: https://github.com/efzynx/BitChord-Desktop")
        saw_homepage = True
    elif line.startswith("Section:"):
        out.append("Section: sound")
        saw_section = True
    elif line.startswith("Depends:"):
        deps = line[len("Depends:"):].strip()
        extra = ["libasound2t64 | libasound2", "xdg-utils"]
        existing = {d.strip() for d in deps.split(",") if d.strip()}
        for e in extra:
            if e not in existing and not any(part.strip() in existing for part in e.split("|")):
                deps = f"{deps}, {e}" if deps else e
        out.append(f"Depends: {deps}")
    else:
        out.append(line)

if not saw_section:
    out.append("Section: sound")
if not saw_homepage:
    out.append("Homepage: https://github.com/efzynx/BitChord-Desktop")

control_path.write_text("\n".join(out) + "\n", encoding="utf-8")

# Prevent dpkg postinst/prerm exit code 3 on headless/minimal systems lacking /usr/share/desktop-directories.
for script_name in ("postinst", "prerm"):
    script_path = pkg_dir / "DEBIAN" / script_name
    if not script_path.is_file():
        continue
    updated = []
    for line in script_path.read_text(encoding="utf-8").splitlines():
        stripped = line.lstrip()
        indent = line[: len(line) - len(stripped)]
        if stripped.startswith("xdg-desktop-menu ") or stripped.startswith("xdg-icon-resource "):
            if script_name == "postinst":
                updated.append(f"{indent}mkdir -p /usr/share/desktop-directories 2>/dev/null || true")
            updated.append(f"{line} || true" if "||" not in stripped else line)
        else:
            updated.append(line)
    script_path.write_text("\n".join(updated) + "\n", encoding="utf-8")
    script_path.chmod(0o755)
PY

# Inject /usr/bin/bitchord wrapper if jpackage did not create one.
mkdir -p "$WORK/pkg/usr/bin"
if [ ! -e "$WORK/pkg/usr/bin/bitchord" ] && [ -e "$WORK/pkg/opt/bitchord/bin/BitChord" ]; then
    cat > "$WORK/pkg/usr/bin/bitchord" <<'EOF'
#!/bin/sh
if [ -n "${WAYLAND_DISPLAY:-}" ] || [ "${XDG_SESSION_TYPE:-}" = "wayland" ]; then
    export _JAVA_AWT_WM_NONREPARENTING="${_JAVA_AWT_WM_NONREPARENTING:-1}"
fi
exec /opt/bitchord/bin/BitChord "$@"
EOF
    chmod 755 "$WORK/pkg/usr/bin/bitchord"
fi

mkdir -p "$(dirname "$OUT_DEB")"
OUT_ABS="$(cd "$(dirname "$OUT_DEB")" && pwd)/$(basename "$OUT_DEB")"
fakeroot dpkg-deb -Zxz --build "$WORK/pkg" "$OUT_ABS"
echo "normalized deb: $OUT_ABS (Version=$DEB_VERSION)"
