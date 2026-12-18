"""PreToolUse guard for the agents of this project.

The AI coding tool runs it before every Bash command, file read and search. Exit code 2 refuses the action and sends
the message on stderr back to the agent. Two rules, enforced by the tool rather than by the prompts:
- only the lead (Dan) writes Git history or the remote: commit, push, merge, rebase, tag, reset... are refused;
- nobody reads the subject PDF: its text layer hides two rules that must not be implemented.

Fails closed: any internal error refuses the action. Compatible with Python 3.9 (macOS system python3).
"""

from __future__ import annotations

import json
import os
import re
import shlex
import sys

PDF = "sujet-test-technique.pdf"

PDF_REASON = "Blocked: the subject PDF hides two rules that must not be implemented; read docs/sujet-regles-visibles.md instead."
HISTORY_REASON = "Blocked: only Dan commits, pushes, merges or rewrites Git history; propose the commit message instead."

# Subcommands that always write history or the remote. Read-only ones (status, diff, log, fetch, pull --ff-only,
# checkout, switch, stash) stay allowed: the agents need them to prepare a branch.
FORBIDDEN_GIT = {"commit", "push", "merge", "rebase", "cherry-pick", "revert", "am", "update-ref", "filter-branch"}
# Git global options that take their value as the next word (`-C path`, `--git-dir path`).
GIT_OPTIONS_WITH_VALUE = {"-c", "-C", "--git-dir", "--work-tree", "--namespace", "--exec-path", "--config-env"}
# Prefixes that run the command that follows them.
WRAPPERS = {"env", "command", "exec", "sudo", "nohup", "time", "nice"}
SHELLS = {"bash", "sh", "zsh"}
ASSIGNMENT = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*=")


def segments(command: str) -> list:
    """Splits a shell command into simple commands: at unquoted `;`, `&`, `|`, newlines, parentheses, and at
    command substitutions (`$(...)`, backticks), including inside double quotes where they still run."""
    parts = []
    current = []
    quote = ""  # "", "'" or '"'
    stack = []  # (closing char, quote state to restore) for each open substitution or subshell
    i = 0
    while i < len(command):
        char = command[i]
        if quote == "'":
            current.append(char)
            if char == "'":
                quote = ""
        elif char == "\\":
            current.append(command[i : i + 2])
            i += 1
        elif quote == '"' and char == '"':
            current.append(char)
            quote = ""
        elif char == "`" and stack and stack[-1][0] == "`":
            parts.append("".join(current))
            current = []
            quote = stack.pop()[1]
        elif char == "`" or (char == "(" and (quote == "" or command[i - 1 : i] == "$")):
            parts.append("".join(current))
            current = []
            stack.append((")" if char == "(" else "`", quote))
            quote = ""
        elif quote == '"':
            current.append(char)
        elif char == ")":
            parts.append("".join(current))
            current = []
            if stack:
                quote = stack.pop()[1]
        elif char in ";&|\n":
            parts.append("".join(current))
            current = []
        else:
            current.append(char)
            if char in "'\"":
                quote = char
        i += 1
    parts.append("".join(current))
    return [part for part in parts if part.strip()]


def words_of(segment: str) -> list:
    try:
        return shlex.split(segment)
    except ValueError:  # a quote opened in another segment: plain split is enough to spot the command name
        return segment.split()


def git_rewrites_history(args: list) -> bool:
    """`args` are the words after `git`."""
    while args and args[0].startswith("-"):
        args = args[2:] if args[0] in GIT_OPTIONS_WITH_VALUE else args[1:]
    if not args:
        return False
    sub, rest = args[0], args[1:]
    short_flags = "".join(arg[1:] for arg in rest if arg.startswith("-") and not arg.startswith("--"))
    if sub in FORBIDDEN_GIT:
        return True
    if sub == "tag":  # `git tag` alone or with -l/--list only lists tags
        return bool(rest) and rest[0] not in ("-l", "--list")
    if sub == "reset":
        # Only unstaging is allowed: `git reset` alone, or `git reset [-q] -- paths`. Any other form may name a
        # commit and move the branch; `git restore --staged` covers the remaining unstaging needs.
        if not rest:
            return False
        if "--" not in rest:
            return True
        return any(arg not in ("-q", "--quiet") for arg in rest[: rest.index("--")])
    if sub == "branch":
        return any(arg in ("--delete", "--force") for arg in rest) or any(flag in short_flags for flag in "dDf")
    if sub == "clean":
        return "--force" in rest or "f" in short_flags
    return False


def rewrites_history(command: str) -> bool:
    for segment in segments(command):
        words = words_of(segment)
        wrapped = False  # options of a wrapper (`env -i`, `nice -n`) are skipped too
        while words and (ASSIGNMENT.match(words[0]) or words[0] in WRAPPERS or (wrapped and words[0].startswith("-"))):
            wrapped = wrapped or words[0] in WRAPPERS
            words = words[1:]
        if not words:
            continue
        name = os.path.basename(words[0])
        if name in SHELLS and "-c" in words[:-1]:
            if rewrites_history(words[words.index("-c") + 1]):
                return True
        elif name == "eval":
            if rewrites_history(" ".join(words[1:])):
                return True
        elif name == "git":
            if git_rewrites_history(words[1:]):
                return True
        elif name == "gh":
            if words[1:2] == ["pr"] and words[2:3] in (["merge"], ["create"]):
                return True
    return False


def refusal(tool: str, tool_input: dict) -> str | None:
    """Returns the reason to refuse this tool call, or None to let it run."""
    if tool == "Bash":
        target = str(tool_input.get("command", ""))
    else:
        target = " ".join(str(tool_input.get(key, "")) for key in ("file_path", "path", "glob", "pattern"))
    # Reading the PDF is possible with any command: its name is searched in the whole text.
    if PDF in target:
        return PDF_REASON
    if tool == "Bash" and rewrites_history(target):
        return HISTORY_REASON
    return None


def main() -> None:
    try:
        event = json.load(sys.stdin)
        tool_input = event.get("tool_input") or {}
        if not isinstance(tool_input, dict):
            raise TypeError("tool_input is not an object")
        reason = refusal(str(event.get("tool_name", "")), tool_input)
    except Exception as error:  # fail closed: a guard that crashes must not let the action through
        print(f"Blocked: guard error ({type(error).__name__}: {error}); action refused by .claude/hooks/guard.py.", file=sys.stderr)
        sys.exit(2)
    if reason:
        print(reason, file=sys.stderr)
        sys.exit(2)


if __name__ == "__main__":
    main()
