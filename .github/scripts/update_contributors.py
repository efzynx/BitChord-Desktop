#!/usr/bin/env python3
"""Update top-20 Contributors pill SVGs on assets branch and links in README.md."""

from __future__ import annotations

import base64
import hashlib
import html
import json
import os
import re
import sys
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from typing import Any

START_MARKER = "<!-- CONTRIBUTORS:START -->"
END_MARKER = "<!-- CONTRIBUTORS:END -->"
VALID_LOGIN_RE = re.compile(r"^[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?$")
EXCLUDED_ISSUE_LABELS = {"spam", "invalid"}
DEFAULT_MAX_CONTRIBUTORS = 20


@dataclass
class ContributorStats:
    """Aggregated non-bot contributor activity for BitChord Desktop."""

    login: str
    user_id: int
    merged_prs: int = 0
    open_prs: int = 0
    issues: int = 0

    def role_label(self, maintainer: str) -> str:
        """Return a concise English role summary without emojis."""
        if self.login.lower() == maintainer.lower():
            return "Maintainer"

        roles: list[str] = []
        if self.merged_prs > 0:
            roles.append("Code")
        elif self.open_prs > 0:
            roles.append("Open PR")
        if self.issues > 0:
            roles.append("Issues")
        return " · ".join(roles) if roles else "Contributor"

    def accent_color(self, maintainer: str) -> str:
        """Return subtle accent ring hex color per contribution type."""
        if self.login.lower() == maintainer.lower():
            return "#38bdf8"
        if self.merged_prs > 0:
            return "#34d399"
        if self.open_prs > 0:
            return "#f59e0b"
        return "#818cf8"

    def sort_key(self, maintainer: str) -> tuple[int, int, int, int, str]:
        """Order maintainer first, then by PR and issue activity."""
        is_maintainer = 0 if self.login.lower() == maintainer.lower() else 1
        return (
            is_maintainer,
            -self.merged_prs,
            -self.open_prs,
            -self.issues,
            self.login.lower(),
        )


def github_get_paginated(
    repo: str, endpoint: str, token: str | None
) -> list[dict[str, Any]]:
    """Fetch all pages of a GitHub REST API collection endpoint."""
    items: list[dict[str, Any]] = []
    page = 1
    while True:
        query = urllib.parse.urlencode({"state": "all", "per_page": 100, "page": page})
        url = f"https://api.github.com/repos/{repo}/{endpoint}?{query}"
        headers = {
            "Accept": "application/vnd.github+json",
            "User-Agent": "BitChord-Desktop-Contributors-Bot",
            "X-GitHub-Api-Version": "2022-11-28",
        }
        if token:
            headers["Authorization"] = f"Bearer {token}"

        request = urllib.request.Request(url, headers=headers)
        with urllib.request.urlopen(request, timeout=30) as response:
            batch = json.loads(response.read().decode("utf-8"))
        if not batch:
            break
        items.extend(batch)
        if len(batch) < 100:
            break
        page += 1
    return items


