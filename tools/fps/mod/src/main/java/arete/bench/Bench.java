package arete.bench;

import com.google.gson.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.serialization.JsonOps;
import java.lang.management.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/** Flies the same way through the same world with other settings each time, and writes down how long every frame takes. */
public class Bench implements ClientModInitializer {
    static final class Plan {
        String out, world = "arete-bench";
        long seed = 20261227;
        double seconds = 8, warm = 2, speed = 20;
        int repeat = 2;
        List<String> scenes = List.of("turn", "mobs", "fly");
        List<Run> runs = new ArrayList<>();
        boolean quit = true, keep;
        /** Lines of options.txt for this start only: the file is put back when the game closes */
        Map<String, String> file = new LinkedHashMap<>();
    }

    static final class Run {
        String name;
        Map<String, JsonElement> options = new LinkedHashMap<>();
        /** Arete's own things on the screen: all on or all off. Left out: as the player has them */
        Boolean arete;
        /** Also writes down where the time goes. Such a run comes once, in the first round */
        boolean profile;
    }

    final Minecraft mc = Minecraft.getInstance();
    Plan plan;
    Path out, optionsFile;
    byte[] optionsBefore;
    final JsonObject result = new JsonObject();
    final JsonArray rows = new JsonArray();
    final Map<String, Object> standard = new HashMap<>();
    int ticks, stage, run, round, scene;
    long since, last, cpuLast;
    boolean measuring;
    long[] frames = new long[400_000], cpu = new long[400_000];
    int count, chunks;
    long steady, gcTime, gcCount, allocated;
    int ground = 100;
    jdk.jfr.Recording recording;
    static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

