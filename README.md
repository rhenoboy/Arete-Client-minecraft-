<img src="packages/oneclient_app/icons/128x128@2x.png" alt="" width="88">

# Arete Client

A clean and fast open source Minecraft launcher. Pick a version, press Play, and the performance mods are already in place.

Arete (ἀρετή) is ancient Greek for excellence: becoming the best version of yourself. That is the idea behind Arete Client.
Every match, every build, a little better than the last.

![The home screen](docs/img/home.jpg)

> **Early version.** Expect rough edges.

## What it does

- **Fast by default.** Sodium, Lithium, FerriteCore, ImmediatelyFast, ModernFix and more are switched on for you. The launcher also picks good memory and Java settings.
- **Its own look inside Minecraft.** The title screen, loading screen, connecting screen and pause menu are Arete's, in Minecraft 26.1.2 and newer. Every part can be switched off in the game.
- **Out of the way while you play.** Its window closes when the game opens and is back when you stop, so Minecraft gets the memory.
- **Your own mods come first.** Can one of ours not run next to one of yours? Then ours stays out, before the game would crash.
- **Seven versions ready to go.** 1.8.9, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3 and 26.4.1.
- **Real Minecraft backgrounds.** Every version opens with its own place, photographed in the game with shaders.
- **Extras when you want them.** HUD, Looks and Tools are off until you switch them on. You can also add mods from Modrinth.
- **No tracking.** No accounts, chat, crash reports or ads from us. The code blocks the online services of the launcher it is based on.

![The versions screen](docs/img/versions.jpg)

## Download

Get the Windows installer from the [newest release](https://github.com/rhenoboy/Arete-Client-minecraft-/releases/latest). It is not
signed, so Windows shows a warning.

Every change on `main` also makes a test installer: open
[Actions](https://github.com/rhenoboy/Arete-Client-minecraft-/actions/workflows/windows.yml), pick the newest green run and download
`Arete-Client-Windows`.

## Build it yourself

You need [Rust](https://rustup.rs) 1.97 or newer.

```sh
cargo run -p oneclient_app              # try it
cargo build --release -p oneclient_app  # fast build, in target/release
```

On Linux you also need a C compiler, `pkg-config`, `clang` and the development packages for fontconfig, freetype, OpenGL,
EGL, Wayland, X11, xkbcommon and D-Bus.

| Setting at build time | What it is for |
|---|---|
| `ARETE_MICROSOFT_CLIENT_ID` | Your own app id for [Microsoft sign-in](docs/microsoft-login.md) |
| `ARETE_CURSEFORGE_API_KEY` | Mods from CurseForge. A player can also fill in their own key in Settings |
| `ARETE_DISCORD_CLIENT_ID` | Showing the game on Discord |
| `ARETE_META_URL_BASE` | Reading the mod list from another address, for testing |

Set `ARETE_JVM_ARGS` when you *start* Arete to add Java arguments to every game of that session, for example to measure them.

## Where things are

| Folder | What is in it |
|---|---|
| `packages/oneclient_app` | The app: screens, themes and icons |
| `packages/oneclient_core` and the other packages | Downloads, mods, accounts and starting the game |
| `ingame` | Arete UI, the mod with the look inside Minecraft. See [how it works](ingame/README.md) |
| `data` | The mod list. See [how to change it](docs/mods.md) |
| `brand` | The script that draws the logo and the icons |
| `website` | The website. See [how it works](website/README.md) |
| `discord` | The bot of the Discord server. See [how it works](discord/README.md) |
| `tools/fps` | A test that measures the FPS in the game. See [how it works](tools/fps/README.md) |

The launcher reads the list of Minecraft and loader versions from `meta.polyfrost.org`, and its crash tips from Polyfrost's
public list on GitHub. It uses nothing else from Polyfrost.

## Licence and credits

GPL-3.0-only, see [LICENSE](LICENSE). Arete Client is a modified version of
[OneClient by Polyfrost](https://github.com/Polyfrost/OneLauncher). Polyfrost did not make it and does not support it. All
credits are in [ATTRIBUTION.md](ATTRIBUTION.md).

Arete Client is not an official Minecraft product. It is not approved by or associated with Mojang or Microsoft.
