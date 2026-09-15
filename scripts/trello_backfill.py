"""
One-time (or re-runnable) import of existing GitHub issues and PRs into
the Trello board. Safe to run more than once: it uses the same
find-or-create logic as trello_sync.py, so re-running just re-syncs
everything instead of creating duplicates.

Triggered manually via the "Backfill Trello board from GitHub" Actions
workflow (workflow_dispatch), or can be run locally:

    export TRELLO_API_KEY=...
    export TRELLO_TOKEN=...
    export TRELLO_BOARD_ID=...
    export TRELLO_LIST_NEW_ISSUES=...
    export TRELLO_LIST_IN_PROGRESS=...
    export TRELLO_LIST_OPEN_PRS=...
    export TRELLO_LIST_DONE=...
    export GITHUB_TOKEN=ghp_...           # needs repo:read
    export GITHUB_REPOSITORY=owner/repo
    export STATE=all                      # open | closed | all
    python scripts/trello_backfill.py
"""

import os
import sys
import time

import requests

from trello_common import env, get_lists, sync_issue, sync_pr

GITHUB_API = "https://api.github.com"


def github_headers():
    token = env("GITHUB_TOKEN")
    return {
        "Authorization": f"Bearer {token}",
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
    }


def paginate(url, params):
    params = dict(params)
    params["per_page"] = 100
    page = 1
    while True:
        params["page"] = page
        resp = requests.get(url, headers=github_headers(), params=params, timeout=30)
        resp.raise_for_status()
        batch = resp.json()
        if not batch:
            return
        for item in batch:
            yield item
        if len(batch) < params["per_page"]:
            return
        page += 1
        time.sleep(0.2)  # be polite to both APIs' rate limits


def main():
    repo_full_name = env("GITHUB_REPOSITORY")
    state = os.environ.get("STATE", "open")
    board_id = env("TRELLO_BOARD_ID")
    lists = get_lists()

    owner_repo = repo_full_name
    issues_url = f"{GITHUB_API}/repos/{owner_repo}/issues"
    pulls_url = f"{GITHUB_API}/repos/{owner_repo}/pulls"

    issue_count = 0
    pr_count = 0

    # GitHub's /issues endpoint returns PRs too (they're "issues" under the
    # hood) - each PR entry has a "pull_request" key we use to skip it here
    # and handle it via the dedicated /pulls endpoint instead, since that
    # gives us merged status and richer PR data.
    for issue in paginate(issues_url, {"state": state}):
        if "pull_request" in issue:
            continue
        sync_issue(repo_full_name, issue, lists, board_id)
        issue_count += 1

    for pr in paginate(pulls_url, {"state": state}):
        sync_pr(repo_full_name, pr, lists, board_id)
        pr_count += 1

    print(f"\nBackfill complete: {issue_count} issue(s), {pr_count} PR(s) synced to Trello.")


if __name__ == "__main__":
    if not os.environ.get("GITHUB_TOKEN") or not os.environ.get("GITHUB_REPOSITORY"):
        print("Set GITHUB_TOKEN and GITHUB_REPOSITORY before running this script.", file=sys.stderr)
        sys.exit(1)
    main()
