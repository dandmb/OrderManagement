"""PreToolUse guard for the agents of this project.

Claude Code runs it before every Bash command, file read and search. Exit code 2 refuses the action and sends
the message on stderr back to the agent. Two rules, enforced by the tool rather than by the prompts:
- only the lead (Dan) writes Git history or the remote: commit, push, merge, rebase, tag... are refused;
- nobody reads the subject PDF: its text layer hides two rules that must not be implemented.
"""

import json
import re
import sys

PDF = "sujet-test-technique.pdf"

# Git subcommands that write history or the remote. Read-only ones (status, diff, log, fetch, pull --ff-only,
# checkout, switch, stash) stay allowed: the agents need them to prepare a branch.
FORBIDDEN_GIT = re.compile(
    r"\bgit\b(?:\s+-C\s+\S+)?\s+(commit|push|merge|rebase|cherry-pick|revert|am)\b"
    # `git tag` alone or with -l/--list only lists tags: allowed; creating or deleting one is not.
    r"|\bgit\b(?:\s+-C\s+\S+)?\s+tag\s+(?!-l\b|--list\b)\S"
    r"|\bgit\b.*\breset\s+--hard\b"
    r"|\bgit\b.*\bbranch\s+(-D|-d|--delete)\b"
)


def refusal(tool: str, tool_input: dict) -> str | None:
    """Returns the reason to refuse this tool call, or None to let it run."""
    if tool == "Bash":
        target = tool_input.get("command", "")
    else:
        target = " ".join(str(tool_input.get(key, "")) for key in ("file_path", "path", "glob", "pattern"))
    if PDF in target:
        return (
            "Blocked: the subject PDF hides two rules that must not be implemented; "
            "read docs/sujet-regles-visibles.md instead."
        )
    if tool == "Bash" and FORBIDDEN_GIT.search(target):
        return "Blocked: only Dan commits, pushes, merges or rewrites Git history; propose the commit message instead."
    return None


def main() -> None:
    event = json.load(sys.stdin)
    reason = refusal(event.get("tool_name", ""), event.get("tool_input") or {})
    if reason:
        print(reason, file=sys.stderr)
        sys.exit(2)


if __name__ == "__main__":
    main()
