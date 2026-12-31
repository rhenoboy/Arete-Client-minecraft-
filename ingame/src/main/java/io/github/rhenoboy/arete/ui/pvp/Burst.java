package io.github.rhenoboy.arete.ui.pvp;

import io.github.rhenoboy.arete.ui.draw.Canvas;
import io.github.rhenoboy.arete.ui.draw.Look;
import io.github.rhenoboy.arete.ui.pvp.Pvp.Effect;
import java.util.Locale;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** The effects of a fight. The same flight is used in the world and on the cards. */
public enum Burst {
    HIT(24, 0.62f) {
        @Override
        Flight fly(Random random) {
            Vec3 way = way(random);
            double speed = 0.12 + 0.16 * random.nextDouble();
            return new Flight(way.scale(0.25), way.scale(speed).add(0, 0.03, 0), 8 + random.nextInt(6), 0.15f + 0.11f * random.nextFloat(), 0.35f, 0.86f);
        }

        @Override
        Effect first() {
            return new Effect(Shape.SPARKS, 1, 2, false).cut();
        }
    },
    CRIT(26, 0.9f) {
        @Override
        Flight fly(Random random) {
            Vec3 way = way(random);
            double speed = 0.2 + 0.2 * random.nextDouble();
            return new Flight(way.scale(0.2), new Vec3(way.x * speed, way.y * speed + 0.06, way.z * speed),
                10 + random.nextInt(8), 0.13f + 0.1f * random.nextFloat(), 0.5f, 0.84f);
        }

        @Override
        Effect first() {
            return new Effect(Shape.STARS, 3, 1, true).cut();
        }
    },
    KILL(60, 1.5f) {
        @Override
        Flight fly(Random random) {
            // A column that turns while it goes up
            double turn = random.nextDouble() * 2 * Math.PI, far = 0.35 + 0.25 * random.nextDouble();
            Vec3 at = new Vec3(Math.cos(turn) * far, -0.8 + 0.5 * random.nextDouble(), Math.sin(turn) * far);
            Vec3 speed = new Vec3(-Math.sin(turn) * 0.12 + at.x * 0.08, 0.08 + 0.2 * random.nextDouble(), Math.cos(turn) * 0.12 + at.z * 0.08);
            return new Flight(at, speed, 18 + random.nextInt(14), 0.1f + 0.1f * random.nextFloat(), -0.05f, 0.92f);
        }

        @Override
        Effect first() {
            return new Effect(Shape.SPARKS, 5, 4, true);
        }
    },
    TOTEM(80, 1.6f) {
        @Override
        Flight fly(Random random) {
            Vec3 way = way(random);
            double speed = 0.14 + 0.16 * random.nextDouble();
            return new Flight(way.scale(0.5), new Vec3(way.x * speed, Math.abs(way.y) * speed + 0.16, way.z * speed),
                24 + random.nextInt(18), 0.1f + 0.1f * random.nextFloat(), 0.45f, 0.91f);
        }

        @Override
        Effect first() {
            return new Effect(Shape.STARS, 1, 8, true);
        }
    },
    CRYSTAL(90, 4.5f) {
        @Override
        Flight fly(Random random) {
            // Two shells: a fast one, and a slow one that stays in the middle
            Vec3 way = way(random);
            double speed = random.nextInt(3) == 0 ? 0.15 + 0.1 * random.nextDouble() : 0.45 + 0.25 * random.nextDouble();
            return new Flight(way.scale(0.8), way.scale(speed), 12 + random.nextInt(12), 0.2f + 0.26f * random.nextFloat(), 0.15f, 0.84f);
        }

        @Override
        Effect first() {
            return new Effect(Shape.SHARDS, 4, 5, true);
        }
    };

    public enum Shape {
        SPARKS("spark"), SHARDS("shard"), STARS("star"), HEARTS("heart"), BUBBLES("bubble"), BOLTS("bolt"), PETALS("petal"), PIXELS("pixel");

        final String file;

