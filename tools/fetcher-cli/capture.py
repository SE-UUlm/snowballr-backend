"""
Records a whole simulated snowballing run as a "slice": one search per fetcher, the first records
of each search as seeds, and the backward and forward references of every seed from every fetcher.
See the capture subcommand in wiki/Tools.md for the slice format.
"""

import gzip
import json
import os
import random
import shutil
import zlib
from collections.abc import Callable, Mapping
from dataclasses import dataclass
from datetime import UTC, datetime
from pathlib import Path
from typing import Any
from urllib.parse import quote, quote_plus

FORMAT_VERSION = 1
SEEDS_PER_SEARCH = 5
REFERENCE_ACTIONS = ("backwards", "forwards")
MANIFEST_FILE = "manifest.json"
CALLS_DIR = "calls"
MIN_SCRUBBED_LENGTH = 4
"""Option values shorter than this are not scrubbed; they are no secrets but would garble text."""


class CaptureError(Exception):
    """The capture cannot run at all; nothing is written."""


@dataclass(frozen=True)
class SecondLevel:
    """
    The second level asked for on the command line. Both fields may be None on a resume of a
    slice that already has a second level; then the recorded values are used.
    """

    seed_count: int | None
    sample_seed: int | None


def pick_sample_seed() -> int:
    return random.SystemRandom().randrange(2**31)


class _SeedError(Exception):
    """The seed of a reference call cannot be read from its call file."""


@dataclass(frozen=True)
class Fetcher:
    id: str
    name: str
    options: Mapping[str, Any]
    """The configured option values, sent to the plugin and never written."""


@dataclass(frozen=True)
class CallResult:
    """Outcome of one call after all its attempts."""

    records: list[Any] | None
    """The parsed plugin output; None when the last attempt failed."""
    error: str | None
    attempts: int
    started_at: datetime
    """Start of the last attempt."""
    duration_millis: int
    """Duration of the last attempt."""


Runner = Callable[[str, str, str], CallResult]
"""Runs one call: (fetcher id, action, stdin payload) -> result."""


@dataclass(frozen=True)
class CaptureSummary:
    resumed: bool
    calls_run: int
    calls_failed: int
    """Calls of the slice that are failed after this run, including ones not run again."""
    calls_total: int
    records_total: int
    """Records of all succeeded calls of the slice, identical records counted each time."""
    records_run: int
    """Records fetched by the calls that succeeded in this run."""
    second_level: dict[str, int] | None
    """The slice's `secondLevel`; None for a one-level run."""
    second_level_seeds: int
    """Level-2 seeds of the slice."""
    second_level_waiting_for: int
    """Failed first-level calls the second-level draw waits for; 0 once drawn or with no level."""


def capture(
    slice_dir: Path,
    query: str | None,
    fetchers: list[Fetcher],
    settings: Mapping[str, float | int],
    backend_commit: str,
    runner: Runner,
    started_at: datetime,
    second_level: SecondLevel = SecondLevel(None, None),
    pick_seed: Callable[[], int] = pick_sample_seed,
) -> CaptureSummary:
    """
    Captures a new slice into `slice_dir`, or resumes the slice found there: a resume reruns only
    the failed calls and plans the reference calls of any seed a retried search now gives.
    `query` may be None on a resume. `started_at` is the start of this run. `second_level` asks
    for a deeper run; `pick_seed` picks its sample seed when none is given. Raises CaptureError
    before anything is written if the capture cannot run.
    """
    session = _Session(slice_dir, fetchers, runner)
    manifest_file = slice_dir / MANIFEST_FILE
    resumed = manifest_file.exists()
    if resumed:
        session.manifest = _load_manifest(manifest_file, slice_dir.name, query, backend_commit)
        _check_same_fetchers(session.manifest["fetchers"], _describe_fetchers(fetchers))
        session.remove_leftover_files()
    else:
        if slice_dir.exists():
            raise CaptureError(f"{slice_dir} exists but has no {MANIFEST_FILE}.")
        if query is None:
            raise CaptureError("A new slice needs a search query.")
        session.manifest = {
            "formatVersion": FORMAT_VERSION,
            "sliceId": slice_dir.name,
            "backendCommit": backend_commit,
            "capturedAt": _format_time(started_at),
            "query": query,
            "fetchers": _describe_fetchers(fetchers),
            "settings": {},
            "secondLevel": None,
            "seeds": [],
            "calls": [],
        }
        for fetcher in fetchers:
            session.plan(fetcher.id, "query", None)
        session.unwritten = {}
    session.manifest["settings"] = dict(settings)
    session.manifest["secondLevel"] = _resolve_second_level(
        session.manifest["secondLevel"], second_level, pick_seed
    )

    session.run_pending(action="query")
    session.plan_new_seeds()
    if not session.manifest["seeds"]:
        raise CaptureError("No search gave a seed, so no slice is written.")
    session.flush()
    session.run_pending()
    if session.draw_second_level():
        session.write_manifest()
        session.run_pending()

    return CaptureSummary(
        resumed=resumed,
        calls_run=len(session.ran),
        calls_failed=sum(c["status"] == "failed" for c in session.calls),
        calls_total=len(session.calls),
        records_total=sum(c["recordCount"] or 0 for c in session.calls),
        records_run=sum(c["recordCount"] or 0 for c in session.calls if c["number"] in session.ran),
        second_level=session.manifest["secondLevel"],
        second_level_seeds=len(session.seeds_of_level(2)),
        second_level_waiting_for=session.second_level_waiting_for(),
    )


