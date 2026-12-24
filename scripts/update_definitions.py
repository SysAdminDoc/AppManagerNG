#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Refresh the library, tracker and debloat databases the app ships, and report what changed.

The app never downloads these lists on its own. They're built into the APK from two git
submodules, and this script is the one place that refreshes them:

* ``scripts/android-libraries`` (libs.json) becomes ``res/values/libs.xml``,
  ``res/values/native_libs.xml`` and ``res/values/trackers.xml``.
* ``scripts/android-debloat-list`` becomes ``assets/debloat.json`` and
  ``assets/suggestions.json``.

Steps:

1. Pull the newest commit of each submodule's tracked branch (skip with ``--no-pull``).
2. Run the built-in Python generators (no PHP required).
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
REMOVAL_CAUTION_RANK = {"safe": 0, "delete": 0, "replace": 1, "caution": 2, "unsafe": 3}
# Local safety overrides applied after reading scripts/android-debloat-list so known
# lockout and crash hazards survive submodule refreshes.
DEBLOAT_SAFETY_OVERRIDES: Dict[str, Dict[str, str]] = {
    "jp.co.omronsoft.iwnnime.ml": {
        "min_removal": "caution",
        "warning": (
            "Removing this keyboard can break the lock screen and lock you out on some "
            "Kyocera and Sharp phones. Install and enable another keyboard first."
        ),
    },
    "com.samsung.android.app.aodservice": {
        "min_removal": "caution",
        "warning": (
            "Removing Always On Display can crash SystemUI on Samsung One UI 8 and "
            "breaks the lock-screen clock."
        ),
    },
    "com.bbk.launcher2": {
        "min_removal": "caution",
        "warning": (
            "Removing the stock Vivo launcher breaks the home screen and navigation "
            "gestures unless a replacement launcher is installed and set as default."
        ),
    },
    "com.android.providers.calendar": {
        "min_removal": "caution",
        "warning": (
            "Removing Calendar Storage breaks calendar storage and syncing for both "
            "the stock Calendar app and third-party calendar apps."
        ),
    },
}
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


def android_escape(text: str) -> str:
    return (text.replace("&", "&amp;")
            .replace("@", r"\@")
            .replace("?", r"\?")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace('"', r'\"')
            .replace("'", r"\'"))


def android_escape_slash(text: str) -> str:
    # Escape backslashes first so replacements introduced below aren't double-escaped.
    return (text.replace("\\", r"\\")
            .replace("&", "&amp;")
            .replace("@", r"\@")
            .replace("?", r"\?")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace('"', r'\"')
            .replace("'", r"\'"))


def current_tracker_version(trackers_xml: pathlib.Path = TRACKERS_XML) -> str:
    if trackers_xml.is_file():
        ver = tracker_version(trackers_xml.read_text(encoding="utf-8"))
        if ver:
            return ver
    return dt.datetime.now(dt.timezone.utc).date().isoformat()


def _normalize_code_signatures(code_signatures: str) -> List[str]:
    result: List[str] = []
    for sig in code_signatures.split("|"):
        if sig in result:
            continue
        if sig.startswith("/"):
            sig = sig[1:]
        result.append(sig.replace("/", "."))
    return result


