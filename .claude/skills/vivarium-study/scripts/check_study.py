#!/usr/bin/env python3
"""Checks a Vivarium study directory written by hand or by a tool, before the user opens it.

    python3 check_study.py ~/.vivarium/studies/my-study.study [--vivarium http://127.0.0.1:8090]

Errors make Vivarium refuse the study or a block fail; warnings are likely mistakes. With --vivarium, the
databases and buckets the queries name are checked against the running Vivarium's configuration, and the
services (`{{service.<source>}}`, `{{global.…}}`) against what it reports (`/api/global`).
Exit status: 1 if there are errors. Standard library only.
"""

import argparse
import json
import re
import sys
import urllib.request
from pathlib import Path

# the same rules as Vivarium's backend (studies/names.py, studies/files.py)
SEGMENT = re.compile(r"[^\W_](?:[\w \-]{0,62}[\w\-])?")
FILE_NAME = re.compile(r'(?![ .])[^/\\:*?"<>|\x00-\x1f\x7f]{1,120}\.(json|md|http|kafka|sql)')
ENVIRONMENTS = "http-client.env.json"
LAYOUT = "layout.json"

FENCE = re.compile(r"^ {0,3}(`{3,}|~{3,})\s*([^\s`]*)\s*(.*)$")
DIRECTIVE = re.compile(r"^\s*--\s*@(\w+)\b(.*)$")
BUCKET = re.compile(r"^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*([^/\s]+)/([^/\s]+)(?:/(\S*))?$")
VARIABLE_USE = re.compile(r"\{\{\s*([A-Za-z_][\w.-]*)")
VARIABLE_DEF = re.compile(r"^\s*@([\w-]+)\s*=", re.M)
STORED_DEF = re.compile(r"^\s*>\s*@([\w-]+)\s*=", re.M)
NAMED = re.compile(r"^\s*(?:#|//)\s*@name\s+([\w-]+)\s*$", re.M)
# a story's query: its result as a named answer (-- @name docs), values of it stored (-- > @file = $[0].key)
SQL_NAMED = re.compile(r"^\s*--\s*@name\s+([\w-]+)\s*$", re.M)
SQL_STORED_DEF = re.compile(r"^\s*--\s*>\s*@([\w-]+)\s*=", re.M)
SQL_ASSIGNMENT_LIKE = re.compile(r"^\s*--\s*>")
SQL_ASSIGNMENT = re.compile(r"^\s*--\s*>\s*@([A-Za-z_][\w.-]*)\s*=\s*(\$.*?)\s*$")
METHOD = re.compile(r"^(GET|POST|PUT|PATCH|DELETE|HEAD|OPTIONS)\s+\S", re.M)
LOWER_METHOD = re.compile(r"^(get|post|put|patch|delete|head|options)\s+\S", re.M)
EVENTS_LINE = re.compile(
    r"^(#\s*)?(show|hide)\s*:\s*\S|^else\s*:\s*(show|hide)\s*$|^view\s*:\s*(first|all|table)\s*$"
    r"|^column\s*:\s*\S.*?\s*=\s*\$"
)
BUILT_INS = {"$uuid", "$timestamp", "$isoTimestamp", "$randomInt"}
FILE_LINE = re.compile(r"^<\s+(\S(?:.*\S)?)\s*$", re.M)
ATTACHMENTS = "files"
ATTACHMENT_PART = re.compile(r'(?![ .])[^/\\:*?"<>|\x00-\x1f\x7f]{1,128}')
KNOWN_BLOCKS = {"http", "kafka", "events", "sql", "context", "mermaid", "timemark"}
# a timemark block: a variable name per line (none: start)
TIMEMARK_NAME = re.compile(r"^[A-Za-z_][\w.-]*$")


class Report:
    def __init__(self) -> None:
        self.errors: list[str] = []
        self.warnings: list[str] = []

    def error(self, where: str, text: str) -> None:
        self.errors.append(f"{where}: {text}")

    def warn(self, where: str, text: str) -> None:
        self.warnings.append(f"{where}: {text}")


