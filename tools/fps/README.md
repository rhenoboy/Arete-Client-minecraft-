# Measuring FPS

`arete-fps.jar` is a small Fabric mod for Minecraft 26.3. It makes a test world, always with the same seed, and lets the
camera do the same things every time: look around, look at a lot of animals, and fly over the land. It writes down how long
every frame took. Without `-Darete.bench` it does nothing.

`measure.ps1` starts the game through Arete on Windows, once for every entry in `starts.json`. In one start it goes through
all `runs` of that entry, a few rounds, so a laptop that gets warm slows down all of them equally.

```powershell
powershell -File measure.ps1 -Mod C:\fps\arete-fps.jar -Starts C:\fps\starts.json
```

Close Minecraft first and leave the mouse and keyboard alone. It takes about 15 minutes. The player's `options.txt` is put
back and the test world is removed.

`starts-near.json` does the same with a render distance of 12, where the other settings matter more. It takes about 30
minutes, and needs `-MaxSeconds 1500`.

| In `starts.json` | What it does |
| --- | --- |
| `java` | More Java arguments for this start |
| `withoutMods` | Leaves out every mod except Fabric's own |
| `plan.file` | Lines of `options.txt` that only count when the game starts, such as `preferredGraphicsBackend` |
| `plan.runs[].options` | Video settings for one run |
| `plan.runs[].arete` | Arete's own things on the screen: all on or all off |
| `plan.runs[].profile` | Also writes down where the time goes |

In the results, `fps` is the average, `low1` the FPS of the slowest 1% of the frames, and `cpuMsPerFrame` how long the
processor worked on a frame. When that is much shorter than the frame, the graphics card is what holds the game back.

The mod is built with `gradle build` in `mod`.