def generate_libraries(libs_file: pathlib.Path,
                       tracker_ver: str,
                       libs_xml: pathlib.Path = LIBS_XML,
                       native_libs_xml: pathlib.Path = NATIVE_LIBS_XML,
                       trackers_xml: pathlib.Path = TRACKERS_XML) -> None:
    if not re.match(r"^\d{4}-\d{2}-\d{2}$", tracker_ver):
        raise UpdateError(f"Invalid tracker database version: {tracker_ver}")
    libs = json.loads(libs_file.read_text(encoding="utf-8"))

    # 1. trackers.xml
    tracker_info: Dict[str, List[str]] = {}
    for lib in libs:
        code_sigs = (lib.get("signatures") or {}).get("code")
        if code_sigs is None:
            continue
        exodus_id = lib.get("exodus_id")
        etip_id = lib.get("etip_id")
        if exodus_id is not None or etip_id is not None:
            label = ("" if exodus_id is not None else "²") + lib["label"]
            tracker_info[label] = _normalize_code_signatures(code_sigs)
    sorted_trackers = sorted(tracker_info.items(), key=lambda kv: kv[0])
    out = [
        '<?xml version="1.0" encoding="utf-8"?>\n',
        '<!-- SPDX-License-Identifier: GPL-3.0-or-later -->\n',
        '<resources>\n',
        f'    <string name="tracker_database_version" translatable="false">{tracker_ver}</string>\n\n',
        '    <string-array name="tracker_signatures">\n',
    ]
    for _, sigs in sorted_trackers:
        for sig in sigs:
            out.append(f"        <item>{sig}</item>\n")
    out.append('    </string-array>\n    <string-array name="tracker_names">\n')
    for tracker, sigs in sorted_trackers:
        for _ in sigs:
            out.append(f"        <item>{tracker}</item>\n")
    out.append('    </string-array>\n</resources>')
    trackers_xml.write_text("".join(out), encoding="utf-8", newline="")

    # 2. native_libs.xml
    native_info = []
    for lib in libs:
        solib = (lib.get("signatures") or {}).get("solib")
        if solib is None:
            continue
        anti_features = lib.get("anti_features") or []
        native_info.append({
            "label": lib["label"],
            "signature": solib,
            "tracker": "Tracking" in anti_features,
            "relativeUrl": lib.get("website") or "",
            "type": lib["type"],
        })
    native_info.sort(key=lambda item: item["label"])
    out = [
        '<?xml version="1.0" encoding="utf-8"?>\n',
        '<!-- SPDX-License-Identifier: GPL-3.0-or-later -->\n',
        '<resources>\n',
        '    <array name="lib_native_signatures">\n',
    ]
    for info in native_info:
        out.append(f'        <item>{android_escape_slash(info["signature"])}</item>\n')
    out.append('    </array>\n    <array name="lib_native_names">\n')
    for info in native_info:
        out.append(f'        <item>{android_escape(info["label"])}</item>\n')
    out.append('    </array>\n    <integer-array name="lib_native_is_tracker">\n')
    for info in native_info:
        out.append(f'        <item>{1 if info["tracker"] else 0}</item>\n')
    out.append('    </integer-array>\n    <array name="lib_native_website">\n')
    for info in native_info:
        out.append(f'        <item>{android_escape(info["relativeUrl"])}</item>\n')
    out.append('    </array>\n    <array name="lib_native_types">\n')
    for info in native_info:
        out.append(f'        <item>{android_escape(info["type"])}</item>\n')
    out.append('    </array>\n</resources>')
    native_libs_xml.write_text("".join(out), encoding="utf-8", newline="")

    # 3. libs.xml
    libs_info: Dict[str, dict] = {}
    for lib in libs:
        code_sigs = (lib.get("signatures") or {}).get("code")
        if code_sigs is None:
            continue
        libs_info[lib["label"]] = {
            "code_sigs": _normalize_code_signatures(code_sigs),
            "type": lib["type"],
            "website": lib.get("website") or "",
        }
    sorted_libs = sorted(libs_info.items(), key=lambda kv: kv[0])
    out = [
        '<?xml version="1.0" encoding="utf-8"?>\n',
        '<!-- SPDX-License-Identifier: GPL-3.0-or-later -->\n',
        '<resources>\n',
        '    <array name="lib_signatures">\n',
    ]
    for _, info in sorted_libs:
        for sig in info["code_sigs"]:
            out.append(f"        <item>{sig}</item>\n")
    out.append('    </array>\n    <array name="lib_names">\n')
    for name, info in sorted_libs:
        for _ in info["code_sigs"]:
            out.append(f"        <item>{android_escape(name)}</item>\n")
    out.append('    </array>\n    <array name="lib_types">\n')
    for _, info in sorted_libs:
        for _ in info["code_sigs"]:
            out.append(f'        <item>{android_escape(info["type"])}</item>\n')
    out.append('    </array>\n    <array name="lib_website">\n')
    for _, info in sorted_libs:
        for _ in info["code_sigs"]:
            out.append(f'        <item>{android_escape(info["website"])}</item>\n')
    out.append('    </array>\n</resources>')
    libs_xml.write_text("".join(out), encoding="utf-8", newline="")


