#!/usr/bin/env bash
#
# Updates static APT and DNF/RPM metadata inside a local checkout of `BitChord-linux-repo`
# without storing >300 MB binaries inside Git. APT points Filename to pool/<tag>/<deb>, which
# the Cloudflare Worker 302-redirects to GitHub Releases; DNF repodata uses xml:base pointing
# straight at GitHub Releases.
#
# Required tools: dpkg-scanpackages, apt-ftparchive, createrepo_c, gpg, gzip
# Usage:
#   update-linux-repo.sh \
#     --repo-dir <checkout-dir> \
#     --channel <stable|beta> \
#     --tag <v1.10.1-rc.1> \
#     --version <1.10.1-rc.1> \
#     --deb <path/to/bitchord_*.deb> \
#     --rpm <path/to/bitchord-*.rpm> \
#     --gpg-key-id <FINGERPRINT> \
#     --base-url <https://pkg-bitchord.efzyn.my.id> \
#     [--gpg-passphrase <pass>]
set -euo pipefail

REPO_DIR=""
CHANNEL=""
TAG_NAME=""
VERSION=""
DEB_FILE=""
RPM_FILE=""
GPG_KEY_ID=""
GPG_PASSPHRASE=""
BASE_URL="https://pkg-bitchord.efzyn.my.id"

while [ "$#" -gt 0 ]; do
    case "$1" in
        --repo-dir) REPO_DIR="$2"; shift 2 ;;
        --channel) CHANNEL="$2"; shift 2 ;;
        --tag) TAG_NAME="$2"; shift 2 ;;
        --version) VERSION="$2"; shift 2 ;;
        --deb) DEB_FILE="$2"; shift 2 ;;
        --rpm) RPM_FILE="$2"; shift 2 ;;
        --gpg-key-id) GPG_KEY_ID="$2"; shift 2 ;;
        --gpg-passphrase) GPG_PASSPHRASE="$2"; shift 2 ;;
        --base-url) BASE_URL="${2%/}"; shift 2 ;;
        *) echo "Unknown argument: $1" >&2; exit 1 ;;
    esac
done

[ -n "$REPO_DIR" ] && [ -n "$CHANNEL" ] && [ -n "$TAG_NAME" ] && [ -n "$DEB_FILE" ] && [ -n "$RPM_FILE" ] && [ -n "$GPG_KEY_ID" ] || {
    echo "Missing required arguments" >&2
    exit 1
}

[ "$CHANNEL" = "stable" ] || [ "$CHANNEL" = "beta" ] || {
    echo "Invalid --channel '$CHANNEL' (expected stable or beta)" >&2
    exit 1
}

gpg_sign() {
    if [ -n "$GPG_PASSPHRASE" ]; then
        gpg --batch --yes --pinentry-mode loopback --passphrase "$GPG_PASSPHRASE" --default-key "$GPG_KEY_ID" "$@"
    else
        gpg --batch --yes --default-key "$GPG_KEY_ID" "$@"
    fi
}

mkdir -p "$REPO_DIR"

# Export armored + binary GPG public keys.
gpg --batch --yes --armor --export "$GPG_KEY_ID" > "$REPO_DIR/KEY.gpg"
gpg --batch --yes --export "$GPG_KEY_ID" > "$REPO_DIR/bitchord-archive-keyring.gpg"

DEB_BASENAME="$(basename "$DEB_FILE")"
RPM_BASENAME="$(basename "$RPM_FILE")"

DEB_STAGE="$(mktemp -d)"
RPM_STAGE="$(mktemp -d)"
RPM_DB_DIR="$(mktemp -d)"
trap 'rm -rf "$DEB_STAGE" "$RPM_STAGE" "$RPM_DB_DIR"' EXIT

# Verify GPG signature embedded in .rpm using an isolated RPM keystore (no root needed),
# and ensure an RPM v4 RSA header signature is present for Fedora/RHEL/openSUSE RPM 4.x compatibility.
rpm --dbpath "$RPM_DB_DIR" --initdb
rpm --dbpath "$RPM_DB_DIR" --import "$REPO_DIR/KEY.gpg"
rpm --dbpath "$RPM_DB_DIR" --checksig "$RPM_FILE"
RSA_SIG="$(rpm --dbpath "$RPM_DB_DIR" -qp --qf '%{RSAHEADER:pgpsig}' "$RPM_FILE" 2>/dev/null || true)"
if [ -z "$RSA_SIG" ] || [ "$RSA_SIG" = "(none)" ]; then
    echo "ERROR: $RPM_FILE is missing an RPM v4 RSAHEADER signature required by Fedora/RHEL dnf." >&2
    exit 1
fi

# --- APT metadata (dists/<channel>/main/binary-amd64) ---
APT_DIST="$REPO_DIR/dists/$CHANNEL"
APT_BIN="$APT_DIST/main/binary-amd64"
rm -rf "$APT_DIST"
mkdir -p "$APT_BIN"

cp "$DEB_FILE" "$DEB_STAGE/$DEB_BASENAME"
(
    cd "$DEB_STAGE"
    dpkg-scanpackages --multiversion . /dev/null > Packages.raw
    sed "s|^Filename: \./|Filename: pool/${TAG_NAME}/|g; s|^Filename: ${DEB_BASENAME}|Filename: pool/${TAG_NAME}/${DEB_BASENAME}|g" \
        Packages.raw > "$APT_BIN/Packages"
)
gzip -k -f -9 -n "$APT_BIN/Packages"

