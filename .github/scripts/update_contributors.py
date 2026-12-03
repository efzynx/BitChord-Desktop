#!/usr/bin/env python3
"""Update the Contributors table in README.md from repository PRs and issues."""

from __future__ import annotations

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
COLUMNS_PER_ROW = 6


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
        return ", ".join(roles) if roles else "Contributor"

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


def render_table(contributors: list[ContributorStats], maintainer: str) -> str:
    """Render an accessible GitHub-compatible HTML contributor grid."""
    if not contributors:
        return "_No contributors recorded yet._"

    rows: list[str] = []
    for index in range(0, len(contributors), COLUMNS_PER_ROW):
        chunk = contributors[index : index + COLUMNS_PER_ROW]
        cells: list[str] = []
        for member in chunk:
            safe_login = html.escape(member.login, quote=True)
            safe_role = html.escape(member.role_label(maintainer), quote=True)
            avatar_url = f"https://avatars.githubusercontent.com/u/{member.user_id}?v=4&s=96"
            profile_url = f"https://github.com/{safe_login}"
            cells.append(
                "    <td align=\"center\" valign=\"top\" width=\"120px\">\n"
                f"      <a href=\"{profile_url}\"><img src=\"{avatar_url}\" width=\"64\" alt=\"{safe_login}\" /><br /><sub><b>{safe_login}</b></sub></a><br /><sub>{safe_role}</sub>\n"
                "    </td>"
            )
        rows.append("  <tr>\n" + "\n".join(cells) + "\n  </tr>")

    return "<table>\n" + "\n".join(rows) + "\n</table>"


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

    try:
        pulls = github_get_paginated(repo, "pulls", token)
        issues = github_get_paginated(repo, "issues", token)
    except urllib.error.HTTPError as err:
        print(f"GitHub API request failed: HTTP {err.code}", file=sys.stderr)
        return 1

    contributors = collect_contributors(pulls, issues, maintainer)
    rendered = render_table(contributors, maintainer)
    changed = update_readme(readme_path, rendered)
    print(f"Processed {len(contributors)} contributors (changed={changed}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
