#!/usr/bin/env python3
"""Analyze [CloneTrace] lines from the Naruto addon clone log.

The mod writes every clone state change, used technique/action and failure to
``run/logs/latest.log`` as:

    [CloneTrace Combat/DUELIST#124 trace=A1F3C9 owner=Steve] CHAKRA_DASH technique=chakra_dash ... | t=12345 pos=(...) hp=... chakra=...

Each clone gets a stable random 6-hex ``trace`` id saved in its NBT, so one copy can be followed
across reloads even when its entity id changes.

Examples (run with the project venv):

    .\\.venv\\Scripts\\python.exe tools\\clone_log_analyzer.py
    .\\.venv\\Scripts\\python.exe tools\\clone_log_analyzer.py --trace A1F3C9
    .\\.venv\\Scripts\\python.exe tools\\clone_log_analyzer.py run\\logs\\latest.log --owner Steve --since 12000 --until 13000
    .\\.venv\\Scripts\\python.exe tools\\clone_log_analyzer.py --trace A1F3C9 --json
"""

from __future__ import annotations

import argparse
import gzip
import json
import re
import sys
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_LOG = ROOT / "run" / "logs" / "latest.log"

HEADER_RE = re.compile(
    r"^\[CloneTrace\s+(?P<kindjob>[^\s#]+)#(?P<eid>\d+)\s+"
    r"trace=(?P<trace>[0-9A-Fa-f]+)\s+owner=(?P<owner>[^\]]+)\]\s*(?P<body>.*)$"
)
POS_RE = re.compile(r"pos=\((-?\d+),\s*(-?\d+),\s*(-?\d+)\)")
KV_RE = re.compile(r"(\w+)=([^\s]+)")


@dataclass
class Entry:
    order: int
    log_time: str
    level: str
    kind: str
    role: str
    entity_id: int
    trace: str
    owner: str
    state: str
    detail: str
    game_time: int
    pos: tuple[int, int, int] | None
    hp: float | None
    chakra: tuple[float, float] | None
    life_s: int | None
    raw_suffix: str
    heartbeat: bool = False

    @property
    def kindjob(self) -> str:
        return f"{self.kind}/{self.role}" if self.role else self.kind


@dataclass
class TraceInfo:
    trace: str
    kindjob: str
    owner: str
    entity_ids: set[int] = field(default_factory=set)
    entries: list[Entry] = field(default_factory=list)


def parse_line(line: str, order: int) -> Entry | None:
    idx = line.find("[CloneTrace ")
    if idx < 0:
        return None
    prefix = line[:idx]
    header = line[idx:].rstrip("\r\n")
    match = HEADER_RE.match(header)
    if match is None:
        return None

    kindjob = match.group("kindjob")
    if "/" in kindjob:
        kind, role = kindjob.split("/", 1)
    else:
        kind, role = kindjob, ""

    body = match.group("body")
    left, sep, right = body.partition(" | t=")
    if sep:
        t_text, _, suffix = right.partition(" ")
        try:
            game_time = int(t_text)
        except ValueError:
            game_time = -1
    else:
        left = body
        game_time = -1
        suffix = ""

    state, _, detail = left.strip().partition(" ")
    detail = detail.strip()

    log_time = ""
    time_match = re.search(r"\[([^\]]+)\]", prefix)
    if time_match:
        log_time = time_match.group(1)
    level = "WARN" if re.search(r"/WARN\]|\bWARN\b", prefix) else "INFO"

    pos_match = POS_RE.search(suffix)
    pos = tuple(int(g) for g in pos_match.groups()) if pos_match else None
    fields = dict(KV_RE.findall(suffix))
    hp = None
    if "hp" in fields:
        try:
            hp = float(fields["hp"])
        except ValueError:
            pass
    chakra = None
    if "chakra" in fields and "/" in fields["chakra"]:
        a, _, b = fields["chakra"].partition("/")
        try:
            chakra = (float(a), float(b))
        except ValueError:
            pass
    life_s = None
    if "life" in fields and fields["life"].endswith("s"):
        try:
            life_s = int(fields["life"][:-1])
        except ValueError:
            pass

    return Entry(
        order=order,
        log_time=log_time,
        level=level,
        kind=kind,
        role=role,
        entity_id=int(match.group("eid")),
        trace=match.group("trace").upper(),
        owner=match.group("owner"),
        state=state,
        detail=detail,
        game_time=game_time,
        pos=pos,  # type: ignore[arg-type]
        hp=hp,
        chakra=chakra,
        life_s=life_s,
        raw_suffix=suffix,
    )


def read_lines(path: Path):
    if path.suffix.lower() == ".gz":
        with gzip.open(path, "rt", encoding="utf-8", errors="replace") as fh:
            yield from fh
    else:
        with path.open("r", encoding="utf-8", errors="replace") as fh:
            yield from fh


