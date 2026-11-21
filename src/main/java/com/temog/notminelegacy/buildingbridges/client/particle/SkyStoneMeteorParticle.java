package com.temog.notminelegacy.buildingbridges.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * One class for the five Sky Stone meteor particles (flame, smoke, flash, spark, burst). Each is a small
 * billboard that steps through its four sprite frames over its lifetime and fades out at the end.
 * The kind only changes size, lifetime, drift, gravity and whether the particle glows at full brightness.
 * Sent by Oh No, More Meteors! when it shows a Sky Stone meteor (see MeteorsSkyStoneLook).
 */
public class SkyStoneMeteorParticle extends TextureSheetParticle {

    /** Per-kind tuning. Plain numbers so the art can be swapped without touching code. */
    public enum Kind {
        //          size  life  gravity  drag   fullbright
        FLAME(0.30f, 14, -0.01f, 0.90f, true),
        SMOKE(0.45f, 34, -0.004f, 0.94f, false),
        FLASH(1.60f, 8, 0.0f, 0.80f, true),
        SPARK(0.16f, 18, 0.03f, 0.92f, true),
        BURST(0.70f, 16, 0.0f, 0.86f, true);

        final float size;
        final int life;
        final float gravity;
        final float drag;
        final boolean fullBright;

        Kind(float size, int life, float gravity, float drag, boolean fullBright) {
            this.size = size;
            this.life = life;
            this.gravity = gravity;
            this.drag = drag;
            this.fullBright = fullBright;
        }
    }

    private final SpriteSet sprites;
    private final Kind kind;

    protected SkyStoneMeteorParticle(ClientLevel level, double x, double y, double z,
                                     double dx, double dy, double dz, SpriteSet sprites, Kind kind) {
        super(level, x, y, z);
        this.sprites = sprites;
        this.kind = kind;
        if (kind == Kind.FLASH) {
            // Oh No, More Meteors! sends the head flash like its own flash: the x speed argument carries the meteor's
            // flash scale and the flash itself does not move. The quad is the scale itself, as in ONMM's VariantFlashParticle.
            float scale = Mth.clamp((float) dx, 0.01f, 50.0f);
            this.xd = 0.0;
            this.yd = 0.0;
            this.zd = 0.0;
            this.quadSize = scale;
            this.lifetime = kind.life;
        } else {
            this.xd = dx + (this.random.nextDouble() - 0.5) * 0.02;
            this.yd = dy + (this.random.nextDouble() - 0.5) * 0.02;
            this.zd = dz + (this.random.nextDouble() - 0.5) * 0.02;
            this.quadSize = kind.size * (0.85f + this.random.nextFloat() * 0.3f);
            this.lifetime = kind.life + this.random.nextInt(Math.max(1, kind.life / 4));
        }
        this.gravity = kind.gravity;
        this.hasPhysics = false;
        this.setSpriteFromAge(sprites);
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.removed) {
            this.setSpriteFromAge(this.sprites);
            this.xd *= kind.drag;
            this.yd *= kind.drag;
            this.zd *= kind.drag;
            // Fade over the last third of the life.
            float t = (float) this.age / (float) this.lifetime;
            this.alpha = t < 0.66f ? 1.0f : Mth.clamp(1.0f - (t - 0.66f) / 0.34f, 0.0f, 1.0f);
        }
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return kind.fullBright ? 0xF000F0 : super.getLightColor(partialTick);
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;
        private final Kind kind;

        public Provider(SpriteSet sprites, Kind kind) {
            this.sprites = sprites;
            this.kind = kind;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            return new SkyStoneMeteorParticle(level, x, y, z, dx, dy, dz, sprites, kind);
        }
    }
}
