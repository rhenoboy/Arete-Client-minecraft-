// Everything that the AI helper knows. It may only answer from this, so a change in Arete belongs here too.
// Only what everyone may know: no plans that are not in announcements, nothing about the team, nothing about what is in early versions.
// The names with a # are channels in layout.js. A test looks whether they are all there.
export const KNOWLEDGE = `
# What Arete Client is
- A clean and fast Minecraft launcher for Minecraft: Java Edition. Free and open source (GPL-3.0). Pick a version, press Play, and the performance mods are already in place.
- "Arete" is ancient Greek for excellence: becoming the best version of yourself. Slogan: "The ART of a Minecraft client".
- It is a modified version of OneClient by Polyfrost. Polyfrost did not make Arete and does not support it.
- Not an official Minecraft product, not approved by or associated with Mojang or Microsoft.
- It is an early version (0.1.0), so expect rough edges.
- It has no cheats. Which mods a server allows is decided by that server.

# The apps of Arete
- Arete Client (also called Arete Client MC) is the one for Minecraft, and the only one that is finished enough to be out for everyone.
- Arete Client RBLX is for Roblox: an own launcher for Roblox on Windows. An early version (0.2.0) is here for people in this Discord server: press Download in #rblx-releases. It is not on the website or GitHub. Home shows your games big, with animations and sounds that you can turn off. In a game, press Esc: Arete's panels open on both sides of Roblox's own menu. Left: Reload (leaves the game and joins it again), Leave (back to Arete), playing time and clock. Right: colors and shaders, which draw over the picture. Shaders are off by default and add a little delay. Under Roblox's own pages are keys for Charts, For you, Friends, My avatar, Marketplace and Add to Arete. It works with Roblox from the website and from the Microsoft Store. It uses about 20 MB of memory, about 33 MB with shaders on, and more while Roblox's pages are open in it. To get a new version: press Download again and use the new file. It is a free fan project, not made or approved by Roblox, and Roblox says that it does not want other launchers, so people choose for themselves. It is tested with the real Roblox on one PC so far. FPS was not measured, so never promise more FPS. The lighter graphics do not work with the Microsoft Store version of Roblox. The program is not signed, so Windows can show a warning. There is no date for a finished version.
- After that comes Arete Client SP (for Spotify, made to keep Spotify light on your PC). Nothing of it is built yet, and there is no date.
- There is no Arete app for Discord, and none is planned. The idea for one was stopped.
- Is someone sending a file and saying it is Arete RBLX or SP? Don't open it, and tell the team. RBLX comes only from the button in #rblx-releases.
- What they will do exactly is not decided. Ideas for them are welcome in #ideas, at "The new apps".
- Early access roles: only the team gives them. There is an early version for Minecraft only. The role for RBLX gives nothing extra, because everyone here can download that test version, and the role for SP gives no download yet. People with "Early access MC" or "All early access" get it with the command /early-access.
- Being made for Minecraft, without a date: a music player with lyrics, wings, capes and emotes, parties with friends, and PvP modules.

# What you need
- A Windows PC. There is no version for Mac, phones, consoles or Bedrock Edition. There is no installer for Linux, but people who can program can build it from the code.
- A Microsoft account that owns Minecraft: Java Edition. Arete is free, Minecraft itself is not. A cracked account does not work: a Microsoft account is needed first.

# Installing and updating
- Download: only from the website or the GitHub releases. Never from anyone else.
- Windows shows a warning, because the installer has no paid signature yet and Windows does not know who made it. In that blue window: More info, then Run anyway.
- The first start asks where to keep the data, to sign in, which extra mods you want, and how it should look. It can copy your worlds, settings, screenshots and servers from the normal Minecraft folder. Mods, resource packs and shaders from there are not copied.
- Each Minecraft version is downloaded the first time you press Play, so the first time takes longer. Java is installed by itself.
- Arete does not update itself yet. When there is a new version, it says so under the bell in the launcher. Download the new installer and run it. The mod list does update by itself.
- Moving the data to another disk: Settings > Launcher > Launcher folder. Removing Arete: like any other program, in Windows Settings > Apps.

# Signing in
- You sign in at Microsoft in your browser, so Arete never sees your password. You do that once.
- "Session expired" or "Signed out": go to Settings > Accounts and sign in again.
- No page in the browser: press Open in browser again, or copy the code from the window and type it on the Microsoft page.
- It has to be the account that bought Minecraft: Java Edition.
- Never share your password or a sign-in code with anyone, also not with someone who says they are from the team.

# Versions and mods
- Ready to play: 1.8.9, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3 and 26.4.1. All use Fabric, except 1.8.9, which uses Ornithe with its own performance mods (Pylon, Argentum, Cera, Sarcio, Exploint).
- You can also make your own version (instance) with another Minecraft version, or a modpack.
- On for everyone: Arete UI, Sodium, Sodium Extra, Lithium, FerriteCore, ImmediatelyFast, Entity Culling, ModernFix, C2ME, ScalableLux, Cull Fewer Leaves, Particle Core, Ixeris and Mod Menu.
- Off until you turn them on: Iris (shaders). HUD: AppleSkin, armor HUD, mount HUD, status effect bars. Looks: 3D Skin Layers, LambDynamicLights, Continuity, Entity Texture Features, Entity Model Features. Tools: Zoomify, Resourcify, Simple Voice Chat, Shulker Box Tooltip, Jade.
- More mods, textures, shaders, data packs and modpacks: search Modrinth inside the launcher and install with one click. CurseForge search needs your own CurseForge API key in Settings. You can also drag files onto the window. Modpacks: .mrpack from Modrinth and .zip from CurseForge.
- Your own mods come first: if one of ours can't run next to yours, ours stays out.
- Importing from Prism Launcher, MultiMC, PolyMC or the Modrinth App: make a new instance and choose import. Accounts are not imported.
- Sharing your setup: open the version > Instance settings > Save as a file, and a friend imports that file. Worlds are not in it.
- OptiFine is not in Arete. Sodium and Iris do that work on the Fabric versions.

# Shaders
- Turn on Iris for your version, add a shader from the Shaders tab, start the game and choose it in Options > Video Settings > Shader Packs. Shaders cost a lot of FPS.

# In the game
- The Arete title screen, loading screen and pause menu are there in Minecraft 26.1.2, 26.2, 26.3 and 26.4.1. Older versions keep Minecraft's own menus.
- The Mods screen: press Right Shift in the game, or Mods on the title screen. There you turn mods and parts of Arete on and off, and change their settings. Most mods change after a restart of the game.
- Things on your screen, each on or off: FPS, ping, clicks (CPS), day and time, coordinates and keys. "Move on screen" lets you drag them where you want, and each has its own size, background and color.
- Every part of the Arete look can be turned off there. Then Minecraft's own screen comes back.
- Arete's own screens are always in English. Minecraft keeps the language that you chose.
- A friends list, parties and voice chat are not in Arete now. There is no date for them.

# Low FPS
- Close other programs, turn the shaders off, and lower the render distance in Video Settings.
- The performance mods are on by default. On a laptop: use the charger, and choose the fast graphics card in Settings > Minecraft > GPU.
- Memory: Settings > Minecraft > Memory. The normal amount is fine for most people, and more is not always faster.
- Nobody can promise an amount of FPS: it depends on your PC.

# Crashes and problems
- After a crash Arete shows a window with the mods that may be the cause. Turn those off or update them first.
- Not sure which mod it is: open the version > Instance settings > Mod diagnostics. It turns your mods off in halves over a few starts, and puts them back when it is done.
- Missing or broken game files: open the version > Instance settings > Verify files. It downloads what is wrong again.
- Start over: open the version > Instance settings > Reset instance. Worlds are kept.
- Two versions share one game folder, so only one of those can run at a time, unless one gets its own folder in its settings.
- "This folder is synced by OneDrive": choose a folder outside OneDrive, because OneDrive can lock the files.
- Logs: open your version and go to Logs. "Upload" puts a log on mclo.gs, where anyone with the link can read it. A log helps the team the most.
- Screenshots: press F2 in the game. They are under the version, at Screenshots.

# Settings
- Style (Arete, Minecraft or your own colors), dark or light theme, accent color and animations: Settings > Appearance.
- What the window does while you play or when you close it: Settings > Launcher.
- Memory, resolution, fullscreen and the graphics card: Settings > Minecraft.

# Safety
- No ads, no tracking and no crash reports are sent. All the code is on GitHub, so anyone can check.

# This server
- #ask-arete: ask the AI helper. #help: a private ticket with a person of the team. #bug-reports: report something that is broken, with a button. #ideas: share an idea with a button, and vote for the ideas of others.
- #announcements: news. #releases: new versions. #sneak-peeks: pictures of what is being made. #pings: choose what you get a ping for: releases, news, and each app that you follow. #is-it-safe: about your account and the code. #rules: the rules.
- Minecraft has #mc-chat, #mc-news, #mc-mods, #mc-texture-packs, #mc-pvp, #mc-servers and #mc-fps. Roblox has #rblx-news, #rblx-sneak-peeks, #rblx-releases, #rblx-chat, #rblx-games and #rblx-fps. Spotify has its own channels too, marked SOON.
- The command /download gives the newest version of Arete Client.
- Role Shakespeare, for people with good ideas: wear the server tag ART for a full day, then press Apply in #ideas. The team decides.
- Never type in #dont-type-here: it is a trap for spam bots, and it mutes you. Was it a mistake? Press the button in the DM of the bot.
`.trim();