def blocks(markdown: str) -> list[tuple[str, int, str]]:
    """The fenced code blocks: (language, line of the opening fence, code)."""
    found = []
    lines = markdown.split("\n")
    i = 0
    while i < len(lines):
        opening = FENCE.match(lines[i])
        if not opening:
            i += 1
            continue
        fence = opening.group(1)
        closing = re.compile(rf"^ {{0,3}}{re.escape(fence[0])}{{{len(fence)},}}\s*$")
        end = i + 1
        while end < len(lines) and not closing.match(lines[end]):
            end += 1
        found.append((opening.group(2), i + 1, "\n".join(lines[i + 1 : end])))
        i = end + 1
    return found


def check_heights(text: str, name: str, report: Report) -> None:
    """`height=<pixels>` on a block's opening fence: a whole number, at least 100, on a block that has a height."""
    for number, raw in enumerate(text.split("\n"), start=1):
        opening = FENCE.match(raw)
        if not opening or "height" not in opening.group(3):
            continue
        where = f"{name}, line {number}"
        value = re.search(r"(?:^|\s)height=(\S*)", opening.group(3))
        if not value or not value.group(1).isdigit():
            report.error(where, "write height=<pixels> (a whole number) after the fence's name")
        elif int(value.group(1)) < 100:
            report.warn(where, f"height={value.group(1)} is below the minimum: Vivarium shows 100")
        elif opening.group(2) not in ("events", "sql", "http", "kafka"):
            kind = opening.group(2) or "plain"
            report.warn(where, f"height= has no effect on a {kind} block (only events, sql, http, kafka)")


def check_query(sql: str, where: str, report: Report, targets: dict, in_story: bool = False) -> None:
    databases, imports = [], []
    for number, line in enumerate(sql.split("\n"), start=1):
        if SQL_ASSIGNMENT_LIKE.match(line):
            at = f"{where}, line {number}"
            if not SQL_ASSIGNMENT.match(line):
                report.error(at, "write -- > @name = $[0].column (a JSONPath into the rows)")
            elif not in_story:
                report.warn(at, "-- > @name stores a value only in a story's sql block, not in a .sql file")
            continue
        match = DIRECTIVE.match(line)
        if not match:
            continue
        name, rest = match.group(1), match.group(2).strip()
        at = f"{where}, line {number}"
        if name == "database":
            if not rest or " " in rest:
                report.error(at, "write -- @database <name>")
            else:
                databases.append(rest)
        elif name == "bucket":
            bucket = BUCKET.match(rest)
            if not bucket:
                report.error(at, "write -- @bucket <table> = <store>/<bucket>[/<prefix>] (table: letters, digits, _)")
            else:
                imports.append(bucket.groups())
        elif name == "view":
            if rest not in ("first", "all"):
                report.error(at, "write -- @view first (one row, a column per line) or -- @view all")
        elif name == "name":
            if not re.fullmatch(r"[\w-]+", rest):
                report.error(at, "write -- @name <name> (letters, digits, _ and -)")
            elif not in_story:
                report.warn(at, "-- @name keeps the result only in a story's sql block, not in a .sql file")
        else:
            report.error(at, f"unknown directive @{name}: use @database, @bucket, @view or @name")
    if len(databases) > 1:
        report.error(where, "a query runs on one database: there is more than one -- @database")
    if databases and imports:
        report.error(where, "a query runs on a database (@database) or on buckets (@bucket), not both")
    if not databases and not imports:
        report.error(where, "no target: start with -- @database <name> or -- @bucket <table> = <store>/<bucket>")
    tables = [t[0].lower() for t in imports]
    if len(set(tables)) != len(tables):
        report.error(where, "two @bucket imports have the same table name")
    if re.search(r"^\s*(insert|update|delete|create|drop|alter|truncate)\b", sql, re.I | re.M) and databases:
        report.warn(where, "writes and CREATE fail: queries on a database are read-only")
    for name in databases:
        targets.setdefault("databases", set()).add((name, where))
    for _, store, bucket, _prefix in imports:
        targets.setdefault("buckets", set()).add((store, bucket, where))


def timemark_names(text: str) -> set[str]:
    """The variables the story's timemark blocks set (`start` for a block without names)."""
    names: set[str] = set()
    for language, _, code in blocks(text):
        if language == "timemark":
            lines = [raw.strip() for raw in code.split("\n")]
            found = {current for current in lines if current and not current.startswith("#")}
            names |= {n for n in found if TIMEMARK_NAME.match(n)} if found else {"start"}
    return names


