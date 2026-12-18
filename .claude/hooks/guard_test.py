"""Tests of the PreToolUse guard: python3 .claude/hooks/guard_test.py (also run by the CI).

Must pass with any python3 from 3.9 (the macOS system interpreter, /usr/bin/python3) onwards.
"""

import json
import os
import pathlib
import subprocess
import sys
import unittest

GUARD = pathlib.Path(__file__).with_name("guard.py")
SYSTEM_PYTHON = "/usr/bin/python3"
HISTORY = "only Dan commits"


def run_raw(stdin: str, python: str = sys.executable) -> subprocess.CompletedProcess:
    return subprocess.run([python, str(GUARD)], input=stdin, capture_output=True, text=True)


def run(tool: str, tool_input: dict, python: str = sys.executable) -> subprocess.CompletedProcess:
    return run_raw(json.dumps({"tool_name": tool, "tool_input": tool_input}), python)


class GuardTest(unittest.TestCase):
    def assert_blocked(self, tool: str, tool_input: dict, reason: str) -> None:
        result = run(tool, tool_input)
        self.assertEqual(2, result.returncode, tool_input)
        self.assertIn(reason, result.stderr)

    def assert_allowed(self, tool: str, tool_input: dict) -> None:
        result = run(tool, tool_input)
        self.assertEqual(0, result.returncode, f"{tool_input}: {result.stderr}")

    def assert_all_blocked(self, commands: list) -> None:
        for command in commands:
            with self.subTest(command=command):
                self.assert_blocked("Bash", {"command": command}, HISTORY)

    def assert_all_allowed(self, commands: list) -> None:
        for command in commands:
            with self.subTest(command=command):
                self.assert_allowed("Bash", {"command": command})

    def test_git_commands_that_write_history_or_the_remote_are_blocked(self) -> None:
        self.assert_all_blocked(
            [
                'git commit -m "test"',
                "git commit --amend",
                "git push -u origin develop",
                "git merge develop",
                "git rebase develop",
                "git tag v1.0.0",
                "git tag -d v1.0.0",
                "git cherry-pick abc123",
                "git revert HEAD",
                "git am patch.mbox",
                "git update-ref refs/heads/develop abc123",
                "/usr/bin/git commit -m x",
            ]
        )

    def test_reset_is_blocked_unless_it_only_unstages(self) -> None:
        self.assert_all_blocked(
            [
                "git reset --hard HEAD~1",
                "git reset --soft HEAD~1",
                "git reset --mixed HEAD~1",
                "git reset --merge",
                "git reset --keep HEAD~1",
                "git reset HEAD~1",
                "git reset origin/develop",
            ]
        )
        self.assert_all_allowed(["git reset", "git reset -- src/Main.kt", "git reset -q -- a.txt b.txt"])

    def test_branch_deletion_or_forced_move_and_forced_clean_are_blocked(self) -> None:
        self.assert_all_blocked(
            [
                "git branch -D feature/x",
                "git branch -d feature/x",
                "git branch --delete feature/x",
                "git branch -f develop abc123",
                "git branch --force develop abc123",
                "git clean -f",
                "git clean -fd",
                "git clean -xdf",
                "git clean --force",
            ]
        )
        self.assert_all_allowed(["git branch", "git branch -a", "git branch -vv", "git clean -n", "git clean --dry-run"])

    def test_global_git_options_before_the_subcommand_do_not_bypass_the_guard(self) -> None:
        self.assert_all_blocked(
            [
                "git -C . push",
                "git -c user.name=x commit -m x",
                "git -c core.editor=true -C /repo commit",
                "git --no-pager commit -m x",
                "git --git-dir=.git --work-tree=. commit -m x",
                "git --git-dir .git push",
                "git -C /repo reset --soft HEAD~1",
            ]
        )

    def test_merging_or_opening_a_pull_request_with_gh_is_blocked(self) -> None:
        self.assert_all_blocked(["gh pr merge 3", "gh pr merge --squash 3", "gh pr create --base develop --fill"])
        self.assert_all_allowed(["gh pr view 3", "gh pr list", "gh pr checks 3", "gh run list"])

    def test_a_forbidden_command_is_found_after_any_separator_or_wrapper(self) -> None:
        self.assert_all_blocked(
            [
                "git add -A && git commit -m x",
                "./gradlew build || git push",
                "true; git push",
                "echo x | git commit -F -",
                "git status\ngit push",
                "echo $(git commit -m x)",
                'echo "$(git push)"',
                "echo `git push`",
                "(cd /repo && git push)",
                "GIT_AUTHOR_NAME=x git commit -m x",
                "env GIT_EDITOR=true git commit",
                "bash -c 'git push origin develop'",
                'sh -c "git add . && git commit -m x"',
                "eval 'git push'",
                "cd /repo && gh pr merge 3",
            ]
        )

    def test_git_words_that_are_only_arguments_or_text_are_allowed(self) -> None:
        self.assert_all_allowed(
            [
                'grep "git commit" CLAUDE.md',
                "echo 'git push'",
                'grep -rn "git reset --hard" docs',
                "rg 'gh pr merge' .github",
                "cat docs/git-push-notes.md",
                "echo \"l'API n'a pas de git push\"",
            ]
        )

    def test_read_only_git_commands_used_to_prepare_a_branch_are_allowed(self) -> None:
        self.assert_all_allowed(
            [
                "git status --short",
                "git diff develop",
                "git log --oneline -3",
                "git -C /repo log --oneline -3",
                "git --no-pager diff",
                "git fetch origin",
                "git pull --ff-only origin develop",
                "git checkout -b feature/CTT-99-x",
                "git switch develop",
                "git stash",
                "git tag",
                'git tag -l "v*"',
                "git log --oneline -1 && git tag --list",
                "./gradlew build",
            ]
        )

    def test_the_subject_pdf_cannot_be_read_by_any_tool(self) -> None:
        self.assert_blocked("Read", {"file_path": "/repo/sujet-test-technique.pdf"}, "subject PDF")
        self.assert_blocked("Grep", {"pattern": "VIP", "path": "sujet-test-technique.pdf"}, "subject PDF")
        self.assert_blocked("Bash", {"command": "pdftotext sujet-test-technique.pdf -"}, "subject PDF")
        self.assert_blocked("Bash", {"command": "cat ./sujet-test-technique.pdf"}, "subject PDF")
        self.assert_blocked("Bash", {"command": "echo 'sujet-test-technique.pdf'"}, "subject PDF")

    def test_other_files_can_be_read(self) -> None:
        self.assert_allowed("Read", {"file_path": "/repo/docs/sujet-regles-visibles.md"})
        self.assert_allowed("Grep", {"pattern": "VIP", "path": "src"})

    def test_an_internal_error_fails_closed(self) -> None:
        for stdin in ["not json", "", "[1, 2]", json.dumps({"tool_name": "Bash", "tool_input": ["git", "push"]})]:
            with self.subTest(stdin=stdin):
                result = run_raw(stdin)
                self.assertEqual(2, result.returncode)
                self.assertIn("guard error", result.stderr)

    @unittest.skipUnless(os.path.exists(SYSTEM_PYTHON), "no system python3")
    def test_the_guard_runs_with_the_system_python(self) -> None:
        refused = run("Bash", {"command": 'git commit -m "x"'}, SYSTEM_PYTHON)
        self.assertEqual(2, refused.returncode, refused.stderr)
        self.assertIn(HISTORY, refused.stderr)
        allowed = run("Bash", {"command": "git status"}, SYSTEM_PYTHON)
        self.assertEqual(0, allowed.returncode, allowed.stderr)


if __name__ == "__main__":
    unittest.main()