def fetch_avatar_data_uri(user_id: int) -> str:
    """Download a compact GitHub avatar and encode as a data URI for SVG embedding."""
    url = f"https://avatars.githubusercontent.com/u/{user_id}?v=4&s=96"
    request = urllib.request.Request(
        url,
        headers={"User-Agent": "BitChord-Desktop-Contributors-Bot"},
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        content_type = (
            response.headers.get("Content-Type", "image/png").split(";")[0].strip()
        )
        if content_type not in {"image/png", "image/jpeg", "image/webp", "image/gif"}:
            content_type = "image/png"
        encoded = base64.b64encode(response.read()).decode("ascii")
    return f"data:{content_type};base64,{encoded}"


def is_valid_human_user(user: dict[str, Any] | None) -> bool:
    """Filter out null, bot, and malformed GitHub accounts."""
    if not user:
        return False
    login = user.get("login")
    user_id = user.get("id")
    user_type = user.get("type", "")
    if not isinstance(login, str) or not isinstance(user_id, int):
        return False
    if user_type == "Bot" or login.endswith("[bot]"):
        return False
    return bool(VALID_LOGIN_RE.match(login))


def collect_contributors(
    pulls: list[dict[str, Any]],
    issues: list[dict[str, Any]],
    maintainer: str,
) -> list[ContributorStats]:
    """Build sorted contributor records from repository PRs and issues."""
    by_login: dict[str, ContributorStats] = {}

    def get_or_create(user: dict[str, Any]) -> ContributorStats:
        login = user["login"]
        stats = by_login.get(login)
        if stats is None:
            stats = ContributorStats(login=login, user_id=int(user["id"]))
            by_login[login] = stats
        return stats

    for pr in pulls:
        user = pr.get("user")
        if not is_valid_human_user(user):
            continue
        stats = get_or_create(user)
        if pr.get("merged_at"):
            stats.merged_prs += 1
        elif pr.get("state") == "open":
            stats.open_prs += 1

    for issue in issues:
        # GitHub's /issues endpoint includes pull requests; handle those via /pulls only.
        if "pull_request" in issue:
            continue
        labels = {
            str(label.get("name", "")).strip().lower()
            for label in issue.get("labels", [])
            if isinstance(label, dict)
        }
        if labels & EXCLUDED_ISSUE_LABELS:
            continue
        user = issue.get("user")
        if not is_valid_human_user(user):
            continue
        get_or_create(user).issues += 1

    active = [
        stats
        for stats in by_login.values()
        if stats.merged_prs > 0
        or stats.open_prs > 0
        or stats.issues > 0
        or stats.login.lower() == maintainer.lower()
    ]
    return sorted(active, key=lambda item: item.sort_key(maintainer))


def render_contributor_svg(
    member: ContributorStats, maintainer: str, avatar_data_uri: str
) -> str:
    """Render a rounded dark glass pill SVG card matching BitChord badges."""
    role = member.role_label(maintainer)
    accent = member.accent_color(maintainer)
    safe_login = html.escape(member.login, quote=True)
    safe_role = html.escape(role, quote=True)

    # Approximate pixel width for sans-serif text at 13px bold / 10.5px regular.
    login_width = len(member.login) * 7.8
    role_width = len(role) * 6.0
    width = max(148, min(280, int(56 + max(login_width, role_width) + 18)))
    height = 52
    rect_w = width - 1.5
    rect_h = height - 1.5
    grad_id = f"bg_{member.user_id}"
    clip_id = f"clip_{member.user_id}"

    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" '
        f'xmlns:xlink="http://www.w3.org/1999/xlink" '
        f'width="{width}" height="{height}" viewBox="0 0 {width} {height}">\n'
        f"  <defs>\n"
        f'    <linearGradient id="{grad_id}" x1="0%" y1="0%" x2="0%" y2="100%">\n'
        f'      <stop offset="0%" stop-color="#1c202a"/>\n'
        f'      <stop offset="100%" stop-color="#12151d"/>\n'
        f"    </linearGradient>\n"
        f'    <clipPath id="{clip_id}">\n'
        f'      <circle cx="26" cy="26" r="15.5"/>\n'
        f"    </clipPath>\n"
        f"  </defs>\n"
        f'  <rect x="0.75" y="0.75" width="{rect_w}" height="{rect_h}" rx="12" '
        f'fill="url(#{grad_id})" stroke="#2d3342" stroke-width="1.5"/>\n'
        f'  <circle cx="26" cy="26" r="16.5" fill="none" stroke="{accent}" '
        f'stroke-opacity="0.75" stroke-width="1.5"/>\n'
        f'  <image x="10.5" y="10.5" width="31" height="31" '
        f'clip-path="url(#{clip_id})" preserveAspectRatio="xMidYMid slice" '
        f'xlink:href="{avatar_data_uri}" href="{avatar_data_uri}"/>\n'
        f'  <text x="52" y="22.5" fill="#f0f6fc" '
        f'font-family="-apple-system, BlinkMacSystemFont, \'Segoe UI\', Roboto, sans-serif" '
        f'font-size="13" font-weight="600">{safe_login}</text>\n'
        f'  <text x="52" y="38" fill="#8b949e" '
        f'font-family="-apple-system, BlinkMacSystemFont, \'Segoe UI\', Roboto, sans-serif" '
        f'font-size="10.5" font-weight="500">{safe_role}</text>\n'
        f"</svg>\n"
    )