def load_entries(path: Path) -> list[Entry]:
    entries: list[Entry] = []
    last_key: dict[str, tuple[str, str]] = {}
    for order, line in enumerate(read_lines(path), start=1):
        entry = parse_line(line, order)
        if entry is None:
            continue
        key = (entry.state, entry.detail)
        if last_key.get(entry.trace) == key:
            entry.heartbeat = True
        last_key[entry.trace] = key
        entries.append(entry)
    return entries


def resolve_trace(entries: list[Entry], wanted: str) -> str | None:
    wanted = wanted.upper()
    traces = {e.trace for e in entries}
    if wanted in traces:
        return wanted
    matches = sorted(t for t in traces if t.startswith(wanted))
    if len(matches) == 1:
        return matches[0]
    if len(matches) > 1:
        print(
            f"Ambiguous trace prefix '{wanted}': {', '.join(matches)}", file=sys.stderr
        )
    else:
        print(f"No clone trace matching '{wanted}'.", file=sys.stderr)
    return None


def filter_entries(entries: list[Entry], args, trace: str | None) -> list[Entry]:
    result = []
    for e in entries:
        if trace is not None and e.trace != trace:
            continue
        if args.owner and e.owner.lower() != args.owner.lower():
            continue
        if args.kind and not e.kindjob.lower().startswith(args.kind.lower()):
            continue
        if args.state and e.state.upper() != args.state.upper():
            continue
        if (
            args.contains
            and args.contains.lower() not in (e.state + " " + e.detail).lower()
        ):
            continue
        if args.since is not None and e.game_time < args.since:
            continue
        if args.until is not None and e.game_time > args.until:
            continue
        if args.no_heartbeat and e.heartbeat:
            continue
        result.append(e)
    if args.last is not None and args.last > 0:
        result = result[-args.last :]
    return result


def trace_infos(entries: list[Entry]) -> dict[str, TraceInfo]:
    infos: dict[str, TraceInfo] = {}
    for e in entries:
        info = infos.get(e.trace)
        if info is None:
            info = TraceInfo(e.trace, e.kindjob, e.owner)
            infos[e.trace] = info
        info.entity_ids.add(e.entity_id)
        info.entries.append(e)
    return infos


def format_entry(e: Entry, compact: bool = False) -> str:
    stamp = e.log_time or "?"
    level = " WARN" if e.level == "WARN" else ""
    detail = f" {e.detail}" if e.detail else ""
    body = f"{e.state}{detail}"
    if compact:
        return f"[{stamp}]{level} {body} | t={e.game_time}"
    return f"[{stamp}]{level} {body} | t={e.game_time} {e.raw_suffix}"


def print_summary(entries: list[Entry], log_path: Path, as_json: bool) -> None:
    infos = trace_infos(entries)
    if as_json:
        payload = []
        for trace in sorted(infos):
            info = infos[trace]
            items = info.entries
            payload.append(
                {
                    "trace": trace,
                    "kind": info.kindjob,
                    "owner": info.owner,
                    "entity_ids": sorted(info.entity_ids),
                    "lines": len(items),
                    "heartbeats": sum(1 for e in items if e.heartbeat),
                    "fails": sum(1 for e in items if e.level == "WARN"),
                    "game_time_first": min(e.game_time for e in items),
                    "game_time_last": max(e.game_time for e in items),
                    "states": dict(Counter(e.state for e in items)),
                    "last_state": items[-1].state,
                    "last_detail": items[-1].detail,
                }
            )
        print(
            json.dumps(
                {"log": str(log_path), "traces": payload}, ensure_ascii=False, indent=2
            )
        )
        return

    print(f"Log: {log_path}")
    print(f"CloneTrace lines: {len(entries)}; traces: {len(infos)}")
    if not infos:
        print(
            "No [CloneTrace] lines found (enable with '/naruto debug clonelog on'; log is on by default)."
        )
        return
    print()
    header = (
        f"{'TRACE':8} {'KIND':18} {'OWNER':14} {'LINES':>5} {'HB':>4} {'WARN':>4} "
        f"{'T_FIRST':>9} {'T_LAST':>9}  LAST"
    )
    print(header)
    print("-" * len(header))
    for trace in sorted(infos):
        info = infos[trace]
        items = info.entries
        fails = sum(1 for e in items if e.level == "WARN")
        hb = sum(1 for e in items if e.heartbeat)
        last = items[-1]
        last_text = last.state + (f" {last.detail}" if last.detail else "")
        if len(last_text) > 42:
            last_text = last_text[:39] + "..."
        print(
            f"{trace:8} {info.kindjob:18} {info.owner[:14]:14} {len(items):5d} {hb:4d} "
            f"{fails:4d} {min(e.game_time for e in items):9d} "
            f"{max(e.game_time for e in items):9d}  {last_text}"
        )
    print()
    print("Use --trace <ID> for one clone's states, techniques and timeline.")


