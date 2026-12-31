#!/usr/bin/env python3
"""Builds the files Arete Client downloads: the mod bundles and the version list.

    python3 data/build.py            use the pinned mod versions
    python3 data/build.py --update   first move every pin to the newest release

mods.json says which mods are offered, versions/<minecraft>.json which version of
each mod is used. Only the standard library is needed.
"""

import argparse
import hashlib
import io
import json
import sys
import urllib.parse
import urllib.request
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / "arete"
API = "https://api.modrinth.com/v2"
LIVE = "https://raw.githubusercontent.com/rhenoboy/Arete-Client-minecraft-/early-access/data"
AGENT = {"User-Agent": "arete-client-data", "Content-Type": "application/json"}


def api(path, **query):
    if query:
        path += "?" + urllib.parse.urlencode({k: json.dumps(v) for k, v in query.items()})
    request = urllib.request.Request(API + path, headers=AGENT)
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def by_id(kind, ids):
    """Looks up many projects or versions at once."""
    ids, found = sorted(set(ids)), {}
    for start in range(0, len(ids), 80):
        for item in api(f"/{kind}", ids=ids[start : start + 80]):
            found[item["id"]] = item
    return found


def newest(project, minecraft, loader):
    loaders = ["ornithe", "fabric"] if loader == "ornithe" else [loader]
    versions = api(f"/project/{project}/version", loaders=loaders, game_versions=[minecraft])
    stable = [v for v in versions if v["version_type"] == "release"]
    return (stable or versions or [None])[0]


def pin_new(names, minecraft, loader, pins):
    """Pins a mod that was just added to mods.json, the first name that has a version wins."""
    for name in names:
        version = newest(name, minecraft, loader)
        if version:
            pins[name] = {"project": version["project_id"], "version": version["id"]}
            print(f"  {minecraft}: added {name} {version['version_number']}")
            return name
    return None


def jar(version):
    files = version["files"]
    return next((f for f in files if f["primary"]), files[0])


def required(version, forgotten, ignored):
    named = [d["project_id"] for d in version["dependencies"] if d["dependency_type"] == "required"]
    return [p for p in named + forgotten.get(version["project_id"], []) if p and p not in ignored]


def pack_file(version, project, on, hidden):
    file = jar(version)
    return {
        "path": "mods/" + file["filename"],
        "hashes": {"sha1": file["hashes"]["sha1"], "sha512": file["hashes"]["sha512"]},
        "downloads": [file["url"]],
        "fileSize": file["size"],
        "enabled": on,
        "hidden": hidden,
        "name": project["title"],
    }


def own_file(name, own, minecraft, on):
    """A mod of our own lies in arete/mods, see ingame/README.md. None if it is not there for this version."""
    found = sorted((OUT / "mods").glob(f"{name}-{minecraft}-*.jar"))
    if len(found) > 1:
        sys.exit(f"{minecraft}: more than one {name} in arete/mods, remove the old one")
    if not found:
        return None
    content = found[0].read_bytes()
    return {
        "path": f"mods/{found[0].name}",
        "hashes": {"sha1": hashlib.sha1(content).hexdigest(), "sha512": hashlib.sha512(content).hexdigest()},
        "downloads": [f"{LIVE}/arete/mods/{found[0].name}"],
        "fileSize": len(content),
        "enabled": on,
        "hidden": False,
        "id": name,
        "name": own["title"],
        "overrides": {"name": own["title"], "description": own["about"], "authors": ["Arete Client"]},
    }


def write_zip(path, name, text):
    """The same input always gives the same bytes, so nobody downloads a bundle twice."""
    buffer = io.BytesIO()
    with zipfile.ZipFile(buffer, "w", zipfile.ZIP_DEFLATED) as archive:
        archive.writestr(zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0)), text)
    path.write_bytes(buffer.getvalue())
    return hashlib.sha1(buffer.getvalue()).hexdigest()