def check_story(name: str, text: str, report: Report, targets: dict) -> None:
    defined = (
        set(VARIABLE_DEF.findall(text))
        | set(STORED_DEF.findall(text))
        | set(NAMED.findall(text))
        | set(SQL_NAMED.findall(text))
        | set(SQL_STORED_DEF.findall(text))
        | timemark_names(text)
    )
    has_steps = False
    check_heights(text, name, report)
    for language, line, code in blocks(text):
        where = f"{name}, block at line {line} ({language or 'no language'})"
        if language == "http":
            has_steps = True
            if not METHOD.search(code):
                report.error(where, "no request line (METHOD URL, the method in upper case)")
            for lower in LOWER_METHOD.findall(code):
                report.warn(where, f"'{lower} …' in lower case is not a request line; write {lower.upper()}")
        elif language == "kafka":
            has_steps = True
            if not re.search(r"^\s*topic\s*:\s*\S", code, re.M):
                report.error(where, "no 'topic:' line")
        elif language == "events":
            for number, raw in enumerate(code.split("\n"), start=line + 1):
                current = raw.strip()
                # a `#` line is a comment, except `# show: …` / `# hide: …`: a rule switched off
                if not current or (current.startswith("#") and not re.match(r"#\s*(show|hide)\s*:", current)):
                    continue
                if not EVENTS_LINE.match(current):
                    report.error(
                        f"{name}, line {number}",
                        f"'{current}': use show: …, hide: …, else: show|hide, view: first|all|table, "
                        "column: <name> = $.path",
                    )
        elif language == "sql":
            check_query(code, where, report, targets, in_story=True)
        elif language == "timemark":
            for number, raw in enumerate(code.split("\n"), start=line + 1):
                current = raw.strip()
                if current and not current.startswith("#") and not TIMEMARK_NAME.match(current):
                    report.error(f"{name}, line {number}", f"'{current}': a variable name per line, e.g. start")
        elif language == "context":
            for number, raw in enumerate(code.split("\n"), start=line + 1):
                current = raw.strip()
                if current and not current.startswith("#") and not current.startswith("$"):
                    report.error(
                        f"{name}, line {number}", f"'{current}': a JSONPath starts with $, e.g. $.stored.claim"
                    )
    if not has_steps:
        report.warn(name, "no http or kafka block: the story only looks, it triggers nothing")
    check_variables(name, text, defined, report)


def check_variables(
    name: str, text: str, defined: set[str], report: Report, environment: set[str] | None = None
) -> None:
    known = defined | (environment or set()) | ENVIRONMENT_NAMES
    for full in sorted({u.rstrip(".") for u in VARIABLE_USE.findall(text)}):
        used = full.split(".")[0]
        if used.startswith("$") or used in BUILT_INS or used in known or full in known:
            continue
        if used == "global" or used in SERVER_KEYS:
            check_server_name(name, full, report)
            continue
        report.warn(
            name,
            f"{{{{{used}}}}} is never defined here "
            "(an @variable, a > @stored value, a # @name request, a -- > @value or -- @name of a query, a timemark, "
            "or the environment)",
        )


ENVIRONMENT_NAMES: set[str] = set()

# The server's context `global` (Vivarium's /api/global) when --vivarium reached it, else None. Its keys reach it
# without `global.` too; `service` (the services Mycelium proxies, by source) is the only one so far.
GLOBAL: dict | None = None
SERVER_KEYS = {"service"}


def check_server_name(where: str, full: str, report: Report) -> None:
    """`{{global.…}}` or `{{service.…}}`: checked against Vivarium's `global` when it was read (keys may contain
    dots: the longest that fits)."""
    if GLOBAL is None:
        return
    value: object = GLOBAL
    reached = "global"
    rest = full.removeprefix("global").removeprefix(".")
    while rest:
        if not isinstance(value, dict):
            report.warn(where, f"{{{{{full}}}}}: {reached} is not an object")
            return
        key = max((k for k in value if rest == k or rest.startswith(k + ".")), key=len, default=None)
        if key is None:
            has = ", ".join(sorted(value)) or "nothing"
            hint = " (does Mycelium proxy it? its http.listeners' source)" if reached == "global.service" else ""
            report.warn(where, f"{{{{{full}}}}}: Vivarium's {reached} has no {rest.split('.')[0]} (it has {has}){hint}")
            return
        value = value[key]
        reached = f"{reached}.{key}"
        rest = rest[len(key) + 1 :]