def print_trace(
    info: TraceInfo, entries: list[Entry], as_json: bool, include_heartbeats: bool
) -> None:
    if as_json:
        payload = {
            "trace": info.trace,
            "kind": info.kindjob,
            "owner": info.owner,
            "entity_ids": sorted(info.entity_ids),
            "lines": len(entries),
            "game_time_first": min(e.game_time for e in entries),
            "game_time_last": max(e.game_time for e in entries),
            "states": dict(Counter(e.state for e in entries)),
            "warnings": [
                {"t": e.game_time, "state": e.state, "detail": e.detail}
                for e in entries
                if e.level == "WARN"
            ],
            "timeline": [
                {
                    "log_time": e.log_time,
                    "t": e.game_time,
                    "level": e.level,
                    "state": e.state,
                    "detail": e.detail,
                    "entity_id": e.entity_id,
                    "pos": e.pos,
                    "hp": e.hp,
                    "chakra": e.chakra,
                    "life_s": e.life_s,
                    "heartbeat": e.heartbeat,
                }
                for e in entries
                if include_heartbeats or not e.heartbeat
            ],
        }
        print(json.dumps(payload, ensure_ascii=False, indent=2))
        return

    t_first = min(e.game_time for e in entries)
    t_last = max(e.game_time for e in entries)
    eids = ", ".join(f"#{i}" for i in sorted(info.entity_ids))
    print(f"Trace {info.trace} — {info.kindjob} owner={info.owner} entity={eids}")
    print(
        f"Lines: {len(entries)} (skipped heartbeats: "
        f"{0 if include_heartbeats else sum(1 for e in entries if e.heartbeat)})"
    )
    print(
        f"Game time: {t_first}..{t_last} (span {t_last - t_first}t = {(t_last - t_first) / 20.0:.1f}s)"
    )
    print()

    states = Counter(e.state for e in entries)
    print("States / actions:")
    for state, count in states.most_common():
        print(f"  {state:24} {count}")
    warns = [e for e in entries if e.level == "WARN"]
    if warns:
        print()
        print(f"Failures/warnings ({len(warns)}):")
        for e in warns:
            detail = f" {e.detail}" if e.detail else ""
            print(f"  t={e.game_time:<10} {e.state}{detail}")
    print()
    print("Timeline:")
    for e in entries:
        if e.heartbeat and not include_heartbeats:
            continue
        print("  " + format_entry(e))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter
    )
    parser.add_argument(
        "log",
        nargs="?",
        default=str(DEFAULT_LOG),
        help=f"Path to latest.log or .log.gz (default: {DEFAULT_LOG})",
    )
    parser.add_argument("--trace", help="Trace ID (or unique prefix), e.g. A1F3C9")
    parser.add_argument("--owner", help="Filter by owner name")
    parser.add_argument(
        "--kind", help="Filter by kind, e.g. Worker, Combat, Worker/FARM"
    )
    parser.add_argument(
        "--state", help="Filter by state/technique name, e.g. CHAKRA_DASH"
    )
    parser.add_argument("--contains", help="Filter by substring in state or detail")
    parser.add_argument("--since", type=int, help="Minimum game time t (inclusive)")
    parser.add_argument("--until", type=int, help="Maximum game time t (inclusive)")
    parser.add_argument("--last", type=int, help="Only the last N matching lines")
    parser.add_argument(
        "--no-heartbeat", action="store_true", help="Hide repeated state heartbeats"
    )
    parser.add_argument(
        "--heartbeats",
        action="store_true",
        help="Show heartbeat lines in the timeline too (with --trace)",
    )
    parser.add_argument(
        "--json", action="store_true", help="Machine-readable JSON output"
    )
    args = parser.parse_args(argv)

    log_path = Path(args.log)
    if not log_path.is_absolute():
        log_path = (Path.cwd() / log_path).resolve()
    if not log_path.exists():
        print(f"Log not found: {log_path}", file=sys.stderr)
        return 1

    all_entries = load_entries(log_path)
    trace = None
    if args.trace:
        trace = resolve_trace(all_entries, args.trace)
        if trace is None:
            return 2

    filtered = filter_entries(all_entries, args, trace)

    if trace:
        info = trace_infos(all_entries)[trace]
        selected = filtered
        if not selected:
            print(
                f"No matching lines for trace {trace} with current filters.",
                file=sys.stderr,
            )
            return 3
        print_trace(info, selected, args.json, args.heartbeats)
    else:
        print_summary(filtered, log_path, args.json)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