def build(lock_path, mods, update):
    lock = json.loads(lock_path.read_text())
    minecraft, loader, pins = lock["minecraft"], lock["loader"], lock["pins"]
    skip = mods["skip"].get(minecraft, {})

    wanted, ours, helped = {}, {}, {}
    for title, bundle in mods["bundles"].items():
        picks = bundle.get(loader)
        if not picks:
            continue
        wanted[title], ours[title], helped[title] = [], [], []
        for on in (True, False):
            for names in picks["on" if on else "off"]:
                names = [names] if isinstance(names, str) else names
                if any(n in skip for n in names):
                    continue
                if names[0] in mods["own"]:
                    file = own_file(names[0], mods["own"][names[0]], minecraft, on)
                    if file is None:
                        print(f"  {minecraft}: no version of {names[0]}")
                        continue
                    ours[title].append(file)
                    for helper in mods["own"][names[0]]["needs"]:
                        if helper in pins or pin_new([helper], minecraft, loader, pins):
                            helped[title].append(pins[helper]["project"])
                    continue
                name = next((n for n in names if n in pins), None) or pin_new(names, minecraft, loader, pins)
                if name is None:
                    print(f"  {minecraft}: no version of {names[0]}")
                    continue
                wanted[title].append((pins[name]["project"], on))

    # Some mods forget to name a helper on their page
    forgotten = {}
    for name, helpers in mods["needs"].items():
        for helper in helpers:
            if name in pins and (helper in pins or pin_new([helper], minecraft, loader, pins)):
                forgotten.setdefault(pins[name]["project"], []).append(pins[helper]["project"])

    if update:
        for name, pin in pins.items():
            version = newest(pin["project"], minecraft, loader)
            if version:
                pin["version"] = version["id"]

    pins = {name: pin for name, pin in pins.items() if pin.get("version", "").isalnum()}

    versions = {}
    for version in by_id("versions", [p["version"] for p in pins.values()]).values():
        versions[version["project_id"]] = version

    # Every mod a chosen mod needs comes along, also when that one needs more
    queue = [project for picks in wanted.values() for project, _ in picks]
    queue += [project for projects in helped.values() for project in projects]
    seen, ignored = set(), set()
    while queue:
        project = queue.pop()
        if project in seen:
            continue
        seen.add(project)
        if project not in versions:
            version = newest(project, minecraft, loader)
            if version is None:
                info = api(f"/project/{project}")
                if loader not in info["loaders"]:
                    # Some releases list a helper that only exists for another loader
                    print(f"  {minecraft}: ignored {info['slug']}, it is not for {loader}")
                    ignored.add(project)
                    seen.discard(project)
                    continue
                sys.exit(f"{minecraft}: {project} is needed but has no version for it")
            versions[project] = version
        queue += required(versions[project], forgotten, ignored)

    projects = by_id("projects", seen)
    lock["pins"] = {
        projects[p]["slug"]: {"project": p, "version": versions[p]["id"]}
        for p in sorted(seen, key=lambda p: projects[p]["slug"])
    }
    lock_path.write_text(json.dumps(lock, indent=2) + "\n")

    entries = []
    for title, picks in wanted.items():
        if not picks and not ours[title]:
            continue
        files = ours[title] + [pack_file(versions[p], projects[p], on, False) for p, on in picks]
        helpers = [p for p in helped[title] if p not in {p for p, _ in picks}]
        chosen = {p for p, _ in picks} | set(helpers)
        queue = list(chosen)
        while queue:
            for needed in required(versions[queue.pop()], forgotten, ignored):
                if needed not in chosen:
                    chosen.add(needed)
                    queue.append(needed)
                    helpers.append(needed)
        helpers.sort(key=lambda p: projects[p]["slug"])
        files += [pack_file(versions[p], projects[p], True, True) for p in helpers]

        index = {
            "formatVersion": 1,
            "game": "minecraft",
            "name": f"Arete Client {minecraft} [{title}]",
            "versionId": "1",
            "category": title,
            "enabled": mods["bundles"][title]["on"],
            "javaVersionOverride": lock["java"],
            "dependencies": {"minecraft": minecraft, "fabric-loader": lock["loader_version"]},
            "files": files,
        }
        file_name = f"{title.lower()}-{minecraft}-{loader}.mrpack"
        sha1 = write_zip(OUT / "bundles/stable" / file_name, "modrinth.index.json", json.dumps(index, indent=1))
        entries.append({"path": f"/arete/bundles/stable/{file_name}", "sha1": sha1})
        print(f"  {file_name}: {len(files) - len(helpers)} mods, {len(helpers)} helpers")
    return minecraft, loader, entries


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--update", action="store_true", help="move every pin to the newest release")
    args = parser.parse_args()

    mods = json.loads((HERE / "mods.json").read_text())
    (OUT / "bundles/stable").mkdir(parents=True, exist_ok=True)
    catalogue = {}
    for lock_path in sorted((HERE / "versions").glob("*.json")):
        minecraft, loader, entries = build(lock_path, mods, args.update)
        catalogue[minecraft] = {loader: entries}
    text = json.dumps({"versions": catalogue, "modrinthVersions": {}}, indent=2) + "\n"
    (OUT / "bundles/stable/metadata.json").write_text(text)


if __name__ == "__main__":
    main()
