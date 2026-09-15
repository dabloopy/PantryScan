"""
Runs on every `issues` / `pull_request` webhook event (see
.github/workflows/trello-sync.yml) and reconciles the matching Trello
card: creates it if it doesn't exist yet, otherwise moves/updates it.

Reconciling from the *current* state of the issue/PR (rather than reacting
to the specific action string) means we don't need a special case for
every possible action - "edited", "labeled", "unlabeled", "reopened", etc.
all just resolve to "make the card match reality."
"""

import json
import os
import sys

from trello_common import env, get_lists, sync_issue, sync_pr


def main():
    event_name = os.environ.get("GITHUB_EVENT_NAME")
    event_path = os.environ.get("GITHUB_EVENT_PATH")
    if not event_name or not event_path:
        print("GITHUB_EVENT_NAME / GITHUB_EVENT_PATH not set - is this running in GitHub Actions?", file=sys.stderr)
        sys.exit(1)

    with open(event_path) as f:
        payload = json.load(f)

    repo_full_name = payload["repository"]["full_name"]
    board_id = env("TRELLO_BOARD_ID")
    lists = get_lists()

    if event_name == "issues":
        sync_issue(repo_full_name, payload["issue"], lists, board_id)
    elif event_name == "pull_request":
        sync_pr(repo_full_name, payload["pull_request"], lists, board_id)
    else:
        print(f"Ignoring unhandled event type: {event_name}")


if __name__ == "__main__":
    main()
