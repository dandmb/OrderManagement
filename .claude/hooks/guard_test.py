"""Tests of the PreToolUse guard: python3 .claude/hooks/guard_test.py (also run by the CI)."""

import json
import pathlib
import subprocess
import sys
import unittest

GUARD = pathlib.Path(__file__).with_name("guard.py")


def run(tool: str, tool_input: dict) -> subprocess.CompletedProcess:
    event = json.dumps({"tool_name": tool, "tool_input": tool_input})
    return subprocess.run([sys.executable, str(GUARD)], input=event, capture_output=True, text=True)


class GuardTest(unittest.TestCase):
    def assert_blocked(self, tool: str, tool_input: dict, reason: str) -> None:
        result = run(tool, tool_input)
        self.assertEqual(2, result.returncode, tool_input)
        self.assertIn(reason, result.stderr)

    def assert_allowed(self, tool: str, tool_input: dict) -> None:
        result = run(tool, tool_input)
        self.assertEqual(0, result.returncode, f"{tool_input}: {result.stderr}")

    def test_git_commands_that_write_history_or_the_remote_are_blocked(self) -> None:
        for command in [
            'git commit -m "test"',
            "git commit --amend",
            "git push -u origin develop",
            "git -C . push",
            "git merge develop",
            "git rebase develop",
            "git tag v1.0.0",
            "git tag -d v1.0.0",
            "git cherry-pick abc123",
            "git revert HEAD",
            "git reset --hard HEAD~1",
            "git branch -D feature/x",
            "git add -A && git commit -m x",
        ]:
            with self.subTest(command=command):
                self.assert_blocked("Bash", {"command": command}, "only Dan commits")

    def test_read_only_git_commands_used_to_prepare_a_branch_are_allowed(self) -> None:
        for command in [
            "git status --short",
            "git diff develop",
            "git log --oneline -3",
            "git fetch origin",
            "git pull --ff-only origin develop",
            "git checkout -b feature/CTT-99-x",
            "git switch develop",
            "git stash",
            "git tag",
            'git tag -l "v*"',
            "git log --oneline -1 && git tag --list",
            "./gradlew build",
        ]:
            with self.subTest(command=command):
                self.assert_allowed("Bash", {"command": command})

    def test_the_subject_pdf_cannot_be_read_by_any_tool(self) -> None:
        self.assert_blocked("Read", {"file_path": "/repo/sujet-test-technique.pdf"}, "subject PDF")
        self.assert_blocked("Grep", {"pattern": "VIP", "path": "sujet-test-technique.pdf"}, "subject PDF")
        self.assert_blocked("Bash", {"command": "pdftotext sujet-test-technique.pdf -"}, "subject PDF")
        self.assert_blocked("Bash", {"command": "cat ./sujet-test-technique.pdf"}, "subject PDF")

    def test_other_files_can_be_read(self) -> None:
        self.assert_allowed("Read", {"file_path": "/repo/docs/sujet-regles-visibles.md"})
        self.assert_allowed("Grep", {"pattern": "VIP", "path": "src"})


if __name__ == "__main__":
    unittest.main()
