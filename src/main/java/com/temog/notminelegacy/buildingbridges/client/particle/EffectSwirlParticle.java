package com.temog.notminelegacy.buildingbridges.client.particle;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;

/**
 * Shared motion/size/lifetime base for the "ambient status-effect swirl" particle family — the
 * Particle-Effects-styled stand-in for vanilla's generic per-effect coloured swirl
 * ({@link net.minecraft.client.particle.SpellParticle}). Extracted so
 * {@link BlightSwirlParticle} ({@code remnantstars:blight}) and
 * {@link ImmobilizedSwirlParticle} ({@code mixedblessings:immobilized}) don't duplicate the same
 * ~100-line, line-by-line vanilla-verified block of constants.
 *
 * <p><b>Why this is not a {@code SpellParticle} subclass.</b> {@code SpellParticle}'s constructor
 * is package-private ({@code net.minecraft.client.particle}), so it cannot be extended from this
 * package without an access transformer. Rather than widen a vanilla constructor for a purely
 * cosmetic feature, this class extends {@link TextureSheetParticle} (protected constructor) and
 * replicates {@code SpellParticle}'s constants verbatim — identical motion, identical size,
 * identical float length and speed:
 *
 * <pre>
 *   friction                     = 0.96F
 *   gravity                      = -0.1F      // negative -&gt; drifts UPWARD
 *   speedUpWhenYMotionIsBlocked  = true
 *   yd                          *= 0.2F
 *   xd, zd                      *= 0.1F       // only when both notionalR and notionalB are 0
 *   quadSize                    *= 0.75F      // scales SingleQuadParticle's 0.1..0.2 default
 *   lifetime                     = (int)(8.0 / (Math.random() * 0.8 + 0.2))   // ~8-40 ticks
 *   hasPhysics                   = false
 *   tick(): setAlpha(Mth.lerp(0.05F, alpha, 1.0F))
 *   getRenderType(): PARTICLE_SHEET_TRANSLUCENT
 * </pre>
 *
 * <p><b>The colour channels.</b> Vanilla encodes the effect's RGB colour in the {@code xSpeed}/
 * {@code ySpeed}/{@code zSpeed} arguments of its {@code ENTITY_EFFECT} spawn, and
 * {@code SpellParticle} then derives motion from them (the vertical launch comes from the green
 * channel; the horizontal {@code * 0.1F} damping only applies when red and blue are both exactly
 * zero). Subclasses have no colour to encode — their sprites carry colour baked in — so each
 * passes its own effect's established colour as the notional {@code r}/{@code g}/{@code b}
 * arguments below instead of zeros, which (as long as red or blue is non-zero) correctly avoids
 * the horizontal-damping branch and keeps the familiar loose cloud around the body rather than a
 * narrow vertical column. See each subclass's own javadoc for the specific colour and rationale.
 *
 * <p><b>Sprite handling</b> is a deliberate divergence from the Particle Effects mod's own
 * {@code TexturedParticle} convention (one random frame held for the particle's whole life). This
 * class instead plays through the frames over the particle's lifetime like a normal Minecraft
 * ambient particle: established subclasses seed the sprite via
 * {@link #setSpriteFromAge(SpriteSet)} and {@link #tick()} calls it again every tick (mirroring
 * vanilla {@code SpellParticle#tick()}), so the frame advances with age.
 * {@link GeneratedSwirlParticle} uses the additive sprite-less constructor and owns its explicit
 * atlas-frame animation instead. {@link #setColor} remains a no-op so the colours baked into the
 * PNG survive instead of being tinted.
 *
 * <p>One vanilla nicety is deliberately dropped: {@code SpellParticle.isCloseToScopingPlayer()},
 * which hides swirls while the local player is scoping through a spyglass. It has no bearing on
 * motion, size or lifetime, and reintroducing it would drag {@code Minecraft.getInstance()} into
 * a class that otherwise needs no client singleton at all.
 */
public abstract class EffectSwirlParticle extends TextureSheetParticle {

