#!/usr/bin/env python3
"""Looks for helpers that are missing from a bundle. Without them the game does not start.

    python3 data/check.py

A mod says in its own file which other mods it needs, but not always on its Modrinth
page, which is what build.py reads. Put what this finds under 'needs' in mods.json and
run build.py again. The mod files (about 250 MB) are kept for the next time.
"""

import hashlib
import io
import json
import sys
import tempfile
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

sys.dont_write_bytecode = True
from build import HERE, LIVE  # noqa: E402

BUNDLES = Path(__file__).resolve().parent / "arete/bundles/stable"
KEPT = Path(tempfile.gettempdir()) / "arete-client-mods"
AGENT = {"User-Agent": "arete-client-data"}
BUILT_IN = {"minecraft", "java", "fabricloader", "fabric-loader", "mixinextras"}


def fetch(file):
    if file["downloads"][0].startswith(LIVE):
        # Our own mods come from this folder, they may not be on main yet
        return (HERE / file["downloads"][0].removeprefix(LIVE + "/")).read_bytes()
    sha1 = file["hashes"]["sha1"]
    kept = KEPT / sha1
    if not kept.exists():
        with urllib.request.urlopen(urllib.request.Request(file["downloads"][0], headers=AGENT), timeout=60) as response:
            jar = response.read()
        if hashlib.sha1(jar).hexdigest() != sha1:
            sys.exit(f"{file['name']}: the download is damaged")
        kept.write_bytes(jar)
    return kept.read_bytes()


def read(jar):
    """The ids a mod file brings, also from the mods packed inside it, and the ids it needs."""
    archive = zipfile.ZipFile(io.BytesIO(jar))
    if "fabric.mod.json" not in archive.namelist():
        return set(), set()
    mod = json.loads(archive.read("fabric.mod.json"), strict=False)
    brings, needs = {mod["id"], *mod.get("provides", [])}, set(mod.get("depends", {}))
    for inner in mod.get("jars", []):
        more_brings, more_needs = read(archive.read(inner["file"]))
        brings |= more_brings
        needs |= more_needs
    return brings, needs


def main():
    KEPT.mkdir(exist_ok=True)
    bundles = {
        path.name: json.loads(zipfile.ZipFile(path).read("modrinth.index.json"))["files"]
        for path in sorted(BUNDLES.glob("*.mrpack"))
    }
    files = {file["hashes"]["sha1"]: file for listed in bundles.values() for file in listed}
    with ThreadPoolExecutor(6) as pool:
        mods = dict(zip(files, pool.map(lambda file: read(fetch(file)), files.values())))

    missing = 0
    for bundle, listed in bundles.items():
        jars = {file["name"]: mods[file["hashes"]["sha1"]] for file in listed}
        there = BUILT_IN.union(*(brings for brings, _ in jars.values()))
        for name, (_, needs) in jars.items():
            for helper in sorted(needs - there):
                missing += 1
                print(f"{bundle}: {name} needs {helper}")
    sys.exit(1 if missing else print(f"{len(files)} mod files in {len(bundles)} bundles, no helper is missing"))


if __name__ == "__main__":
    main()