def _resolve_second_level(
    recorded: dict[str, int] | None, asked: SecondLevel, pick_seed: Callable[[], int]
) -> dict[str, int] | None:
    """
    The slice's `secondLevel` for this run. A second level may be added to a slice without one;
    on a slice that has one, the options may be left out or must equal the recorded values.
    """
    if asked.seed_count is None and asked.sample_seed is not None:
        raise CaptureError("A sample seed needs a number of second-level seeds.")
    if recorded is None:
        if asked.seed_count is None:
            return None
        if asked.seed_count < 1:
            raise CaptureError("The number of second-level seeds must be at least 1.")
        sample_seed = asked.sample_seed if asked.sample_seed is not None else pick_seed()
        return {"seedCount": asked.seed_count, "sampleSeed": sample_seed}
    if asked.seed_count not in (None, recorded["seedCount"]) or asked.sample_seed not in (
        None,
        recorded["sampleSeed"],
    ):
        raise CaptureError(
            f"The slice has a second level with {recorded['seedCount']} seed(s) and sample seed "
            f"{recorded['sampleSeed']}. Leave the second-level options out or give these values."
        )
    return recorded


def slice_fetcher_ids(slice_dir: Path) -> list[str] | None:
    """The ids of the fetchers an existing slice was captured with; None if there is no slice."""
    try:
        manifest = json.loads((slice_dir / MANIFEST_FILE).read_text(encoding="utf-8"))
        return [f["id"] for f in manifest["fetchers"]]
    except (OSError, ValueError, KeyError, TypeError):
        return None


def _describe_fetchers(fetchers: list[Fetcher]) -> list[dict[str, Any]]:
    return [
        {"id": f.id, "name": f.name, "options": [k for k, v in f.options.items() if v]}
        for f in sorted(fetchers, key=lambda f: f.id)
    ]


def _check_same_fetchers(captured: list[dict[str, Any]], current: list[dict[str, Any]]) -> None:
    """
    Refuses a resume whose fetchers or set options differ from the slice's, because the calls of
    one slice must all run under the same options, e.g. all with or all without an API key.
    """
    if captured == current:
        return

    def describe(fetchers: list[dict[str, Any]]) -> str:
        return "; ".join(f"{f['id']} ({', '.join(f['options']) or 'no options'})" for f in fetchers)

    raise CaptureError(
        "The slice was captured with other fetchers or options set. Captured with: "
        f"{describe(captured)}. Now: {describe(current)}. Change config.json to match to resume."
    )


def _load_manifest(path: Path, slice_id: str, query: str | None, commit: str) -> dict[str, Any]:
    try:
        manifest = json.loads(path.read_text(encoding="utf-8"))
    except json.JSONDecodeError as ex:
        raise CaptureError(f"{path} is not valid JSON: {ex}") from None
    if manifest.get("formatVersion") != FORMAT_VERSION:
        raise CaptureError(
            f"{path} has format version {manifest.get('formatVersion')}, "
            f"this CLI writes {FORMAT_VERSION}."
        )
    if manifest["sliceId"] != slice_id:
        raise CaptureError(f"{path} belongs to slice '{manifest['sliceId']}', not '{slice_id}'.")
    if query is not None and query != manifest["query"]:
        raise CaptureError(
            f"The slice was captured with the query '{manifest['query']}', not '{query}'."
        )
    if "secondLevel" not in manifest:
        raise CaptureError(
            f"{path} was written before second levels existed and cannot be resumed. "
            "Capture the slice again."
        )
    if commit != manifest["backendCommit"]:
        raise CaptureError(
            f"The slice was captured at commit {manifest['backendCommit']}, but the checkout is at "
            f"{commit}. Check out that commit to resume it."
        )
    return manifest


