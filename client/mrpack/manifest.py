"""Writes and checks the mod-updater manifest (schema 1) served at
https://mc.sirbepy.dev/updater/manifest.json.

build.py calls publish() after it has built our own mods: the jars are copied into the site
repo's site/downloads/ and site/updater/manifest.json is written from them (sha256 + size of the
exact bytes copied). check() then fails if the manifest and the downloads folder disagree.

Only our own jars (build.OWN_MODS) are listed. Third-party mods stay in the .mrpack index, which
carries sha1/sha512 only, and listing them here would leave stale jars behind on a version bump
because "remove" can only name patterns we own.

CLI:
  python manifest.py --check            re-hash every listed jar against site/downloads
  python manifest.py --check --live     also fetch every manifest URL over HTTPS and compare
  python manifest.py --check --url URL  fetch a manifest from URL (the live site) and verify it
The site repo is found via --site or $MC_SITE_REPO.
"""

import argparse
import hashlib
import json
import os
import shutil
import sys
import urllib.request
from pathlib import Path

BASE_URL = "https://mc.sirbepy.dev"
DEFAULT_SITE = Path.home() / "Desktop" / "Projects" / "sirbepys-minecraft-server"
USER_AGENT = "SirBepy/mc-plugins manifest-check"
NAME = "Claude SMP"
# With the Minecraft version, tells the updater which launcher instances can take the jars.
LOADER = "fabric"
# Globs the updater deletes from mods/ before it installs the listed jars: an older version of
# our own mod left next to the new one would stop the game from starting.
REMOVE_PATTERNS = {"classes-tree": "mods/classes-tree-*.jar"}
FILE_KEYS = {"path", "url", "sha256", "size"}
MANIFEST_KEYS = {"schema", "name", "version", "minecraft", "loader", "files", "remove"}


def site_repo(arg=None):
    return Path(arg or os.environ.get("MC_SITE_REPO") or DEFAULT_SITE)


def sha256_of(data):
    return hashlib.sha256(data).hexdigest()


def build_manifest(version, jars, archives, minecraft):
    files = []
    for jar in sorted(jars, key=lambda p: p.name):
        data = jar.read_bytes()
        files.append({
            "path": f"mods/{jar.name}",
            "url": f"{BASE_URL}/downloads/{jar.name}",
            "sha256": sha256_of(data),
            "size": len(data),
        })
    return {
        "schema": 1,
        "name": NAME,
        "version": version,
        "minecraft": minecraft,
        "loader": LOADER,
        "files": files,
        "remove": [REMOVE_PATTERNS[a] for a in archives],
    }


def own_jars(mods_dir, archives):
    """The one current jar of each own mod; two would mean a stale build left in overrides/mods."""
    jars = []
    for archive in archives:
        found = sorted(mods_dir.glob(f"{archive}-*.jar"))
        if len(found) != 1:
            sys.exit(f"expected exactly one {archive}-*.jar in {mods_dir}, found {len(found)}")
        jars.append(found[0])
    return jars


def publish(site, version, mods_dir, archives, minecraft):
    downloads = site / "site" / "downloads"
    updater = site / "site" / "updater"
    if not downloads.is_dir():
        sys.exit(f"site repo not found at {site} (set MC_SITE_REPO or pass --site)")
    updater.mkdir(parents=True, exist_ok=True)
    jars = own_jars(mods_dir, archives)
    for jar in jars:
        shutil.copyfile(jar, downloads / jar.name)
    manifest = build_manifest(version, jars, archives, minecraft)
    path = updater / "manifest.json"
    path.write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {path}")
    check(site)
    return path


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=60) as resp:
        return resp.read()


def problems_in(manifest, read_bytes):
    """read_bytes(entry) returns the bytes the entry points at. Returns a list of problems."""
    problems = []
    if set(manifest) != MANIFEST_KEYS:
        problems.append(f"manifest keys {sorted(manifest)} != {sorted(MANIFEST_KEYS)}")
    if manifest.get("schema") != 1:
        problems.append(f"schema {manifest.get('schema')!r} != 1")
    if not manifest.get("files"):
        problems.append("no files listed")
    for entry in manifest.get("files", []):
        label = entry.get("path", "?")
        if set(entry) != FILE_KEYS:
            problems.append(f"{label}: keys {sorted(entry)} != {sorted(FILE_KEYS)}")
            continue
        name = entry["path"].removeprefix("mods/")
        if not entry["path"].startswith("mods/") or "/" in name:
            problems.append(f"{label}: path must be mods/<jar name>")
        if entry["url"] != f"{BASE_URL}/downloads/{name}":
            problems.append(f"{label}: url {entry['url']} does not match the jar name")
        try:
            data = read_bytes(entry)
        except Exception as exc:  # missing file or failed fetch
            problems.append(f"{label}: cannot read ({exc})")
            continue
        if sha256_of(data) != entry["sha256"]:
            problems.append(f"{label}: sha256 {sha256_of(data)} != {entry['sha256']}")
        if len(data) != entry["size"]:
            problems.append(f"{label}: size {len(data)} != {entry['size']}")
    return problems


def check(site, live=False, url=None):
    if url:
        manifest = json.loads(fetch(url))
        read = lambda e: fetch(e["url"])
    else:
        manifest = json.loads((site / "site" / "updater" / "manifest.json").read_text(encoding="utf-8"))
        downloads = site / "site" / "downloads"
        read = (lambda e: fetch(e["url"])) if live else (lambda e: (downloads / e["path"].removeprefix("mods/")).read_bytes())
    problems = problems_in(manifest, read)
    for p in problems:
        print("FAIL", p)
    if problems:
        sys.exit(1)
    print(f"manifest OK: {len(manifest['files'])} file(s), version {manifest['version']}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", required=True)
    ap.add_argument("--live", action="store_true")
    ap.add_argument("--url")
    ap.add_argument("--site")
    args = ap.parse_args()
    check(site_repo(args.site), live=args.live, url=args.url)


if __name__ == "__main__":
    main()
