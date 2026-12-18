"""Exports the agent transcripts of this project to readable Markdown, with personal data masked.

Usage: python3 docs/conversation/export_transcripts.py <transcripts folder> <output folder>
Kept: the lead's messages, the assistants' text answers, and one line per tool call (what was run or written).
Left out: tool outputs, internal reasoning, automatic context summaries and system reminders.
Masked: e-mail address, local user name and paths, temporary folders, name of the AI tool and of its vendor.
"""

import glob
import json
import os
import re
import sys

SOURCE, TARGET = sys.argv[1], sys.argv[2]

MASKS = [
    (re.compile(r"[\w.+-]+@gmail\.com"), "[e-mail masqué]"),
    (re.compile(r"/Users/[^/\s]+/Documents/carbookr-test-technique"), "<projet>"),
    (re.compile(r"/Users/[^/\s]+/\.claude/projects/[^\s\"')]+"), "<transcripts>"),
    (re.compile(r"/Users/[^/\s]+"), "<home>"),
    (re.compile(r"/private/tmp/[^\s\"')`]+"), "<dossier temporaire>"),
    (re.compile(r"/tmp/claude[^\s\"')`]*"), "<dossier temporaire>"),
    (re.compile(r"bizwa[_\w]*", re.IGNORECASE), "[utilisateur]"),
    (re.compile(r"Claude Code"), "l'outil IA"),
    (re.compile(r"claude\.(ai|com)[^\s\"')]*"), "[lien masqué]"),
    (re.compile(r"\bClaude\b"), "l'assistant IA"),
    (re.compile(r"\bAnthropic\b"), "[fournisseur]"),
    (re.compile(r"claude-(opus|sonnet|haiku|fable)[\w.-]*"), "[modèle]"),
    (re.compile(r"\b(Opus|Sonnet|Haiku|Fable)( \d[\d.]*)?\b"), "[modèle]"),
    (re.compile(r"Co-Authored-By:[^\n]*"), ""),
]
NOISE = re.compile(
    r"<(system-reminder|task-notification|command-name|command-message|command-args|local-command-stdout)>.*?</\1>",
    re.DOTALL,
)
PASTE = re.compile(r"<pasted_content[^>]*>|</pasted_content[^>]*>")


def mask(text: str) -> str:
    for pattern, replacement in MASKS:
        text = pattern.sub(replacement, text)
    return text


def tool_line(block: dict) -> str:
    name, args = block.get("name", ""), block.get("input") or {}
    if name.startswith("mcp__"):
        name = "MCP " + name.split("__")[-1]
    detail = (
        args.get("description")
        or args.get("file_path")
        or args.get("summary")
        or args.get("title")
        or args.get("skill")
        or args.get("query")
        or ""
    )
    if name == "Agent":
        detail = f"{args.get('subagent_type', 'agent')} : {args.get('description', '')}"
    return f"> *Outil `{name}`* : {str(detail)[:200]}".rstrip(" :")


def first_timestamp(path: str) -> str:
    for line in open(path, encoding="utf-8"):
        stamp = json.loads(line).get("timestamp")
        if isinstance(stamp, str) and len(stamp) >= 16:
            return stamp
    return "0000-00-00T00:00"


def text_of(content) -> str:
    if isinstance(content, str):
        return content
    return "\n\n".join(b.get("text", "") for b in content if isinstance(b, dict) and b.get("type") == "text")


SEEN = set()  # a resumed session copies the previous history: each message is exported once, where it was written


def convert(path: str, title: str, lead: str = "Dan (lead)") -> str:
    out = [f"# {title}\n"]
    for line in open(path, encoding="utf-8"):
        record = json.loads(line)
        kind = record.get("type")
        if kind not in ("user", "assistant") or record.get("isCompactSummary") or record.get("isMeta"):
            continue
        content = record["message"].get("content")
        key = (record.get("timestamp"), json.dumps(content, sort_keys=True)[:2000])
        if key in SEEN:
            continue
        SEEN.add(key)
        when = record.get("timestamp", "")[:16].replace("T", " ")
        if kind == "user":
            if isinstance(content, list) and all(b.get("type") == "tool_result" for b in content if isinstance(b, dict)):
                continue
            text = PASTE.sub("", NOISE.sub("", text_of(content))).strip()
            if text:
                out.append(f"\n---\n\n**{lead}** · {when} UTC\n\n{text}\n")
        else:
            parts = []
            for block in content if isinstance(content, list) else []:
                if block.get("type") == "text" and block["text"].strip():
                    parts.append(block["text"].strip())
                elif block.get("type") == "tool_use":
                    parts.append(tool_line(block))
            if parts:
                out.append(f"\n**Agent** · {when} UTC\n\n" + "\n\n".join(parts) + "\n")
    return mask("\n".join(out))


os.makedirs(os.path.join(TARGET, "agents"), exist_ok=True)
sessions = sorted(glob.glob(os.path.join(SOURCE, "*.jsonl")), key=first_timestamp)
index = []
for number, session in enumerate(sessions, start=1):
    day = first_timestamp(session)[:10]
    name = f"{number:02d}-session-{day}.md"
    open(os.path.join(TARGET, name), "w").write(convert(session, f"Session {number} ({day}) : agent principal"))
    index.append((name, f"Session {number}, agent principal", day))
    folder = os.path.join(session[:-6], "subagents")
    for transcript in sorted(glob.glob(os.path.join(folder, "*.jsonl")), key=os.path.getmtime):
        meta_path = transcript[:-6] + ".meta.json"
        meta = json.load(open(meta_path)) if os.path.exists(meta_path) else {}
        kind = meta.get("agentType", "agent")
        description = meta.get("description", "")
        started = first_timestamp(transcript)
        stamp = started[:16].replace(":", "h").replace("T", "_")
        slug = re.sub(r"[^a-z0-9]+", "-", description.lower()).strip("-")[:50]
        agent_name = f"{stamp}_{kind}_{slug}.md"
        open(os.path.join(TARGET, "agents", agent_name), "w").write(
            convert(transcript, f"{kind} : {description} ({started[:10]})", lead="Agent principal")
        )
        index.append((f"agents/{agent_name}", f"{kind} : {mask(description)}", started[:10]))

lines = ["| Fichier | Contenu | Date |", "|---|---|---|"]
lines += [f"| [`{f}`]({f}) | {c} | {d} |" for f, c, d in index]
open(os.path.join(TARGET, "index.md"), "w").write("\n".join(lines) + "\n")  # pasted into README.md
print(f"{len(sessions)} sessions, {len(index) - len(sessions)} agents")