class _Session:
    def __init__(self, slice_dir: Path, fetchers: list[Fetcher], runner: Runner):
        self.slice_dir = slice_dir
        self.fetchers = {f.id: f for f in fetchers}
        self.runner = runner
        self.manifest: dict[str, Any] = {}
        self.unwritten: dict[int, list[Any]] | None = None
        """Records held back while the slice must not be written yet; None once it may be."""
        self.ran: set[int] = set()
        """Numbers of the calls run in this session; each call runs at most once per session."""

    @property
    def calls(self) -> list[dict[str, Any]]:
        return self.manifest["calls"]

    def plan(self, fetcher: str, action: str, seed: dict[str, int] | None) -> None:
        self.calls.append(
            {
                "number": len(self.calls) + 1,
                "fetcher": fetcher,
                "action": action,
                "seed": seed,
                "startedAt": None,
                "durationMillis": None,
                "status": "failed",
                "attempts": 0,
                "error": "Not run.",
                "recordCount": None,
            }
        )

    def seeds_of_level(self, level: int) -> list[dict[str, Any]]:
        return [seed for seed in self.manifest["seeds"] if seed["level"] == level]

    def plan_new_seeds(self) -> None:
        """
        Takes the level-1 seeds from the succeeded searches and plans the calls of new ones. The
        level-2 seeds are kept, after the level-1 seeds.
        """
        seeds = [
            {"call": call["number"], "index": index}
            for call in self.calls
            if call["action"] == "query" and call["status"] == "succeeded"
            for index in range(min(SEEDS_PER_SEARCH, call["recordCount"]))
        ]
        self.manifest["seeds"] = [
            {"level": 1, "record": seed} for seed in seeds
        ] + self.seeds_of_level(2)
        planned = [call["seed"] for call in self.calls]
        for seed in seeds:
            if seed in planned:
                continue
            for action in REFERENCE_ACTIONS:
                for fetcher in self.fetchers:
                    self.plan(fetcher, action, seed)

    def first_level_calls(self) -> list[dict[str, Any]]:
        """The search calls and the reference calls of level-1 seeds."""
        level_1 = [seed["record"] for seed in self.seeds_of_level(1)]
        return [c for c in self.calls if c["seed"] is None or c["seed"] in level_1]

    def second_level_waiting_for(self) -> int:
        if self.manifest["secondLevel"] is None or self.seeds_of_level(2):
            return 0
        return sum(c["status"] == "failed" for c in self.first_level_calls())

    def draw_second_level(self) -> bool:
        """
        Draws the level-2 seeds from the records of the succeeded first-level forwards calls and
        plans their reference calls, once every first-level call has succeeded. Draws only once:
        a slice with level-2 seeds never draws again. Returns whether seeds were drawn.
        """
        second_level = self.manifest["secondLevel"]
        if second_level is None or self.seeds_of_level(2):
            return False
        first_level = self.first_level_calls()
        if any(c["status"] != "succeeded" for c in first_level):
            return False
        pool = [
            (c["number"], index)
            for c in first_level
            if c["action"] == "forwards"
            for index in range(c["recordCount"])
        ]
        rng = random.Random(second_level["sampleSeed"])
        drawn = sorted(rng.sample(pool, min(second_level["seedCount"], len(pool))))
        if not drawn:
            return False
        seeds = [{"call": call, "index": index} for call, index in drawn]
        self.manifest["seeds"] += [{"level": 2, "record": seed} for seed in seeds]
        for seed in seeds:
            for action in REFERENCE_ACTIONS:
                for fetcher in sorted(self.fetchers):
                    self.plan(fetcher, action, seed)
        return True

    def run_pending(self, action: str | None = None) -> None:
        for call in self.calls:
            if (
                call["status"] == "failed"
                and call["number"] not in self.ran
                and action in (None, call["action"])
            ):
                self.run(call)

    def run(self, call: dict[str, Any]) -> None:
        fetcher = self.fetchers[call["fetcher"]]
        options = dict(fetcher.options)
        if call["seed"] is None:
            payload = {"search_query": self.manifest["query"], "options": options}
        else:
            try:
                payload = {"paper": self.read_seed(call["seed"]), "options": options}
            except _SeedError as ex:
                self.ran.add(call["number"])
                self.fail(call, str(ex))
                self.write_manifest()
                return
        result = self.runner(fetcher.id, call["action"], json.dumps(payload))
        self.ran.add(call["number"])

        call["startedAt"] = _format_time(result.started_at)
        call["durationMillis"] = result.duration_millis
        call["attempts"] += result.attempts
        if result.records is None:
            self.fail(call, self.scrub(result.error or ""))
        else:
            self.write_records(call["number"], result.records)
            call["status"] = "succeeded"
            call["error"] = None
            call["recordCount"] = len(result.records)
        self.write_manifest()

    def fail(self, call: dict[str, Any], error: str) -> None:
        """
        Marks the call as failed. It has no record file: a resume deletes the files of failed calls
        before it runs any call (see remove_leftover_files).
        """
        call["status"] = "failed"
        call["error"] = error
        call["recordCount"] = None

    def remove_leftover_files(self) -> None:
        """
        Deletes what an interrupted run left in calls/: the *.tmp files of unfinished writes, and
        the record files of failed calls, which a run killed between writing a call's file and the
        manifest leaves behind. Done at the start of a resume, so a failed call has no file even
        if the resume is interrupted before it reaches that call.
        """
        for tmp in (self.slice_dir / CALLS_DIR).glob("*.tmp"):
            tmp.unlink(missing_ok=True)
        for call in self.calls:
            if call["status"] == "failed":
                self.call_file(call["number"]).unlink(missing_ok=True)

    def scrub(self, text: str) -> str:
        """
        Replaces every configured option value of every fetcher, plain or URL-encoded, by ***.
        Values shorter than MIN_SCRUBBED_LENGTH are left alone.
        """
        values = {str(v) for f in self.fetchers.values() for v in f.options.values() if v}
        variants = {
            variant
            for value in values
            if len(value) >= MIN_SCRUBBED_LENGTH
            for variant in (value, quote(value, safe=""), quote_plus(value))
        }
        for variant in sorted(variants, key=len, reverse=True):
            text = text.replace(variant, "***")
        return text

    def call_file(self, number: int) -> Path:
        return self.slice_dir / CALLS_DIR / f"{number:04d}.jsonl.gz"

    def flush(self) -> None:
        """
        Writes the held-back records and the manifest, and writes from now on as calls finish. A
        new slice is written to its staging directory first and then moved into place, so an
        interrupted first write never leaves a slice directory without a manifest.
        """
        if self.unwritten is None:
            self.write_manifest()
            return
        unwritten, self.unwritten = self.unwritten, None
        final_dir = self.slice_dir
        staging = staging_dir(final_dir)
        shutil.rmtree(staging, ignore_errors=True)
        self.slice_dir = staging
        try:
            for number, records in unwritten.items():
                self.write_records(number, records)
            self.write_manifest()
        finally:
            self.slice_dir = final_dir
        staging.rename(final_dir)

    def read_seed(self, seed: dict[str, int]) -> Any:
        path = self.call_file(seed["call"])
        try:
            with gzip.open(path, "rt", encoding="utf-8") as f:
                for index, line in enumerate(f):
                    if index == seed["index"]:
                        return json.loads(line)
        except (OSError, EOFError, zlib.error, UnicodeDecodeError, json.JSONDecodeError) as ex:
            raise _SeedError(f"Seed {seed} cannot be read from {path.name}: {ex}") from None
        raise _SeedError(f"Seed {seed} is missing from {path.name}.")

    def write_records(self, number: int, records: list[Any]) -> None:
        if self.unwritten is not None:
            self.unwritten[number] = records
            return
        lines = "".join(
            json.dumps(r, ensure_ascii=False, separators=(",", ":")) + "\n" for r in records
        )
        _write_atomically(self.call_file(number), gzip.compress(lines.encode("utf-8")))

    def write_manifest(self) -> None:
        if self.unwritten is not None:
            return
        text = json.dumps(self.manifest, indent=2, ensure_ascii=False) + "\n"
        _write_atomically(self.slice_dir / MANIFEST_FILE, text.encode("utf-8"))


def staging_dir(slice_dir: Path) -> Path:
    """
    The directory a new slice is written to before it is moved into place. It cannot be a slice
    directory itself, as slice ids have no dots.
    """
    return slice_dir.with_name(slice_dir.name + ".staging")


def _write_atomically(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_bytes(data)
    os.replace(tmp, path)


def _format_time(time: datetime) -> str:
    return time.astimezone(UTC).strftime("%Y-%m-%dT%H:%M:%SZ")
