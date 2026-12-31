package io.github.rhenoboy.arete.ui.wear;

import io.github.rhenoboy.arete.ui.AreteUi;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;

/** What you wear yourself and which emote you do. */
public final class Mine {
    private static boolean loaded;
    private static boolean busy;
    /** How you looked before the emote, to go back to. */
    private static CameraType camera;
    private static int hurt;

    private Mine() {
    }

    public static Wear wear() {
        Wear wear = Wear.of(Minecraft.getInstance().getUser().getProfileId());
        if (!loaded) {
            loaded = true;
            for (String id : AreteUi.SETTINGS.wears) {
                Piece piece = Piece.of(id);
                if (piece != null) {
                    wear.put(piece);
                }
            }
        }
        return wear;
    }

    /** Puts a piece on, or takes it off when you wear it. */
    public static void flip(Piece piece) {
        Wear wear = wear();
        if (wear.in(piece.slot) == piece) {
            wear.takeOff(piece.slot);
        } else {
            wear.put(piece);
        }
        save();
    }

    /** Puts a whole pack on and nothing else, or takes it off when you wear all of it. */
    public static void flip(Pack pack) {
        boolean on = pack.isOn();
        wear().clear();
        if (!on) {
            pack.pieces.forEach(wear()::put);
        }
        save();
    }

    public static void takeOff() {
        wear().clear();
        save();
    }

    private static void save() {
        AreteUi.SETTINGS.wears.clear();
        wear().pieces().values().forEach(piece -> AreteUi.SETTINGS.wears.add(piece.id()));
        AreteUi.SETTINGS.save();
    }

    public static void emote(Emote emote) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        wear().emote(emote);
        if (!busy) {
            camera = mc.options.getCameraType();
            if (camera.isFirstPerson()) {
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
        }
        busy = true;
        hurt = mc.player.hurtTime;
    }

    /** Stops the emote as soon as you do something else. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Wear wear = wear();
        Share.tick();
        if (!busy) {
            return;
        }
        var player = mc.player;
        if (player != null && wear.moves()) {
            var keys = mc.options;
            boolean moves = keys.keyUp.isDown() || keys.keyDown.isDown() || keys.keyLeft.isDown() || keys.keyRight.isDown()
                || keys.keyJump.isDown() || keys.keyShift.isDown() || keys.keyAttack.isDown() || keys.keyUse.isDown();
            if (!moves && player.hurtTime <= hurt && player.isAlive()) {
                hurt = player.hurtTime;
                return;
            }
            wear.stop();
        }
        busy = false;
        // Not when you chose another view in the meantime
        if (camera.isFirstPerson() && mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT) {
            mc.options.setCameraType(camera);
        }
    }
}
