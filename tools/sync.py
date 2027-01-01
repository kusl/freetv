import argparse
import json
import re
import subprocess
import sys
import tempfile
import unicodedata
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CATALOG = ROOT / "app/src/main/assets/catalog.json"
SOURCES = Path(__file__).with_name("sources.json")
API = "https://raw.githubusercontent.com/iptv-org/api/gh-pages/{}.json"
IPTV_ORG = ("https://github.com/iptv-org/iptv", "gh-pages")
FREE_TV = ("https://github.com/Free-TV/IPTV", "master")
KINDS = ("countries", "categories", "regions", "languages")
LARGEST_LOSS = 0.2
SMALLEST_CHANNEL_COUNT = 10000
DETAILS = {
    "name": "name",
    "alt_names": "aliases",
    "network": "network",
    "owners": "owners",
    "categories": "categories",
    "launched": "launched",
    "closed": "closed",
    "website": "website",
}


def fetch(name):
    with urllib.request.urlopen(API.format(name), timeout=60) as response:
        return json.load(response)


def list_files(repository, branch):
    with tempfile.TemporaryDirectory() as directory:
        clone = ["git", "clone", "--quiet", "--depth", "1", "--filter=blob:none", "--no-checkout"]
        subprocess.run([*clone, "--branch", branch, repository, directory], check=True)
        tree = ["git", "-C", directory, "ls-tree", "-r", "--name-only", "HEAD"]
        return subprocess.run(tree, check=True, capture_output=True, text=True).stdout.splitlines()


def slug(name):
    plain = unicodedata.normalize("NFKD", name).encode("ascii", "ignore").decode().lower()
    return re.sub(r"[^a-z0-9]+", "_", plain).strip("_")


def playlist_names(files, pattern):
    return sorted(match[1] for match in (re.fullmatch(pattern, file) for file in files) if match)


def build_catalog(sources, api, iptv_files, free_tv_files):
    names = {
        "countries": {item["code"].lower(): item["name"] for item in api["countries"]},
        "regions": {item["code"].lower(): item["name"] for item in api["regions"]},
        "languages": {item["code"]: item["name"] for item in api["languages"]},
        "categories": {item["id"]: item["name"] for item in api["categories"]},
    }
    for kind, extra in sources["names"].items():
        names[kind].update(extra)
    playlists = {kind: {} for kind in KINDS}
    warnings = []
    for kind in KINDS:
        for code in playlist_names(iptv_files, rf"{kind}/([^/]+)\.m3u"):
            if code not in sources["excluded"].get(kind, []):
                playlists[kind][code] = [f"iptv-org:{kind}/{code}"]
    by_slug = {slug(name): code for code, name in names["countries"].items()}
    by_slug.update({code: code for code in names["countries"]})
    rules = sources["freeTv"]
    for name in playlist_names(free_tv_files, r"playlists/playlist_([^/]+)\.m3u8"):
        if name in rules["ignored"]:
            continue
        kind = "categories" if name in rules["categories"] else "countries"
        code = rules[kind].get(name) or by_slug.get(name)
        if code is None:
            warnings.append(f"Free-TV has a playlist named `{name}` that is not assigned in `tools/sources.json`")
        else:
            playlists[kind].setdefault(code, []).append(f"free-tv:{name}")
    for kind, extra in sources["extra"].items():
        for code, added in extra.items():
            playlists[kind].setdefault(code, []).extend(added)
    catalog = {"providers": sources["providers"]}
    for kind in KINDS:
        entries = []
        for code, urls in playlists[kind].items():
            if code not in names[kind] and code != "undefined":
                warnings.append(f"`{kind}/{code}` has no name upstream")
            entries.append({"code": code, "name": names[kind].get(code, code.capitalize()), "playlists": urls})
        catalog[kind] = sorted(entries, key=lambda entry: (entry["code"] == "undefined", slug(entry["name"]), entry["code"]))
    return catalog, warnings