    @Override
    public void onInitializeClient() {
        String file = System.getProperty("arete.bench");
        if (file == null) return;
        try {
            plan = new Gson().fromJson(Files.readString(Path.of(file)), Plan.class);
            out = Path.of(plan.out);
            optionsFile = FabricLoader.getInstance().getGameDir().resolve("options.txt");
            optionsBefore = Files.exists(optionsFile) ? Files.readAllBytes(optionsFile) : null;
            if (optionsBefore != null && !plan.file.isEmpty()) {
                List<String> lines = new ArrayList<>(Files.readAllLines(optionsFile));
                plan.file.forEach((key, value) -> {
                    lines.removeIf(line -> line.startsWith(key + ":"));
                    lines.add(key + ":" + value);
                });
                Files.write(optionsFile, lines);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                if (optionsBefore != null) Files.write(optionsFile, optionsBefore);
            } catch (Exception e) {
                e.printStackTrace();
            }
        }));
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("arete-bench", "frame"), (graphics, delta) -> frame());
        ClientTickEvents.END_CLIENT_TICK.register(client -> tick());
    }

    void tick() {
        if (stage == 3) {
            stage = 4;
            mc.disconnectWithSavingScreen();
            if (!plan.keep) deleteWorld();
            if (plan.quit) mc.stop();
            return;
        }
        if (stage == 0 && mc.gui.overlay() == null && mc.gui.screen() != null && mc.level == null && ++ticks > 40) {
            stage = 1;
            describe();
            set("enableVsync", new JsonPrimitive(false));
            set("maxFps", new JsonPrimitive(260));
            set("inactivityFpsLimit", new JsonPrimitive("minimized"));
            mc.options.pauseOnLostFocus = false;
            deleteWorld();
            mc.createWorldOpenFlows().createFreshLevel(plan.world,
                    new LevelSettings(plan.world, GameType.SPECTATOR, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(plan.seed, true, false), WorldPresets::createNormalWorldDimensions, mc.gui.screen());
        }
        if (stage == 1 && mc.level != null && mc.player != null && mc.gui.screen() == null && mc.getSingleplayerServer() != null) {
            stage = 2;
            for (String c : List.of("gamerule advance_time false", "gamerule advance_weather false", "gamerule spawn_mobs false", "gamerule log_admin_commands false", "time set 3000", "weather clear", "tp @a 0 140 0 90 0",
                    "fill -20 199 -20 60 199 20 minecraft:stone")) command(c);
            begin("settle");
        }
    }

    void command(String text) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), text));
    }

    void begin(String what) {
        doing = what;
        since = steady = System.nanoTime();
        System.out.println("[arete-bench] " + what + " " + (plan.runs.isEmpty() ? "" : plan.runs.get(Math.min(run, plan.runs.size() - 1)).name) + " " + name(scene));
        chunks = -1;
        shown = 3;
    }

    String doing = "";
    double shown;
    boolean drawn;

    double at() {
        return (System.nanoTime() - since) / 1e9;
    }

    /** Called once for every frame that is drawn */
    void frame() {
        long now = System.nanoTime(), used = THREADS.getCurrentThreadCpuTime();
        if (stage != 2 || mc.player == null) return;
        if (measuring && count < frames.length) {
            frames[count] = now - last;
            cpu[count++] = used - cpuLast;
        }
        last = now;
        cpuLast = used;
        switch (doing) {
            case "settle" -> {
                place("fly".equals(name(scene)) ? 0 : at() * 0, true);
                int loaded = mc.level.getChunkSource().getLoadedChunksCount();
                boolean there = mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0) > 40 || ground != 100;
                if (!there || ground != 100 && loaded != chunks || !mc.levelRenderer.hasRenderedAllSections()) {
                    if (at() > shown) {
                        shown = at() + 3;
                        System.out.println("[arete-bench] waiting: chunks " + chunks + " to " + loaded + ", all drawn " + mc.levelRenderer.hasRenderedAllSections() + ", at " + round(at()) + " s");
                    }
                    chunks = loaded;
                    steady = now;
                }
                if (at() > plan.warm && (now - steady > 1.5e9 || at() > (round + run + scene == 0 ? 40 : 10) && there)) {
                    if (ground == 100) {
                        ground = mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, 0, 0);
                        mobs();
                        ground++;
                        begin(plan.scenes.contains("fly") ? "generate" : "settle");
                        if (doing.equals("generate")) start();
                    } else if (run == 0 && scene == 0 && round == 0 && standard.isEmpty()) {
                        applyRun();
                    } else {
                        begin("scene");
                        start();
                    }
                }
            }
            case "generate" -> {
                fly(at());
                if (at() > plan.seconds) {
                    stop("new land", "first");
                    applyRun();
                }
            }
            case "scene" -> {
                double t = at();
                place(t, false);
                if (t > plan.seconds) {
                    stop(name(scene), plan.runs.get(run).name);
                    next();
                }
            }
            default -> {
            }
        }
    }

    String name(int index) {
        return plan.scenes.get(Math.min(index, plan.scenes.size() - 1));
    }

    void place(double t, boolean waiting) {
        switch (name(scene)) {
            case "turn" -> look(0.5, ground + 14, 0.5, (float) (t / plan.seconds * 360), 12);
            case "mobs" -> look(-6, 206, 0.5, -90 + (float) Math.sin(t) * 12, 22);
            default -> fly(t);
        }
    }

    void fly(double t) {
        look(t * plan.speed, ground + 34, 0.5, -90, 18);
    }

    void look(double x, double y, double z, float yaw, float pitch) {
        LocalPlayer player = mc.player;
        player.setDeltaMovement(0, 0, 0);
        player.absSnapTo(x, y, z, yaw, pitch);
        player.setOldPosAndRot();
    }

    void mobs() {
        String[] kinds = {"cow", "sheep", "villager", "husk", "iron_golem", "creeper", "pig", "chicken", "horse", "wolf"};
        int n = 0;
        for (int x = 0; x < 30; x += 2)
            for (int z = -16; z <= 16; z += 4)
                command("summon minecraft:" + kinds[n++ % kinds.length] + " " + x + " 200 " + z + " {NoAI:1b,PersistenceRequired:1b,Silent:1b,Invulnerable:1b,Rotation:[90f,0f]}");
    }

    void start() {
        count = 0;
        gcTime = gc(true);
        gcCount = gc(false);
        allocated = allocated();
        last = System.nanoTime();
        cpuLast = THREADS.getCurrentThreadCpuTime();
        measuring = true;
        drawn = mc.levelRenderer.hasRenderedAllSections();
        if (!doing.equals("generate") && plan.runs.get(run).profile && recording == null) {
            recording = new jdk.jfr.Recording();
            recording.enable("jdk.ExecutionSample").withPeriod(java.time.Duration.ofMillis(10));
            recording.enable("jdk.NativeMethodSample").withPeriod(java.time.Duration.ofMillis(10));
            recording.start();
        }
    }

    static long gc(boolean time) {
        long sum = 0;
        for (GarbageCollectorMXBean b : ManagementFactory.getGarbageCollectorMXBeans())
            if (!b.getName().contains("Cycles") && !b.getName().contains("Concurrent")) sum += time ? b.getCollectionTime() : b.getCollectionCount();
        return sum;
    }

    static long allocated() {
        return THREADS instanceof com.sun.management.ThreadMXBean t ? t.getTotalThreadAllocatedBytes() : 0;
    }

    static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    void stop(String scene, String name) {
        measuring = false;
        double wall = at();
        long[] sorted = Arrays.copyOf(frames, count);
        Arrays.sort(sorted);
        long sum = Arrays.stream(sorted).sum(), busy = Arrays.stream(cpu, 0, count).sum();
        int worst = Math.max(1, count / 100);
        long slow = Arrays.stream(sorted, count - worst, count).sum();
        JsonObject row = new JsonObject();
        row.addProperty("run", name);
        row.addProperty("scene", scene);
        row.addProperty("round", round);
        row.addProperty("fps", round(count / (sum / 1e9)));
        row.addProperty("low1", round(worst / (slow / 1e9)));
        row.addProperty("p50ms", round(sorted[count / 2] / 1e6));
        row.addProperty("p99ms", round(sorted[Math.min(count - 1, count * 99 / 100)] / 1e6));
        row.addProperty("maxms", round(sorted[count - 1] / 1e6));
        row.addProperty("over50ms", Arrays.stream(sorted).filter(v -> v > 50e6).count());
        row.addProperty("cpuMsPerFrame", round(busy / 1e6 / count));
        row.addProperty("frames", count);
        row.addProperty("gcMs", gc(true) - gcTime);
        row.addProperty("gcs", gc(false) - gcCount);
        row.addProperty("allocMBs", round((allocated() - allocated) / 1e6 / wall));
        row.addProperty("heapMB", ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed() >> 20);
        row.addProperty("chunks", mc.level.getChunkSource().getLoadedChunksCount());
        row.addProperty("allDrawn", drawn);
        row.addProperty("size", mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight());
        rows.add(row);
        System.out.println("[arete-bench] " + row);
        save();
    }

    void next() {
        if (++scene >= plan.scenes.size()) {
            scene = 0;
            if (plan.runs.get(run).profile) profile();
            do {
                if (++run >= plan.runs.size()) {
                    run = 0;
                    if (++round >= plan.repeat) {
                        finish();
                        return;
                    }
                }
            } while (round > 0 && plan.runs.get(run).profile);
            applyRun();
            return;
        }
        begin("settle");
    }

    void applyRun() {
        if (standard.isEmpty()) standard.put("", "");
        for (var entry : new HashMap<>(standard).entrySet()) if (!entry.getKey().isEmpty()) option(entry.getKey()).set(entry.getValue());
        Run now = plan.runs.get(run);
        now.options.forEach((key, value) -> {
            standard.putIfAbsent(key, option(key).get());
            set(key, value);
        });
        if (now.arete != null) arete(now.arete);
        begin("settle");
    }

    /** Arete's own things on the screen, all on or all off */
    void arete(boolean on) {
        try {
            Class<?> part = Class.forName("io.github.rhenoboy.arete.ui.hud.HudPart");
            for (Object each : part.getEnumConstants()) {
                Object place = part.getMethod("place").invoke(each);
                place.getClass().getField("on").setBoolean(place, on);
            }
        } catch (ReflectiveOperationException e) {
            System.out.println("[arete-bench] " + e);
        }
    }

    static final Map<String, String> NAMES = Map.of("maxFps", "framerateLimit", "renderClouds", "cloudStatus", "ao", "ambientOcclusion", "entityDistance", "entityDistanceScaling");

    @SuppressWarnings("unchecked")
    OptionInstance<Object> option(String key) {
        try {
            return (OptionInstance<Object>) Options.class.getMethod(NAMES.getOrDefault(key, key)).invoke(mc.options);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    void set(String key, JsonElement value) {
        OptionInstance<Object> option = option(key);
        option.codec().parse(JsonOps.INSTANCE, value).ifSuccess(option::set).ifError(e -> System.out.println("[arete-bench] " + key + ": " + e.message()));
    }

    void describe() {
        var device = RenderSystem.getDevice().getDeviceInfo();
        result.addProperty("gpu", device.name());
        result.addProperty("driver", device.driverInfo());
        result.addProperty("backend", device.backendName());
        result.addProperty("java", System.getProperty("java.version") + " " + ManagementFactory.getRuntimeMXBean().getInputArguments().stream().filter(a -> a.startsWith("-X")).toList());
        result.addProperty("mods", FabricLoader.getInstance().getAllMods().size());
        result.addProperty("startSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000.0);
        JsonObject now = new JsonObject();
        for (String key : List.of("renderDistance", "simulationDistance", "graphicsPreset", "enableVsync", "maxFps", "ao", "biomeBlendRadius", "mipmapLevels", "renderClouds", "cloudRange", "entityShadows", "entityDistance", "particles", "cutoutLeaves", "improvedTransparency", "textureFiltering", "maxAnisotropyBit", "chunkSectionFadeInTime", "prioritizeChunkUpdates", "vignette", "weatherRadius", "menuBackgroundBlurriness", "guiScale", "fov", "fullscreen", "exclusiveFullscreen", "preferredGraphicsBackend"))
            now.addProperty(key, String.valueOf(option(key).get()));
        result.add("settings", now);
        result.add("rows", rows);
    }

    void save() {
        try {
            Files.writeString(out, new GsonBuilder().setPrettyPrinting().create().toJson(result));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    void finish() {
        stage = 3;
        result.addProperty("done", true);
        save();
    }

    void deleteWorld() {
        if (!mc.getLevelSource().levelExists(plan.world)) return;
        try (var access = mc.getLevelSource().createAccess(plan.world)) {
            access.deleteLevel();
        } catch (Exception e) {
            System.out.println("[arete-bench] " + e);
        }
    }

    /** Where the drawing thread spends its time */
    void profile() {
        recording.stop();
        try {
            Path file = out.resolveSibling(out.getFileName() + ".jfr");
            recording.dump(file);
            recording.close();
            Map<String, Integer> self = new HashMap<>(), within = new HashMap<>();
            int total = 0;
            for (var event : jdk.jfr.consumer.RecordingFile.readAllEvents(file)) {
                if (!event.hasField("sampledThread") || event.getStackTrace() == null) continue;
                var thread = event.getThread("sampledThread");
                if (thread == null || !"Render thread".equals(thread.getJavaName())) continue;
                total++;
                Set<String> seen = new HashSet<>();
                boolean first = true;
                for (var frame : event.getStackTrace().getFrames()) {
                    var method = frame.getMethod();
                    String type = method.getType().getName(), name = method.getName();
                    if (first) self.merge(type + "." + name, 1, Integer::sum);
                    first = false;
                    if (name.contains("$") && type.startsWith("net.minecraft")) seen.add("mixin " + name.replaceAll("^\\w+?\\$\\w+?\\$(\\w+)\\$.*", "$1"));
                    if (!type.startsWith("java") && !type.startsWith("jdk")) {
                        String[] parts = type.split("\\.");
                        seen.add(String.join(".", Arrays.copyOf(parts, Math.min(parts.length - 1, type.startsWith("net.minecraft") ? 5 : 4))));
                        if (type.startsWith("net.minecraft.client.renderer") || type.startsWith("net.minecraft.client.gui")) seen.add(type.substring(type.lastIndexOf('.') + 1) + "." + name);
                    }
                }
                seen.forEach(key -> within.merge(key, 1, Integer::sum));
            }
            result.addProperty("samples", total);
            result.add("self", top(self, total));
            result.add("within", top(within, total));
        } catch (Exception e) {
            result.addProperty("profileError", e.toString());
        }
    }

    static JsonObject top(Map<String, Integer> map, int total) {
        JsonObject json = new JsonObject();
        map.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(90).forEach(e -> json.addProperty(e.getKey(), round(e.getValue() * 100.0 / total)));
        return json;
    }
}
