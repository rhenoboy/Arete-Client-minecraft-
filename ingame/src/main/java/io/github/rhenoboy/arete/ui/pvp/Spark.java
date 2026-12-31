package io.github.rhenoboy.arete.ui.pvp;

import io.github.rhenoboy.arete.ui.draw.Look;
import java.util.Optional;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.ParticleLimit;
import net.minecraft.world.phys.Vec3;

/** A small piece of an effect. It gives light, flies through blocks and costs next to nothing. */
class Spark extends SingleQuadParticle {
    /** All effects together. More would only cost frames. */
    private static final Optional<ParticleLimit> MOST = Optional.of(new ParticleLimit(1500));
    private static final int BRIGHT = 0xF000F0;

    protected final int ink;

    Spark(ClientLevel level, Vec3 at, Burst.Flight flight, TextureAtlasSprite sprite, int ink, float size) {
        super(level, at.x, at.y, at.z, sprite);
        this.ink = ink;
        this.hasPhysics = false;
        this.setParticleSpeed(flight.speed().x, flight.speed().y, flight.speed().z);
        this.lifetime = flight.life();
        this.quadSize = flight.size() * size;
        this.gravity = flight.weight();
        this.friction = flight.keeps();
        this.paint();
    }

    /** From 1 to 0: first slow, then fast. */
    static float shrunk(float part) {
        return 1 - part * part;
    }

    /** Almost white at the start, then its own color, and see-through at the end. */
    static int color(int ink, float part) {
        int color = part < 0.35f ? Look.mix(Look.mix(ink, 0xFFFFFFFF, 0.7f), ink, part / 0.35f) : ink;
        return Look.fade(color, Math.min(1, (1 - part) * 2.5f));
    }

    private float part(float delta) {
        return Math.min(1, (this.age + delta) / this.lifetime);
    }

    private void paint() {
        int color = this.colorNow(this.part(0));
        this.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f);
        this.setAlpha((color >>> 24) / 255f);
    }

    int colorNow(float part) {
        return color(this.ink, part);
    }

    float sizeNow(float part) {
        return shrunk(part);
    }

    @Override
    public void tick() {
        super.tick();
        this.paint();
    }

    @Override
    public float getQuadSize(float delta) {
        return this.quadSize * this.sizeNow(this.part(delta));
    }

    @Override
    protected int getLightCoords(float delta) {
        return BRIGHT;
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }

    @Override
    public Optional<ParticleLimit> getParticleLimit() {
        return MOST;
    }

    /** The ring that runs outwards, flat on the ground or towards you. */
    static final class Ring extends Spark {
        static final int LIFE = 11;
        private static final FacingCameraMode FLAT = (turn, camera, delta) -> turn.rotationX((float) (Math.PI / -2));
        private final boolean flat;

        Ring(ClientLevel level, Vec3 at, TextureAtlasSprite sprite, int ink, float reach, boolean flat) {
            super(level, at, new Burst.Flight(Vec3.ZERO, Vec3.ZERO, LIFE, reach, 0, 1), sprite, ink, 1);
            this.flat = flat;
        }

        /** From 0 to 1: first fast, then slow. */
        static float grown(float part) {
            float left = 1 - part;
            return 1 - left * left * left;
        }

        @Override
        int colorNow(float part) {
            return Look.fade(this.ink, 1 - part);
        }

        @Override
        float sizeNow(float part) {
            return grown(part);
        }

        @Override
        public FacingCameraMode getFacingCameraMode() {
            return this.flat ? FLAT : super.getFacingCameraMode();
        }
    }

    /** A cut of light that swings around the middle, towards you. */
    static final class Slash extends Spark {
        static final int LIFE = 7;
        private final float lies;
        private final boolean right;

        Slash(ClientLevel level, Vec3 at, TextureAtlasSprite sprite, int ink, float reach, float lies, boolean right) {
            super(level, at, new Burst.Flight(Vec3.ZERO, Vec3.ZERO, LIFE, reach, 0, 1), sprite, ink, 1);
            this.lies = lies;
            this.right = right;
            this.oRoll = this.roll = turn(lies, right, 0);
        }

        static float grown(float part) {
            return 0.8f + 0.35f * Ring.grown(part);
        }

        /** Most of the way at the start, like a real swing. */
        static float turn(float lies, boolean right, float part) {
            float way = 1.5f * Ring.grown(part) - 1;
            return lies + (right ? -way : way);
        }

        @Override
        float sizeNow(float part) {
            return grown(part);
        }

        @Override
        public void tick() {
            super.tick();
            this.oRoll = this.roll;
            this.roll = turn(this.lies, this.right, Math.min(1, (float) this.age / this.lifetime));
        }
    }
}
