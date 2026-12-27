# Changing the mod list

The launcher downloads its mod list from the `data` folder on the `main` branch.

- `data/mods.json` says which mods are offered, in which bundle, and which are on by default.
- `data/versions/<minecraft>.json` pins the exact version of each mod.
- `data/arete` holds the files the launcher downloads. `build.py` writes the bundles in it. The version cards are in
  `data/arete/versions/metadata.json`.

After a change, run:

```sh
python3 data/build.py            # keep the pinned versions
python3 data/build.py --update   # move every mod to its newest release
```

Start the game once with every version you changed before you push. Mods a chosen mod needs are added by themselves, and
the player does not see them in the list.

## A new Minecraft version

1. Copy the newest file in `data/versions`, change `minecraft`, `loader_version` and `java`, and empty `pins`.
2. Add the project id of every mod you want to `pins`.
3. Add a card to `data/arete/versions/metadata.json` and a line to `arts.json` next to it.
4. Put its background in `data/arete/versions/art`: your own screenshot, 1920 by 1080, saved as JPEG. Press F1 in the game to
   hide the hand and the bars. Screenshots of your own game are fine, files from the game itself are not.
5. Run `build.py --update`.