def find_problems(old, new):
    problems = []
    for kind in KINDS:
        before, after = len(old.get(kind, [])), len(new[kind])
        if after < before * (1 - LARGEST_LOSS):
            problems.append(f"{kind} dropped from {before} to {after}")
        codes = [entry["code"] for entry in new[kind]]
        if len(codes) != len(set(codes)):
            problems.append(f"{kind} has duplicate codes")
        if not all(entry["name"] and entry["playlists"] for entry in new[kind]):
            problems.append(f"{kind} has an entry without a name or a playlist")
    return problems


def describe_changes(old, new, warnings):
    lines = []
    for kind in KINDS:
        before = {entry["code"]: entry for entry in old.get(kind, [])}
        after = {entry["code"]: entry for entry in new[kind]}
        added = [f"{after[code]['name']} (`{code}`)" for code in after if code not in before]
        removed = [f"{before[code]['name']} (`{code}`)" for code in before if code not in after]
        changed = [f"{after[code]['name']} (`{code}`)" for code in after if code in before and after[code] != before[code]]
        for title, items in (("Added", added), ("Removed", removed), ("Changed", changed)):
            if items:
                lines.append(f"- {title} {kind}: {', '.join(items)}")
    if old.get("providers") != new["providers"]:
        lines.append("- Changed providers")
    if warnings:
        lines += ["", "Needs attention:", "", *(f"- {warning}" for warning in warnings)]
    return "\n".join(lines)


def sync_catalog(summary):
    sources = json.loads(SOURCES.read_text())
    api = {kind: fetch(kind) for kind in KINDS}
    old = json.loads(CATALOG.read_text()) if CATALOG.exists() else {}
    new, warnings = build_catalog(sources, api, list_files(*IPTV_ORG), list_files(*FREE_TV))
    problems = find_problems(old, new)
    if problems:
        sys.exit("Refusing to update the catalog: " + "; ".join(problems))
    CATALOG.write_text(json.dumps(new, ensure_ascii=False, indent=2) + "\n")
    text = describe_changes(old, new, warnings)
    print(text or "The catalog is up to date")
    for warning in warnings:
        print(f"::warning::{warning}")
    if summary:
        Path(summary).write_text(text + "\n")


def build_details(channels, feeds):
    names = {channel["id"]: channel["name"] for channel in channels}
    languages = {}
    for feed in feeds:
        languages.setdefault(feed["channel"], set()).update(feed["languages"])
    countries = {}
    for channel in channels:
        if channel["is_nsfw"]:
            continue
        details = {name: channel[key] for key, name in DETAILS.items() if channel.get(key)}
        if languages.get(channel["id"]):
            details["languages"] = sorted(languages[channel["id"]])
        replacement = names.get((channel.get("replaced_by") or "").split("@")[0])
        if replacement:
            details["replacedBy"] = replacement
        countries.setdefault(channel["country"].lower(), {})[channel["id"]] = details
    return countries


def sync_channels(output):
    countries = build_details(fetch("channels"), fetch("feeds"))
    count = sum(len(channels) for channels in countries.values())
    if count < SMALLEST_CHANNEL_COUNT:
        sys.exit(f"Refusing to publish only {count} channels")
    directory = Path(output) / "channels"
    directory.mkdir(parents=True, exist_ok=True)
    for country, channels in countries.items():
        text = json.dumps(dict(sorted(channels.items())), ensure_ascii=False, separators=(",", ":"))
        (directory / f"{country}.json").write_text(text + "\n")
    print(f"Wrote {count} channels in {len(countries)} countries")


def main():
    parser = argparse.ArgumentParser(description="Update the data that Free TV takes from upstream projects")
    commands = parser.add_subparsers(dest="command", required=True)
    catalog = commands.add_parser("catalog", help="update app/src/main/assets/catalog.json")
    catalog.add_argument("--summary", help="write a Markdown list of the changes to this file")
    channels = commands.add_parser("channels", help="write channel details, one file for each country")
    channels.add_argument("output", help="directory to write to")
    arguments = parser.parse_args()
    if arguments.command == "catalog":
        sync_catalog(arguments.summary)
    else:
        sync_channels(arguments.output)


if __name__ == "__main__":
    main()