def sync_contributor_svgs(
    contributors: list[ContributorStats], maintainer: str, assets_dir: Path
) -> dict[str, str]:
    """Write top contributor SVG cards into assets_dir/contributors and return hashes."""
    out_dir = assets_dir / "contributors"
    out_dir.mkdir(parents=True, exist_ok=True)

    active_files: set[str] = set()
    hashes: dict[str, str] = {}

    for member in contributors:
        filename = f"{member.login}.svg"
        active_files.add(filename)
        svg_path = out_dir / filename

        # Always refresh avatar + role SVG so new avatars or role promotions stay current.
        avatar_uri = fetch_avatar_data_uri(member.user_id)
        svg_content = render_contributor_svg(member, maintainer, avatar_uri)
        hashes[member.login] = hashlib.sha256(svg_content.encode("utf-8")).hexdigest()[
            :8
        ]

        if not svg_path.exists() or svg_path.read_text(encoding="utf-8") != svg_content:
            svg_path.write_text(svg_content, encoding="utf-8")

    # Remove SVG files that dropped out of the top-N window.
    for existing in out_dir.glob("*.svg"):
        if existing.name not in active_files:
            existing.unlink()

    return hashes


def render_markdown_block(
    repo: str,
    top_contributors: list[ContributorStats],
    total_count: int,
    maintainer: str,
    svg_hashes: dict[str, str],
) -> str:
    """Render borderless centered pill links for README.md."""
    if not top_contributors:
        return "_No contributors recorded yet._"

    items: list[str] = []
    for member in top_contributors:
        safe_login = html.escape(member.login, quote=True)
        safe_role = html.escape(member.role_label(maintainer), quote=True)
        version_tag = svg_hashes[member.login]
        img_url = (
            f"https://raw.githubusercontent.com/{repo}/assets/contributors/"
            f"{safe_login}.svg?v={version_tag}"
        )
        profile_url = f"https://github.com/{safe_login}"
        items.append(
            f'  <a href="{profile_url}"><img src="{img_url}" '
            f'alt="{safe_login} - {safe_role}" height="52" /></a>'
        )

    lines = ['<p align="center">', "\n  &nbsp;\n".join(items), "</p>"]
    if total_count > len(top_contributors):
        lines.append(
            f'<p align="center"><sub>Showing top {len(top_contributors)} of '
            f'{total_count} contributors &bull; '
            f'<a href="https://github.com/{repo}/graphs/contributors">'
            f"View all insights</a></sub></p>"
        )
    return "\n".join(lines)


def update_readme(readme_path: Path, rendered_block: str) -> bool:
    """Replace content between contributor markers in README.md if changed."""
    content = readme_path.read_text(encoding="utf-8")
    start_idx = content.find(START_MARKER)
    end_idx = content.find(END_MARKER)
    if start_idx == -1 or end_idx == -1 or end_idx <= start_idx:
        raise ValueError("Missing valid CONTRIBUTORS markers in README.md")

    replacement = f"{START_MARKER}\n{rendered_block}\n{END_MARKER}"
    updated = content[:start_idx] + replacement + content[end_idx + len(END_MARKER) :]
    if updated == content:
        return False

    readme_path.write_text(updated, encoding="utf-8")
    return True


def main() -> int:
    repo = os.environ.get("GITHUB_REPOSITORY", "efzynx/BitChord-Desktop").strip()
    maintainer = os.environ.get("BITCHORD_MAINTAINER", repo.split("/")[0]).strip()
    token = os.environ.get("GITHUB_TOKEN") or os.environ.get("GH_TOKEN")
    readme_path = Path(os.environ.get("README_PATH", "README.md"))
    assets_dir = Path(os.environ.get("ASSETS_DIR", "_assets"))
    max_contributors = int(
        os.environ.get("MAX_CONTRIBUTORS", str(DEFAULT_MAX_CONTRIBUTORS))
    )

    try:
        pulls = github_get_paginated(repo, "pulls", token)
        issues = github_get_paginated(repo, "issues", token)
    except urllib.error.HTTPError as err:
        print(f"GitHub API request failed: HTTP {err.code}", file=sys.stderr)
        return 1

    all_contributors = collect_contributors(pulls, issues, maintainer)
    top_contributors = all_contributors[:max_contributors]
    svg_hashes = sync_contributor_svgs(top_contributors, maintainer, assets_dir)
    rendered = render_markdown_block(
        repo, top_contributors, len(all_contributors), maintainer, svg_hashes
    )
    changed = update_readme(readme_path, rendered)
    print(
        f"Processed {len(top_contributors)}/{len(all_contributors)} "
        f"contributors (readme_changed={changed})."
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