        Shape(String file) {
            this.file = file;
        }
    }

    public enum Tone {
        OFF(null, 1), DING("entity.arrow.hit_player", 1.2f), CHIME("block.amethyst_block.chime", 1.3f),
        POP("block.bubble_column.bubble_pop", 1), GLASS("block.amethyst_cluster.break", 1.2f), WHOOSH("item.trident.return", 1.4f);

        private final SoundEvent sound;
        private final float pitch;

        Tone(String sound, float pitch) {
            this.sound = sound == null ? null : SoundEvent.createVariableRangeEvent(Identifier.withDefaultNamespace(sound));
            this.pitch = pitch;
        }
    }

    /** How one piece flies: from where, how fast in a tick, how many ticks, how big, how heavy and what is left of its speed. */
    record Flight(Vec3 from, Vec3 speed, int life, float size, float weight, float keeps) {
    }

    /** The middle of a crystal above the place of its explosion. */
    private static final double UP = 1;

    private final int pieces;
    /** How far the ring runs, in blocks. */
    final float reach;

    Burst(int pieces, float reach) {
        this.pieces = pieces;
        this.reach = reach;
    }

    abstract Flight fly(Random random);

    /** What it looks like before the player changes it. */
    abstract Effect first();

    public Effect mine() {
        return Pvp.get().effect(this);
    }

    /** Whether this one can have a cut of light. */
    public boolean cuts() {
        return this == HIT || this == CRIT;
    }

    public String card() {
        return "pvp_" + this.name().toLowerCase(Locale.ROOT);
    }

    /** How a cut lies: never flat, to the left or to the right. */
    private static float tilt(Random random) {
        float tilt = 0.45f + 0.5f * random.nextFloat();
        return random.nextBoolean() ? tilt : -tilt;
    }

    /** In any direction, evenly spread. */
    private static Vec3 way(Random random) {
        double turn = random.nextDouble() * 2 * Math.PI, up = random.nextDouble() * 2 - 1, flat = Math.sqrt(1 - up * up);
        return new Vec3(Math.cos(turn) * flat, up, Math.sin(turn) * flat);
    }

    static Identifier picture(String file, boolean whole) {
        return Identifier.fromNamespaceAndPath("arete", whole ? "textures/particle/" + file + ".png" : file);
    }

    private static Shape shape(Effect effect) {
        return Shape.values()[Math.clamp(effect.shape, 0, Shape.values().length - 1)];
    }

    /** On an entity: in the middle of it, and out of your own eyes. */
    public void on(Entity entity) {
        var mc = Minecraft.getInstance();
        boolean self = entity == mc.player && mc.options.getCameraType().isFirstPerson();
        Vec3 middle = entity.position().add(0, entity.getBbHeight() * 0.55, 0);
        if (this.cuts() && mc.player != null) {
            // On the side that you hit, or it would start inside the body
            Vec3 way = mc.player.getEyePosition().subtract(middle).multiply(1, 0, 1).normalize();
            middle = middle.add(way.scale(entity.getBbWidth() * 0.7));
        }
        this.at(middle, self ? 0.9f : 0);
    }

    public void at(Vec3 middle) {
        this.at(this == CRYSTAL ? middle.add(0, UP, 0) : middle, 0);
    }

