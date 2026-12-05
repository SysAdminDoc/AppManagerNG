#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Refresh the library, tracker and debloat databases the app ships, and report what changed.

The app never downloads these lists on its own. They're built into the APK from two git
submodules, and this script is the one place that refreshes them:

* ``scripts/android-libraries`` (libs.json) becomes ``res/values/libs.xml``,
  ``res/values/native_libs.xml`` and ``res/values/trackers.xml``
  (through ``update_libraries.php``).
* ``scripts/android-debloat-list`` becomes ``assets/debloat.json`` and
  ``assets/suggestions.json`` (through ``make_debloat_list.php`` and ``make_suggestions.php``).

Steps:

1. Pull the newest commit of each submodule's tracked branch (skip with ``--no-pull``).
2. Run the generators. PHP 8 must be on PATH.
3. Check the output (every list parses, every debloat entry has an id and a known removal type).
4. Print what changed: submodule commits, libraries, trackers and debloat entries added or removed.

When the tracker list changes, ``tracker_database_version`` in trackers.xml moves to today's date,
which is what the Scanner shows as the age of its tracker list.

When ``debloat.json`` or ``suggestions.json`` changes, the signed manifest in
``docs/debloat-definitions/manifest.json`` no longer matches them. Re-sign it with
``scripts/sign-debloat-definitions.py`` (the key is maintainer-local) before those files reach
main, or the optional in-app definition update refuses them.

Usage::

    python scripts/update_definitions.py             # pull, regenerate, report
    python scripts/update_definitions.py --no-pull   # regenerate from the commits checked out now
    python scripts/update_definitions.py --check     # report only, nothing is written or pulled

Review the report and ``git diff``, then commit the submodule bumps together with the regenerated
files. Nothing here runs in CI or in the app.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import pathlib
import re
import shutil
import subprocess
import sys
from collections import Counter
from typing import Dict, List, Optional, Sequence, Set, Tuple

REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent
SCRIPTS = REPO_ROOT / "scripts"
LIBRARIES_MODULE = "scripts/android-libraries"
DEBLOAT_MODULE = "scripts/android-debloat-list"
LIBS_XML = REPO_ROOT / "app/src/main/res/values/libs.xml"
NATIVE_LIBS_XML = REPO_ROOT / "app/src/main/res/values/native_libs.xml"
TRACKERS_XML = REPO_ROOT / "app/src/main/res/values/trackers.xml"
DEBLOAT_JSON = REPO_ROOT / "app/src/main/assets/debloat.json"
SUGGESTIONS_JSON = REPO_ROOT / "app/src/main/assets/suggestions.json"
GENERATED = [LIBS_XML, NATIVE_LIBS_XML, TRACKERS_XML, DEBLOAT_JSON, SUGGESTIONS_JSON]
MANIFEST = "docs/debloat-definitions/manifest.json"
REMOVAL_TYPES = {"delete", "replace", "caution", "unsafe"}
LIST_LIMIT = 25


class UpdateError(Exception):
    pass