def check(directory: Path, vivarium: str | None) -> Report:
    report = Report()
    if vivarium:
        read_global(vivarium.rstrip("/"), report)
    if not directory.is_dir():
        report.error(str(directory), "not a directory")
        return report
    if not directory.name.endswith(".study"):
        report.error(directory.name, "a study's directory ends in .study")
    elif not SEGMENT.fullmatch(directory.name.removesuffix(".study")):
        report.error(
            directory.name,
            "the study's name: 1-64 letters, digits, spaces, _ or -, starting with a letter or digit, no dots",
        )
    for parent in directory.parents:
        if parent.name.endswith(".study"):
            report.error(str(directory), f"inside another study ({parent.name}): studies can't be nested")

    layout_path = directory / LAYOUT
    files = {p.name: p for p in directory.iterdir() if p.is_file() and p.name != LAYOUT}
    if not layout_path.is_file():
        report.error(LAYOUT, 'missing: write at least {"version": 1}')
    else:
        try:
            layout = json.loads(layout_path.read_text(encoding="utf-8"))
        except ValueError as e:
            report.error(LAYOUT, f"not JSON: {e}")
            layout = None
        if layout is not None:
            if not isinstance(layout, dict):
                report.error(LAYOUT, "must be a JSON object")
            else:
                if layout.get("version") != 1:
                    report.error(LAYOUT, '"version" must be 1')
                if "files" in layout:
                    report.error(LAYOUT, '"files" doesn\'t belong here: files are next to layout.json')
                # the window on disk (references/assistant.md) is Vivarium's, with its layout: expected there
                if "layout" in layout and directory.name != "current.study":
                    report.warn(
                        LAYOUT, '"layout" is Vivarium\'s own format: leave it out, Vivarium builds the default layout'
                    )
                opened = layout.get("open")
                if opened is not None:
                    if not isinstance(opened, list) or not all(isinstance(n, str) for n in opened):
                        report.error(LAYOUT, '"open" must be a list of file names')
                    else:
                        for name in opened:
                            if name not in files:
                                report.error(LAYOUT, f'"open" names "{name}", which isn\'t a file of the study')

    texts: dict[str, str] = {}
    for name, path in sorted(files.items()):
        if name.startswith("."):
            continue
        if not FILE_NAME.fullmatch(name):
            report.warn(
                name, "not a study file (extensions: .story.md .md .http .kafka .sql .json): Vivarium ignores it"
            )
            continue
        try:
            texts[name] = path.read_text(encoding="utf-8")
        except UnicodeDecodeError:
            report.error(name, "not UTF-8 text")

    environment_names: set[str] = set()
    if ENVIRONMENTS in texts:
        try:
            environments = json.loads(texts[ENVIRONMENTS])
            if not isinstance(environments, dict) or not all(isinstance(v, dict) for v in environments.values()):
                report.error(ENVIRONMENTS, 'must be {"<environment>": {"<name>": "<value>", …}, …}')
            else:
                environment_names = {k for values in environments.values() for k in values}
        except ValueError as e:
            report.error(ENVIRONMENTS, f"not JSON: {e}")
    ENVIRONMENT_NAMES.update(environment_names)

    attachments = check_attachments(directory / ATTACHMENTS, report)
    for name, text in texts.items():
        if name.endswith(".http"):
            check_file_lines(name, text, attachments, report)
        elif name.endswith(".story.md"):
            for language, line, code in blocks(text):
                if language == "http":
                    check_file_lines(f"{name}, block at line {line}", code, attachments, report)

    targets: dict = {}
    for name, text in texts.items():
        if name.endswith(".story.md"):
            check_story(name, text, report, targets)
        elif name.endswith(".sql"):
            check_query(text, name, report, targets)
        elif name.endswith(".http"):
            if not METHOD.search(text):
                report.error(name, "no request line (METHOD URL, the method in upper case)")
            defined = set(VARIABLE_DEF.findall(text)) | set(STORED_DEF.findall(text)) | set(NAMED.findall(text))
            check_variables(name, text, defined, report)
        elif name.endswith(".kafka"):
            if not re.search(r"^\s*topic\s*:\s*\S", text, re.M):
                report.error(name, "no 'topic:' line")
            check_variables(name, text, set(VARIABLE_DEF.findall(text)) | set(STORED_DEF.findall(text)), report)
        elif name.endswith(".json") and name != ENVIRONMENTS:
            try:
                json.loads(text)
            except ValueError as e:
                report.error(name, f"a saved event must be JSON: {e}")
    if not any(n.endswith(".story.md") for n in texts):
        report.warn(str(directory.name), "no story (.story.md): the study opens without a guide")

    if vivarium:
        check_targets(vivarium.rstrip("/"), targets, report)
    return report