    private void at(Vec3 middle, float free) {
        var mc = Minecraft.getInstance();
        Effect effect = this.mine();
        if (!effect.on || mc.level == null) {
            return;
        }
        // Minecraft's own setting for particles counts here too
        int count = Math.round(this.pieces * effect.amount) >> mc.options.particles().get().ordinal();
        var atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
        var sprite = atlas.getSprite(picture(shape(effect).file, false));
        Random random = new Random();
        for (int i = 0; i < count; i++) {
            Flight flight = this.fly(random);
            Vec3 from = flight.from.add(flight.speed.normalize().scale(free));
            mc.particleEngine.add(new Spark(mc.level, middle.add(from), flight, sprite, effect.colorOf(i), effect.size));
        }
        if (effect.slash && this.cuts()) {
            var cut = atlas.getSprite(picture("slash", false));
            float turn = tilt(random);
            for (int i = 0; i < (this == CRIT ? 2 : 1); i++) {
                mc.particleEngine.add(new Spark.Slash(mc.level, middle, cut, i == 0 ? effect.color() : effect.colorOf(1),
                    this.reach * 1.15f * effect.size, i == 0 ? turn : -turn, i == 0));
            }
        }
        if (effect.ring) {
            // The one of a crystal lies just above the ground, where the crystal stood
            Vec3 ring = this == CRYSTAL ? middle.add(0, 0.15 - UP, 0) : middle;
            mc.particleEngine.add(new Spark.Ring(mc.level, ring, atlas.getSprite(picture("ring", false)), effect.color(),
                (this.reach + free) * effect.size, this == CRYSTAL || free > 0));
        }
        this.sound(effect);
    }

    public void sound(Effect effect) {
        Tone tone = Tone.values()[Math.clamp(effect.tone, 0, Tone.values().length - 1)];
        if (tone.sound != null) {
            //#if 26.4
            var sound = net.minecraft.core.Holder.direct(tone.sound);
            //#else
            //$ var sound = tone.sound;
            //#endif
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, tone.pitch, 0.7f));
        }
    }

    /** Again and again on a flat screen. */
    public void preview(Canvas canvas, float x, float y, float zoom) {
        Effect effect = this.mine();
        // What flies up starts lower
        y += this == TOTEM ? 34 * zoom : 0;
        // Ticks between two times
        int loop = this == HIT ? 18 : this == CRIT ? 24 : 34;
        float now = (System.nanoTime() / 50_000_000L % (loop * 1000L)) + System.nanoTime() % 50_000_000L / 5e7f;
        // Not all cards at the same moment
        now += this.ordinal() * 7;
        float t = now % loop;
        Random random = new Random((long) (now / loop) * 31 + this.ordinal());
        float block = zoom * (this == CRYSTAL ? 26 : this == HIT || this == CRIT ? 44 : 32), count = Math.min(40, this.pieces * effect.amount);
        if (effect.ring && t < Spark.Ring.LIFE) {
            float part = t / Spark.Ring.LIFE, wide = this.reach * effect.size * block * Spark.Ring.grown(part) * (this == CRYSTAL ? 0.6f : 1);
            float high = this == CRYSTAL ? wide * 0.32f : wide;
            canvas.tinted(picture("ring", true), 128, x - wide, y - high, 2 * wide, 2 * high, Look.fade(effect.color(), 1 - part));
        }
        Identifier picture = picture(shape(effect).file, true);
        for (int i = 0; i < count; i++) {
            Flight flight = this.fly(random);
            if (t >= flight.life) {
                continue;
            }
            // The sum of a speed that gets smaller every tick
            float way = (1 - (float) Math.pow(flight.keeps, t)) / (1 - flight.keeps), part = t / flight.life;
            float atX = (float) (flight.from.x + flight.speed.x * way) * block;
            float atY = (float) (flight.from.y + flight.speed.y * way - 0.02 * flight.weight * t * way) * block;
            float size = 2 * flight.size * effect.size * Spark.shrunk(part) * Math.max(block, 34 * zoom);
            canvas.tinted(picture, 64, x + atX - size / 2, y - atY - size / 2, size, size, Spark.color(effect.colorOf(i), part));
        }
        if (effect.slash && this.cuts() && t < Spark.Slash.LIFE) {
            float part = t / Spark.Slash.LIFE, turn = tilt(random);
            for (int i = 0; i < (this == CRIT ? 2 : 1); i++) {
                float wide = 2 * this.reach * 1.15f * effect.size * block * Spark.Slash.grown(part);
                canvas.spun(picture("slash", true), 128, x, y, wide, -Spark.Slash.turn(i == 0 ? turn : -turn, i == 0, part),
                    Spark.color(effect.colorOf(i), part));
            }
        }
    }
}