def run(args: Sequence[str], cwd: pathlib.Path = REPO_ROOT) -> str:
    result = subprocess.run(list(args), cwd=str(cwd), capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode != 0:
        raise UpdateError(f"{' '.join(args)} failed ({result.returncode}):\n{result.stdout}{result.stderr}")
    return result.stdout + result.stderr


def submodule_head(path: str) -> str:
    return run(["git", "-C", path, "rev-parse", "HEAD"]).strip()


def commits_between(path: str, old: str, new: str) -> List[str]:
    if old == new:
        return []
    out = run(["git", "-C", path, "log", "--format=%h %cs %s", f"{old}..{new}"])
    return [line for line in out.splitlines() if line.strip()]


# --- Reading what the generators wrote -------------------------------------------------------

def xml_array(text: str, name: str) -> List[str]:
    match = re.search(r'<(?:string-|integer-)?array name="%s">(.*?)</(?:string-|integer-)?array>' % re.escape(name),
                      text, re.S)
    if match is None:
        return []
    return re.findall(r"<item>(.*?)</item>", match.group(1), re.S)


def tracker_version(text: str) -> Optional[str]:
    match = re.search(r'name="tracker_database_version"[^>]*>([^<]+)<', text)
    return match.group(1).strip() if match else None


def read_text(data: Optional[bytes]) -> str:
    return data.decode("utf-8") if data else ""


def debloat_entries(data: Optional[bytes]) -> Dict[Tuple[str, str], dict]:
    if not data:
        return {}
    entries = {}
    for item in json.loads(data.decode("utf-8")):
        entries[(item.get("type", ""), item.get("id", ""))] = item
    return entries


def check_debloat(data: bytes) -> List[str]:
    problems = []
    items = json.loads(data.decode("utf-8"))
    if not isinstance(items, list) or not items:
        return ["debloat.json holds no entries"]
    seen: Set[Tuple[str, str]] = set()
    for item in items:
        key = (item.get("type", ""), item.get("id", ""))
        if not key[1]:
            problems.append(f"an entry of {key[0] or '?'} has no id")
        elif key in seen:
            problems.append(f"{key[1]} is listed twice in {key[0]}")
        seen.add(key)
        if item.get("removal") not in REMOVAL_TYPES:
            problems.append(f"{key[1]} has an unknown removal type: {item.get('removal')!r}")
    return problems


def check_resources(text: str, arrays: Sequence[str]) -> List[str]:
    sizes = {name: len(xml_array(text, name)) for name in arrays}
    if len(set(sizes.values())) != 1 or 0 in sizes.values():
        return [f"arrays don't line up: {sizes}"]
    return []


# --- Report ---------------------------------------------------------------------------------

def name_changes(title: str, before: List[str], after: List[str]) -> List[str]:
    old, new = set(before), set(after)
    added, removed = sorted(new - old, key=str.lower), sorted(old - new, key=str.lower)
    lines = [f"{title}: {len(old)} -> {len(new)} (+{len(added)} -{len(removed)})"]
    lines += list_lines("added", added)
    lines += list_lines("removed", removed)
    return lines


def list_lines(label: str, names: List[str]) -> List[str]:
    if not names:
        return []
    shown = ", ".join(names[:LIST_LIMIT])
    more = f" and {len(names) - LIST_LIMIT} more" if len(names) > LIST_LIMIT else ""
    return [f"  {label}: {shown}{more}"]


def signature_changes(title: str, before: List[str], after: List[str]) -> List[str]:
    old, new = Counter(before), Counter(after)
    added = sum((new - old).values())
    removed = sum((old - new).values())
    return [f"{title}: {len(before)} -> {len(after)} (+{added} -{removed})"]


def debloat_report(before: Dict[Tuple[str, str], dict], after: Dict[Tuple[str, str], dict]) -> List[str]:
    added = sorted(k for k in after if k not in before)
    removed = sorted(k for k in before if k not in after)
    changed = sorted(k for k in after if k in before and after[k] != before[k])
    lines = [f"Debloat entries: {len(before)} -> {len(after)} "
             f"(+{len(added)} -{len(removed)}, {len(changed)} changed)"]
    per_list = Counter(k[0] for k in after)
    old_per_list = Counter(k[0] for k in before)
    for name in sorted(set(per_list) | set(old_per_list)):
        if per_list[name] != old_per_list[name]:
            lines.append(f"  {name}: {old_per_list[name]} -> {per_list[name]}")
    lines += list_lines("added", [f"{k[1]} ({k[0]})" for k in added])
    lines += list_lines("removed", [f"{k[1]} ({k[0]})" for k in removed])
    lines += list_lines("changed", [f"{k[1]} ({k[0]})" for k in changed])
    removal_moves = Counter()
    for key in changed:
        old_removal, new_removal = before[key].get("removal"), after[key].get("removal")
        if old_removal != new_removal:
            removal_moves[f"{old_removal} -> {new_removal}"] += 1
    for move, count in sorted(removal_moves.items()):
        lines.append(f"  removal type {move}: {count}")
    return lines


def build_report(before: Dict[pathlib.Path, Optional[bytes]], after: Dict[pathlib.Path, Optional[bytes]]) -> List[str]:
    lines: List[str] = []
    libs_before, libs_after = read_text(before[LIBS_XML]), read_text(after[LIBS_XML])
    lines += name_changes("Libraries", xml_array(libs_before, "lib_names"), xml_array(libs_after, "lib_names"))
    lines += signature_changes("Library signatures", xml_array(libs_before, "lib_signatures"),
                               xml_array(libs_after, "lib_signatures"))
    native_before, native_after = read_text(before[NATIVE_LIBS_XML]), read_text(after[NATIVE_LIBS_XML])
    lines += name_changes("Native libraries", xml_array(native_before, "lib_native_names"),
                          xml_array(native_after, "lib_native_names"))
    trackers_before, trackers_after = read_text(before[TRACKERS_XML]), read_text(after[TRACKERS_XML])
    lines += name_changes("Trackers", xml_array(trackers_before, "tracker_names"),
                          xml_array(trackers_after, "tracker_names"))
    lines += signature_changes("Tracker signatures", xml_array(trackers_before, "tracker_signatures"),
                               xml_array(trackers_after, "tracker_signatures"))
    lines.append(f"Tracker database version: {tracker_version(trackers_before)} -> {tracker_version(trackers_after)}")
    lines += debloat_report(debloat_entries(before[DEBLOAT_JSON]), debloat_entries(after[DEBLOAT_JSON]))
    suggestions_before = json.loads(read_text(before[SUGGESTIONS_JSON]) or "[]")
    suggestions_after = json.loads(read_text(after[SUGGESTIONS_JSON]) or "[]")
    lines.append(f"Suggestions: {len(suggestions_before)} -> {len(suggestions_after)}")
    unchanged = [path.relative_to(REPO_ROOT).as_posix() for path in GENERATED if before[path] == after[path]]
    if unchanged:
        lines.append("Unchanged: " + ", ".join(unchanged))
    return lines


# --- Main -----------------------------------------------------------------------------------

def snapshot() -> Dict[pathlib.Path, Optional[bytes]]:
    return {path: path.read_bytes() if path.exists() else None for path in GENERATED}


def restore(files: Dict[pathlib.Path, Optional[bytes]]) -> None:
    for path, data in files.items():
        if data is None:
            if path.exists():
                path.unlink()
        else:
            path.write_bytes(data)


def php(script: str, *args: str) -> str:
    output = run(["php", str(SCRIPTS / script), *args])
    if "Malformed file" in output:
        raise UpdateError(f"{script} skipped a file it couldn't read:\n{output}")
    return output


def regenerate(before: Dict[pathlib.Path, Optional[bytes]]) -> None:
    php("update_libraries.php")
    trackers_before = read_text(before[TRACKERS_XML])
    trackers_now = TRACKERS_XML.read_text(encoding="utf-8")
    if (xml_array(trackers_before, "tracker_signatures") != xml_array(trackers_now, "tracker_signatures")
            or xml_array(trackers_before, "tracker_names") != xml_array(trackers_now, "tracker_names")):
        php("update_libraries.php", "--tracker-version=" + dt.date.today().isoformat())
    php("make_debloat_list.php")
    php("make_suggestions.php")


def validate() -> List[str]:
    problems = check_debloat(DEBLOAT_JSON.read_bytes())
    json.loads(SUGGESTIONS_JSON.read_text(encoding="utf-8"))
    problems += check_resources(LIBS_XML.read_text(encoding="utf-8"),
                                ["lib_signatures", "lib_names", "lib_types", "lib_website"])
    problems += check_resources(NATIVE_LIBS_XML.read_text(encoding="utf-8"),
                                ["lib_native_signatures", "lib_native_names", "lib_native_is_tracker",
                                 "lib_native_website", "lib_native_types"])
    trackers = TRACKERS_XML.read_text(encoding="utf-8")
    problems += check_resources(trackers, ["tracker_signatures", "tracker_names"])
    if tracker_version(trackers) is None:
        problems.append("trackers.xml has no tracker_database_version")
    return problems


def main(argv: Optional[Sequence[str]] = None) -> int:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--no-pull", action="store_true",
                        help="regenerate from the submodule commits checked out now")
    parser.add_argument("--check", action="store_true",
                        help="print what a regeneration would change, then put every file back (no pull)")
    options = parser.parse_args(argv)

    if shutil.which("php") is None:
        print("PHP 8 isn't on PATH. The generators are PHP scripts, so install it first.", file=sys.stderr)
        return 2
    for module in (LIBRARIES_MODULE, DEBLOAT_MODULE):
        if not (REPO_ROOT / module / ".git").exists():
            print(f"{module} isn't checked out. Run: git submodule update --init", file=sys.stderr)
            return 2

    heads_before = {module: submodule_head(module) for module in (LIBRARIES_MODULE, DEBLOAT_MODULE)}
    if not (options.no_pull or options.check):
        print("Pulling the submodules...")
        run(["git", "submodule", "update", "--init", "--remote", "--", LIBRARIES_MODULE, DEBLOAT_MODULE])
    heads_after = {module: submodule_head(module) for module in (LIBRARIES_MODULE, DEBLOAT_MODULE)}

    before = snapshot()
    try:
        regenerate(before)
        problems = validate()
    except (UpdateError, ValueError, OSError) as e:
        restore(before)
        print(f"Regeneration failed, every generated file was put back.\n{e}", file=sys.stderr)
        return 1
    after = snapshot()
    if options.check:
        restore(before)
    if problems:
        if not options.check:
            restore(before)
        print("The regenerated lists didn't pass their checks, every generated file was put back:", file=sys.stderr)
        for problem in problems:
            print("  " + problem, file=sys.stderr)
        return 1

    print()
    for module in (LIBRARIES_MODULE, DEBLOAT_MODULE):
        commits = commits_between(module, heads_before[module], heads_after[module])
        print(f"{module}: {heads_before[module][:9]} -> {heads_after[module][:9]} ({len(commits)} new commits)")
        for line in list_lines("commits", commits):
            print(line)
    for line in build_report(before, after):
        print(line)
    if before[DEBLOAT_JSON] != after[DEBLOAT_JSON] or before[SUGGESTIONS_JSON] != after[SUGGESTIONS_JSON]:
        print(f"\nThe debloat lists changed, so {MANIFEST} no longer matches them. Re-sign it with "
              f"scripts/sign-debloat-definitions.py before these files reach main.")
    if options.check:
        print("\n--check: nothing was written.")
    else:
        print("\nReview with git diff, then commit the submodules and the regenerated files together.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