APT_CONF="$(mktemp)"
cat > "$APT_CONF" <<EOF
APT::FTPArchive::Release {
    Origin "BitChord Desktop";
    Label "BitChord Desktop ($CHANNEL)";
    Suite "$CHANNEL";
    Codename "$CHANNEL";
    Architectures "amd64";
    Components "main";
    Description "BitChord Desktop Linux APT Repository ($CHANNEL)";
};
EOF
apt-ftparchive -c "$APT_CONF" release "$APT_DIST" > "$APT_DIST/Release"
rm -f "$APT_CONF"

rm -f "$APT_DIST/Release.gpg" "$APT_DIST/InRelease"
gpg_sign --detach-sign --armor -o "$APT_DIST/Release.gpg" "$APT_DIST/Release"
gpg_sign --clearsign -o "$APT_DIST/InRelease" "$APT_DIST/Release"

# --- DNF/RPM metadata (rpm/<channel>/repodata with external xml:base) ---
RPM_REPO="$REPO_DIR/rpm/$CHANNEL"
rm -rf "$RPM_REPO"
mkdir -p "$RPM_REPO"

cp "$RPM_FILE" "$RPM_STAGE/$RPM_BASENAME"
createrepo_c \
    --baseurl="https://github.com/efzynx/BitChord-Desktop/releases/download/${TAG_NAME}" \
    --outputdir="$RPM_REPO" \
    "$RPM_STAGE"

rm -f "$RPM_REPO/repodata/repomd.xml.asc"
gpg_sign --detach-sign --armor -o "$RPM_REPO/repodata/repomd.xml.asc" "$RPM_REPO/repodata/repomd.xml"

cat > "$REPO_DIR/bitchord.repo" <<EOF
[bitchord-desktop]
name=BitChord Desktop (Stable)
baseurl=${BASE_URL}/rpm/stable
enabled=1
gpgcheck=1
repo_gpgcheck=1
gpgkey=${BASE_URL}/KEY.gpg
metadata_expire=5m
EOF

cat > "$REPO_DIR/bitchord-beta.repo" <<EOF
[bitchord-desktop-beta]
name=BitChord Desktop (Beta / RC)
baseurl=${BASE_URL}/rpm/beta
enabled=1
gpgcheck=1
repo_gpgcheck=1
gpgkey=${BASE_URL}/KEY.gpg
metadata_expire=5m
EOF

touch "$REPO_DIR/.nojekyll"
if [ -n "${VERSION:-}" ]; then
    printf '%s\n' "$VERSION" > "$REPO_DIR/.latest-${CHANNEL}"
fi

STABLE_VER="$(cat "$REPO_DIR/.latest-stable" 2>/dev/null || echo 'Not published yet')"
BETA_VER="$(cat "$REPO_DIR/.latest-beta" 2>/dev/null || echo 'Not published yet')"

cat > "$REPO_DIR/index.html" <<HTML
<!doctype html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width,initial-scale=1" />
  <title>BitChord Desktop Linux Package Repository</title>
  <style>
    :root { color-scheme: dark; --bg:#0b0c12; --card:#141621; --edge:#262938; --fg:#f4f5f8; --muted:#9aa1b6; --accent:#5ec2f2; }
    body { margin:0; font:15px/1.6 system-ui,-apple-system,Segoe UI,Roboto,sans-serif; background:var(--bg); color:var(--fg); padding:40px 20px; }
    main { max-width:860px; margin:0 auto; }
    h1 { margin:0 0 6px; font-size:28px; }
    p.sub { color:var(--muted); margin:0 0 28px; }
    .card { background:var(--card); border:1px solid var(--edge); border-radius:14px; padding:18px 20px; margin-bottom:16px; }
    h2 { margin:0 0 10px; font-size:18px; color:var(--accent); }
    pre { margin:10px 0 0; padding:12px 14px; background:#090a10; border:1px solid var(--edge); border-radius:10px; overflow:auto; font-size:13px; }
    code { font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace; }
  </style>
</head>
<body>
<main>
  <h1>BitChord Desktop — Linux Package Repository</h1>
  <p class="sub">Stable: <code>${STABLE_VER}</code> &nbsp;|&nbsp; Beta / RC: <code>${BETA_VER}</code></p>

  <div class="card">
    <h2>Debian / Ubuntu / Linux Mint / Pop!_OS (APT)</h2>
    <pre><code>curl -fsSL ${BASE_URL}/KEY.gpg | sudo gpg --dearmor -o /usr/share/keyrings/bitchord-desktop.gpg
echo "deb [arch=amd64 signed-by=/usr/share/keyrings/bitchord-desktop.gpg] ${BASE_URL} stable main" | sudo tee /etc/apt/sources.list.d/bitchord-desktop.list
sudo apt update && sudo apt install bitchord</code></pre>
    <p class="sub" style="margin:10px 0 0">For Beta / RC testing (e.g. 1.10.1-rc.1), replace <code>stable</code> with <code>beta</code>.</p>
  </div>

  <div class="card">
    <h2>Fedora / RHEL / openSUSE (DNF)</h2>
    <pre><code>sudo curl -fsSL ${BASE_URL}/bitchord.repo -o /etc/yum.repos.d/bitchord-desktop.repo
sudo dnf install bitchord</code></pre>
    <p class="sub" style="margin:10px 0 0">For Beta / RC channel, use <code>${BASE_URL}/bitchord-beta.repo</code>.</p>
  </div>

  <div class="card">
    <h2>Arch Linux / CachyOS / EndeavourOS / Manjaro (AUR &amp; Pacman)</h2>
    <pre><code>yay -S bitchord-desktop-bin
# or paru -S bitchord-desktop-bin
# or install .pkg.tar.zst directly from GitHub Releases:
sudo pacman -U bitchord-&lt;version&gt;-1-x86_64.pkg.tar.zst</code></pre>
  </div>
</main>
</body>
</html>
HTML

echo "Updated BitChord-linux-repo ($CHANNEL) for $VERSION ($TAG_NAME)"