def check_attachments(root: Path, report: Report) -> set[str]:
    """The attachments in `files/` by name (their path there); names Vivarium wouldn't accept are errors."""
    found: set[str] = set()
    if not root.is_dir():
        return found
    for path in root.rglob("*"):
        if not path.is_file():
            continue
        name = path.relative_to(root).as_posix()
        parts = name.split("/")
        if len(parts) > 5 or len(name) > 255 or not all(ATTACHMENT_PART.fullmatch(p) for p in parts):
            report.error(
                f"{ATTACHMENTS}/{name}",
                "not a valid attachment name (1-5 parts, each a plain file name, not starting with a dot)",
            )
        elif path.stat().st_size > 20 * 1024 * 1024:
            report.warn(f"{ATTACHMENTS}/{name}", "larger than 20 MiB: Vivarium's default limit for uploads")
        found.add(name)
    return found


def check_file_lines(where: str, text: str, attachments: set[str], report: Report) -> None:
    """`< name` lines in request bodies need an attachment of that name in `files/`."""
    for name in FILE_LINE.findall(text):
        if "{{" in name:
            continue  # filled in when it's sent
        if name.startswith(("/", "./", "~")) or "\\" in name:
            report.error(where, f"< {name}: requests send attachments of the study by name (files/<name>), not paths")
        elif name not in attachments:
            report.warn(where, f"< {name}: no files/{name} in the study; attach it, or the request can't be sent")


def read_global(vivarium: str, report: Report) -> None:
    global GLOBAL
    try:
        with urllib.request.urlopen(f"{vivarium}/api/global", timeout=5) as r:
            value = json.load(r)
    except OSError as e:
        report.warn("--vivarium", f"can't read {vivarium}/api/global ({e}): services not checked")
        return
    if isinstance(value, dict):
        GLOBAL = value
        SERVER_KEYS.update(value)


def check_targets(vivarium: str, targets: dict, report: Report) -> None:
    try:
        with urllib.request.urlopen(f"{vivarium}/api/resources/databases", timeout=5) as r:
            databases = {d["name"] for d in json.load(r)}
        with urllib.request.urlopen(f"{vivarium}/api/resources/buckets", timeout=5) as r:
            buckets = {(b["store"], b["name"]) for b in json.load(r)}
    except OSError as e:
        report.warn("--vivarium", f"can't reach {vivarium} ({e}): database and bucket names not checked")
        return
    for name, where in sorted(targets.get("databases", set())):
        if name not in databases:
            report.error(
                where, f"no database '{name}' in Vivarium (configured: {', '.join(sorted(databases)) or 'none'})"
            )
    for store, bucket, where in sorted(targets.get("buckets", set())):
        if (store, bucket) not in buckets:
            known = ", ".join(f"{s}/{b}" for s, b in sorted(buckets)) or "none"
            report.error(where, f"no bucket '{store}/{bucket}' in Vivarium (configured: {known})")


def main() -> None:
    parser = argparse.ArgumentParser(description="Checks a Vivarium study directory.")
    parser.add_argument("study", type=Path, help="the study's directory (<name>.study)")
    parser.add_argument(
        "--vivarium",
        help="a running Vivarium, e.g. http://127.0.0.1:8090, to check database, bucket and service names",
    )
    args = parser.parse_args()
    report = check(args.study.expanduser().resolve(), args.vivarium)
    for line in report.errors:
        print(f"error: {line}")
    for line in report.warnings:
        print(f"warning: {line}")
    if not report.errors and not report.warnings:
        print("ok")
    sys.exit(1 if report.errors else 0)


if __name__ == "__main__":
    main()
