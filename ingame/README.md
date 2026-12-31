# Arete UI

The look of Arete Client inside Minecraft: the title screen, loading screen, the way to a world or server, the pause menu,
round buttons, a small HUD and the logo before names. It is a normal Fabric mod that the launcher installs by itself.

Every part has its own card in the Mods screen (Right Shift, or Mods on the title screen) and can be turned off. Then
Minecraft's own screen comes back.

| Folder | What it does |
| --- | --- |
| `draw` | Draws round shapes, letters and pictures on real pixels, sharp at every GUI scale |
| `screen` | Arete's own screens |
| `hud` | What you see while you play, and the logo before names |
| `party` | Friends and the party, with the small online service in [`service`](../service) |
| `pvp` | The PvP modules: effects, hit color, combo, cooldowns, supplies, crosshair, item sizes, low fire, shield and totems. They only listen and draw, and send nothing |
| `wear` | The wardrobe: wings, capes, hats, pets, auras, emotes and your skin. What you wear goes to other Arete players through [`service`](../service), your skin goes to your own Minecraft account |
| `mods` | The list of mods, their settings, and asking the launcher to turn them on or off |
| `mixin` | Hangs all of it in Minecraft |

The words on Arete's own screens are always English, whatever language Minecraft is set to (`Words`).
Minecraft's own menus keep the language that the player chose.

## One source for every version

Minecraft's own code differs a little per version. `versions.json` lists the versions and the names that changed. Bigger
differences are in the code, for the newest version, with older ones behind `//$`:

```java
//#if 26.4
graphics.mouseX();   // from 26.4 on
//#else
//$ mouseX;          // before it
//#endif
```

## Building and testing

You need Java 25 and [Gradle](https://gradle.org) 9.

```sh
gradle :26.3:runClient        # start one version with the mod in it
gradle build                  # make the mod for every version
gradle publishToLauncher      # and put it where the launcher downloads it
python3 ../data/build.py      # then write the new mod list
```

`runClient` checks at the start that every mixin fits. Look for `All changes fit this Minecraft version` in the log. Mods in
`run/<version>/mods` are loaded too.

Raise `VERSION` for every change that goes to players. The mod list on `main` is live: once it is there, everybody gets it.

## Where things come from

The code is GPL-3.0-only, like the launcher, with [an extra permission](LICENSE-EXCEPTION.md) for Discord's library.
Everything in the wardrobe is drawn for Arete by the scripts in `wear`. The letters are Google Sans Flex (SIL Open Font License, copied from the
launcher together with its licence), the places in `scenes` are pictures made in the game itself for this mod, and
`icons.py` makes the icons from the launcher's.
`pvp/sprites.py` draws the pieces of the PvP effects.

## Voice

The party talks through Discord's Social SDK. Discord only allows its library as a part of the finished app, so it is not in
this repository and must never be added to it. Set `ARETE_DISCORD_SDK` to the folder with `discord_partner_sdk.dll` before a
build, and it goes into the mod file. A build without it works too, but has no voice.