    /**
     * Shared unseeded source, mirroring {@code SpellParticle}'s own {@code private static final
     * RandomSource RANDOM} — the horizontal direction seed is drawn before {@code super(...)} runs,
     * so the inherited per-particle {@code this.random} is not available yet.
     */
    private static final RandomSource RANDOM = RandomSource.create();

    /**
     * The optional {@link SpriteSet} this particle animates through, mirroring
     * {@code SpellParticle}'s own {@code private final SpriteSet sprites} field. Established
     * subclasses always provide one; the generated particle resolves explicit atlas ids and
     * therefore leaves it null.
     */
    @Nullable
    private final SpriteSet sprites;

    /**
     * @param notionalR notional vanilla-style "effect colour" red channel (0..1) — see the class
     *                  javadoc; only affects whether the horizontal-damping branch fires, never
     *                  the actual rendered colour (the sprite's baked colour wins, via
     *                  {@link #setColor}).
     * @param notionalG notional green channel — becomes the vertical launch speed argument,
     *                  exactly like vanilla's {@code SpellParticle(level, x, y, z, xSpeed, ySpeed,
     *                  zSpeed)}.
     * @param notionalB notional blue channel.
     */
    protected EffectSwirlParticle(ClientLevel level, double x, double y, double z,
                                   @Nullable SpriteSet sprites,
                                   double notionalR, double notionalG, double notionalB) {
        // SpellParticle: super(level, x, y, z, 0.5D - RANDOM.nextDouble(), ySpeed, 0.5D - RANDOM.nextDouble())
        // where ySpeed is the effect colour's green channel.
        super(level, x, y, z, 0.5D - RANDOM.nextDouble(), notionalG, 0.5D - RANDOM.nextDouble());

        this.friction = 0.96F;
        this.gravity = -0.1F;
        this.speedUpWhenYMotionIsBlocked = true;
        this.yd *= 0.2F;

        // Vanilla only damps horizontal drift when the red and blue channels are both zero.
        if (notionalR == 0.0D && notionalB == 0.0D) {
            this.xd *= 0.1F;
            this.zd *= 0.1F;
        }

        this.quadSize *= 0.75F;
        this.lifetime = (int) (8.0D / (Math.random() * 0.8D + 0.2D));
        this.hasPhysics = false;

        // Which SpriteSet (base or enhanced) was chosen is decided once by the subclass's own
        // Provider.createParticle before this constructor runs; retain it so every subsequent
        // setSpriteFromAge call in tick() keeps animating through that same set for this
        // particle's whole life.
        this.sprites = sprites;
        if (sprites != null) {
            this.setSpriteFromAge(sprites);
        }
    }

    /**
     * Additive constructor for subclasses that resolve and animate explicit atlas sprites. The
     * motion/size/lifetime initialization is exactly the same as the established SpriteSet path;
     * only base-owned sprite selection is omitted.
     */
    protected EffectSwirlParticle(ClientLevel level, double x, double y, double z,
                                  double notionalR, double notionalG, double notionalB) {
        this(level, x, y, z, null, notionalR, notionalG, notionalB);
    }

    @Override
    public void tick() {
        super.tick();
        // SpellParticle: super.tick(); this.setSpriteFromAge(this.sprites); — advances the frame
        // with age instead of the Particle Effects convention of one fixed frame for life.
        if (this.sprites != null) {
            this.setSpriteFromAge(this.sprites);
        }
        // SpellParticle's gentle fade-in. Particle.alpha starts at 1.0F for a non-ambient effect,
        // so this is a no-op there too; kept so behaviour stays identical if alpha is ever lowered.
        this.setAlpha(Mth.lerp(0.05F, this.alpha, 1.0F));
    }

    /**
     * No-op — mirrors Particle Effects' {@code TexturedParticle}. Our sprites have their colour
     * baked in; letting anything tint them would wash the artwork out.
     */
    @Override
    public void setColor(float red, float green, float blue) {
        // intentionally empty
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
