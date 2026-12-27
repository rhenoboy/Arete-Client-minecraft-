# Changing the mod list

The launcher downloads its mod list from the `data` folder on the `main` branch.

- `data/mods.json` says which mods are offered, in which bundle, and which are on by default. A new mod gets its newest
  version by itself.
- Mods of our own are under `own` in `data/mods.json`. Their files are in `data/arete/mods`, see
  [ingame](../ingame/README.md). A version without a file is skipped.
- `data/versions/<minecraft>.json` pins the exact version of each mod.
- `data/arete` holds the files the launcher downloads. `build.py` writes the bundles in it. The version cards are in
  `data/arete/versions/metadata.json`.

After a change, run:

```sh
python3 data/build.py            # keep the pinned versions
python3 data/build.py --update   # move every mod to its newest release
python3 data/check.py            # look for missing helpers
```

Mods a chosen mod needs are added by themselves, and the player does not see them in the list. A few mods forget to name
one on their page. `check.py` finds those, put them under `needs` in `data/mods.json`.

Does a mod break the game on one Minecraft version? Leave it out there: `"skip": {"26.4.1": {"its-name": "why"}}`.

Start the game once with every version you changed before you push. Everybody gets the new list the moment it is on `main`.

## A new Minecraft version

1. Copy the newest file in `data/versions`, change `minecraft`, `loader_version` and `java`, and empty `pins`.
2. Run `build.py`. It leaves out a mod that is not there yet for this version. Run it again later and it comes along.
3. Add a card to `data/arete/versions/metadata.json` and a line to `arts.json` next to it.
4. Put its background in `data/arete/versions/art`: your own screenshot, 1920 by 1080, saved as JPEG. Press F1 in the game to
   hide the hand and the bars. Screenshots of your own game are fine, files from the game itself are not.
