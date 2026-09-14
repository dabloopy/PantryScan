"""
Shared helpers for syncing GitHub issues/PRs to a Trello board.

Used by both trello_sync.py (fires on a single GitHub webhook event) and
trello_backfill.py (bulk-imports existing issues/PRs). Keeping the logic
here means both scripts make identical decisions about which Trello list
a card belongs in.
"""

import os
import sys
import time
import requests

TRELLO_API = "https://api.trello.com/1"

# Trello caps requests at 100/10s per token and 300/10s per API key. The
# live sync (one event at a time) never gets close, but the backfill
# script can burst past that on a repo with hundreds of issues/PRs, since
# it makes 1-2 Trello calls per item back to back. Retry with backoff
# instead of failing the whole run on a 429.
MAX_RETRIES = 5


def _request_with_retry(method, url, **kwargs):
    for attempt in range(MAX_RETRIES):
        resp = requests.request(method, url, timeout=30, **kwargs)
        if resp.status_code != 429:
            resp.raise_for_status()
            return resp
        retry_after = resp.headers.get("Retry-After")
        wait = float(retry_after) if retry_after else (2 ** attempt)
        print(f"Trello rate limit hit, retrying in {wait:.1f}s (attempt {attempt + 1}/{MAX_RETRIES})")
        time.sleep(wait)
    # One last attempt, let it raise if it still fails.
    resp = requests.request(method, url, timeout=30, **kwargs)
    resp.raise_for_status()
    return resp

# Label that marks an issue as actively being worked on. Change this (or
# create the label in your repo) to match your workflow.
INPROGRESS_LABEL = os.environ.get("INPROGRESS_LABEL", "in-progress")


def env(name, required=True):
    val = os.environ.get(name)
    if required and not val:
        print(f"Missing required environment variable: {name}", file=sys.stderr)
        sys.exit(1)
    return val


def trello_auth_params():
    return {
        "key": env("TRELLO_API_KEY"),
        "token": env("TRELLO_TOKEN"),
    }


def get_lists():
    """List IDs for the four columns this sync manages, from env/secrets."""
    return {
        "new_issues": env("TRELLO_LIST_NEW_ISSUES"),
        "in_progress": env("TRELLO_LIST_IN_PROGRESS"),
        "open_prs": env("TRELLO_LIST_OPEN_PRS"),
        "done": env("TRELLO_LIST_DONE"),
    }


def ref_marker(repo_full_name, kind, number):
    """A stable, greppable marker embedded in every card's description so
    we can find the right card again later, no matter how its title or
    list has changed. kind is 'issue' or 'pr'."""
    return f"github-ref: {repo_full_name}#{kind}{number}"


def find_card(board_id, marker):
    """Search the whole board for a card containing this marker in its
    description. Returns the card dict (with id, idList, name, desc) or
    None."""
    resp = _request_with_retry(
        "GET",
        f"{TRELLO_API}/search",
        params={
            **trello_auth_params(),
            "query": f'"{marker}"',
            "idBoards": board_id,
            "modelTypes": "cards",
            "card_fields": "id,idList,name,desc,closed",
            "cards_limit": 1,
        },
    )
    cards = resp.json().get("cards", [])
    return cards[0] if cards else None


def create_card(list_id, name, desc):
    resp = _request_with_retry(
        "POST",
        f"{TRELLO_API}/cards",
        params={**trello_auth_params(), "idList": list_id, "name": name, "desc": desc},
    )
    return resp.json()


def update_card(card_id, **fields):
    resp = _request_with_retry(
        "PUT",
        f"{TRELLO_API}/cards/{card_id}",
        params={**trello_auth_params(), **fields},
    )
    return resp.json()


def desired_list_for_issue(issue, lists):
    if issue["state"] == "closed":
        return lists["done"]
    label_names = {l["name"] for l in issue.get("labels", []) if isinstance(l, dict)}
    if INPROGRESS_LABEL in label_names:
        return lists["in_progress"]
    return lists["new_issues"]


def desired_list_for_pr(pr, lists):
    # 'closed' covers both merged and closed-without-merging.
    if pr["state"] == "closed":
        return lists["done"]
    return lists["open_prs"]


def sync_issue(repo_full_name, issue, lists, board_id):
    number = issue["number"]
    marker = ref_marker(repo_full_name, "issue", number)
    name = f"\U0001F41B #{number} {issue['title']}"
    desc = f"{issue.get('body') or ''}\n\n{issue['html_url']}\n\n<!-- {marker} -->"
    target_list = desired_list_for_issue(issue, lists)

    existing = find_card(board_id, marker)
    if existing is None:
        card = create_card(target_list, name, desc)
        print(f"Created card for issue #{number} in list {target_list}")
        return card

    fields = {}
    if existing["name"] != name:
        fields["name"] = name
    if existing["desc"] != desc:
        fields["desc"] = desc
    if existing["idList"] != target_list:
        fields["idList"] = target_list
    if existing.get("closed") and issue["state"] != "closed":
        fields["closed"] = "false"
    if fields:
        update_card(existing["id"], **fields)
        print(f"Updated card for issue #{number}: {fields}")
    else:
        print(f"Issue #{number} already in sync")
    return existing


def sync_pr(repo_full_name, pr, lists, board_id):
    number = pr["number"]
    marker = ref_marker(repo_full_name, "pr", number)
    prefix = "\U0001F500"  # twisted arrows, for PRs
    name = f"{prefix} #{number} {pr['title']}"
    body = pr.get("body") or ""
    desc = f"{body}\n\n{pr['html_url']}\n\n<!-- {marker} -->"
    target_list = desired_list_for_pr(pr, lists)

    existing = find_card(board_id, marker)
    if existing is None:
        card = create_card(target_list, name, desc)
        print(f"Created card for PR #{number} in list {target_list}")
        return card

    fields = {}
    if existing["name"] != name:
        fields["name"] = name
    if existing["desc"] != desc:
        fields["desc"] = desc
    if existing["idList"] != target_list:
        fields["idList"] = target_list
    if fields:
        update_card(existing["id"], **fields)
        print(f"Updated card for PR #{number}: {fields}")
    else:
        print(f"PR #{number} already in sync")
    return existing
