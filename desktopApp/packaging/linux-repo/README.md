# BitChord Desktop Linux Package Distribution

This directory automates self-hosted APT (`apt`), DNF (`dnf`), and AUR (`paru` / `yay`) distribution for BitChord Desktop.

## Architecture

- Large installers (`> 300 MB` `.deb`, `.rpm`, `.tar.gz`, `.pkg.tar.zst`) stay exclusively on GitHub Releases (`efzynx/BitChord-Desktop`).
- `efzynx/BitChord-linux-repo` (`gh-pages` branch) hosts only lightweight signed repository metadata (`dists/`, `rpm/`, `KEY.gpg`, `bitchord.repo`, `index.html`) pushed via orphan commits so the repository remains under 1 MB.
- `cloudflare-worker/worker.js` serves metadata from GitHub Pages and issues HTTP `302` redirects for `/pool/<tag>/<file>` directly to GitHub Releases so `apt` works cleanly without storing `.deb` files inside Git.

## One-Time Setup Checklist

### 1. Generate a GPG Signing Key (5–10 Year Expiry)

```bash
gpg --full-generate-key
# Select RSA and RSA (4096 bits), 5y or 10y expiration, name: BitChord Desktop Packaging
gpg --list-secret-keys --keyid-format LONG
```

Note the 16-character or full fingerprint `KEY_ID`, then export it in Base64 for GitHub Secrets:

```bash
gpg --armor --export-secret-keys "$KEY_ID" | base64 -w 0 > private-key.b64
```

Delete `private-key.b64` from disk after saving the secrets below.

### 2. GitHub Repository Secrets & Variables (`efzynx/BitChord-Desktop`)

Add these **Secrets**:
- `LINUX_PKG_GPG_PRIVATE_KEY_BASE64`: contents of `private-key.b64`
- `LINUX_PKG_GPG_PASSPHRASE`: passphrase for that GPG key (leave empty if none)
- `LINUX_PKG_GPG_KEY_ID`: GPG fingerprint / key ID
- `LINUX_REPO_PUSH_TOKEN`: fine-grained GitHub PAT with `Contents: Read and write` permission on `efzynx/BitChord-linux-repo`
- `AUR_SSH_PRIVATE_KEY_BASE64`: `base64 -w 0 ~/.ssh/id_ed25519_aur` (private key registered at `aur.archlinux.org`)
- `AUR_SSH_PASSPHRASE`: passphrase for your AUR SSH key (optional if key has no passphrase)
- `AUR_USERNAME`: your AUR username

Add this **Variable** (optional once Cloudflare custom domain is bound):
- `LINUX_REPO_BASE_URL`: base URL of your Cloudflare Worker / custom domain (defaults to `https://pkg-bitchord.efzyn.my.id`)

### 3. Deploy the Cloudflare Worker & Enable GitHub Pages

1. In `efzynx/BitChord-linux-repo` **Settings -> Pages**, set Source to **Deploy from a branch -> `gh-pages` (`/`)**.
2. Deploy the Worker from `desktopApp/packaging/linux-repo/cloudflare-worker/`:
   ```bash
   npx wrangler deploy
   ```
3. Bind your Cloudflare domain route (e.g. `pkg-bitchord.efzyn.my.id/*`) or use the `*.workers.dev` URL as `LINUX_REPO_BASE_URL`.

### 4. Register `bitchord-desktop-bin` on AUR

Initialize the empty `bitchord-desktop-bin` package repository once from `aur@aur.archlinux.org` or run `./desktopApp/packaging/aur/generate-aur.sh` after publishing a release tarball.

## Testing Pre-Release (`1.10.1-rc.1`)

Trigger **Desktop Multi-Platform Release** (`workflow_dispatch`) with:
- `version`: `1.10.1-rc.1`
- `prerelease`: `true`

The workflow normalizes:
- Debian `.deb` `Version:` -> `1.10.1~rc.1` (beta APT channel)
- RPM `.rpm` `Version:` -> `1.10.1~rc.1` (beta DNF channel, GPG-signed)
- Arch `.pkg.tar.zst` `pkgver` -> `1.10.1rc1-1`

All three sort strictly below stable `1.10.1` so upgrading to `1.10.1` later works automatically.