def apply_debloat_safety_overrides(item: dict) -> dict:
    override = DEBLOAT_SAFETY_OVERRIDES.get(item.get("id", ""))
    if not override:
        return item
    min_removal = override.get("min_removal")
    if min_removal:
        current_rank = REMOVAL_CAUTION_RANK.get(item.get("removal", ""), -1)
        target_rank = REMOVAL_CAUTION_RANK[min_removal]
        if current_rank < target_rank:
            item["removal"] = min_removal
    warning = override.get("warning")
    if warning:
        item["warning"] = warning
    return item


def generate_debloat_list(repo_dir: pathlib.Path, target_file: pathlib.Path = DEBLOAT_JSON) -> None:
    debloat_list: List[dict] = []
    for entry in sorted(repo_dir.iterdir(), key=lambda p: p.name):
        if not entry.name.endswith(".json") or not entry.is_file():
            continue
        list_type = entry.name[:-5]
        try:
            items = json.loads(entry.read_text(encoding="utf-8"))
        except json.JSONDecodeError as e:
            raise UpdateError(f"Malformed file: {entry}: {e}") from e
        if not isinstance(items, list):
            raise UpdateError(f"Malformed file: {entry}: expected JSON array")
        for item in items:
            cleaned = dict(item)
            cleaned.pop("suppress", None)
            cleaned["type"] = list_type
            apply_debloat_safety_overrides(cleaned)
            debloat_list.append(cleaned)
    target_file.write_text(
        json.dumps(debloat_list, ensure_ascii=False, separators=(",", ":")),
        encoding="utf-8",
        newline="",
    )


def generate_suggestions(suggestions_dir: pathlib.Path, target_file: pathlib.Path = SUGGESTIONS_JSON) -> None:
    suggestions: List[dict] = []
    for entry in sorted(suggestions_dir.iterdir(), key=lambda p: p.name):
        if not entry.name.endswith(".json") or not entry.is_file():
            continue
        suggestion_id = entry.name[:-5]
        try:
            items = json.loads(entry.read_text(encoding="utf-8"))
        except json.JSONDecodeError as e:
            raise UpdateError(f"Malformed file: {entry}: {e}") from e
        if not isinstance(items, list):
            raise UpdateError(f"Malformed file: {entry}: expected JSON array")
        for suggestion in items:
            enriched = dict(suggestion)
            enriched["_id"] = suggestion_id
            suggestions.append(enriched)
    # The retired make_suggestions.php used json_encode without JSON_UNESCAPED_SLASHES, so "/"
    # went out as "\/". Keep those bytes so a regeneration from unchanged data stays a no-op and
    # the signed definitions manifest still matches. A "/" can only occur inside a JSON string.
    target_file.write_text(
        json.dumps(suggestions, ensure_ascii=False, separators=(",", ":")).replace("/", "\\/"),
        encoding="utf-8",
        newline="",
    )


def regenerate(before: Dict[pathlib.Path, Optional[bytes]]) -> None:
    libs_file = REPO_ROOT / LIBRARIES_MODULE / "libs.json"
    debloat_dir = REPO_ROOT / DEBLOAT_MODULE
    generate_libraries(libs_file, current_tracker_version())
    trackers_before = read_text(before[TRACKERS_XML])
    trackers_now = TRACKERS_XML.read_text(encoding="utf-8")
    if (xml_array(trackers_before, "tracker_signatures") != xml_array(trackers_now, "tracker_signatures")
            or xml_array(trackers_before, "tracker_names") != xml_array(trackers_now, "tracker_names")):
        generate_libraries(libs_file, dt.date.today().isoformat())
    generate_debloat_list(debloat_dir)
    generate_suggestions(debloat_dir / "suggestions")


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
