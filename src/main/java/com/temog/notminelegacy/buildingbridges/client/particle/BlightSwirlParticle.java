package com.temog.notminelegacy.buildingbridges.client.particle;

import com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;

import javax.annotation.Nullable;

/**
 * Ambient Blight swirl — a drop-in stand-in for vanilla's classic status-effect swirl
 * ({@link net.minecraft.client.particle.SpellParticle}), with Particle-Effects-style artwork
 * instead of vanilla's tinted blob.
 *
 * <p>All shared motion/size/lifetime/sprite-animation behaviour lives in
 * {@link EffectSwirlParticle} — see its class javadoc for the full rationale (why this isn't a
 * {@code SpellParticle} subclass, the colour-channel technique, and the frame-animation
 * divergence from Particle Effects' own convention). This class supplies only Blight's own
 * notional colour and its own base/enhanced {@link SpriteSet} bookkeeping.
 *
 * <p><b>The colour channels.</b> We have no colour to encode — our sprites carry their colour
 * baked in — so this class substitutes Blight's own established warm-white {@code 0xFFFFEB} as
 * the notional colour passed to {@link EffectSwirlParticle}. The resulting motion is bit-for-bit
 * what a vanilla swirl of that colour would do, and (because red and blue are non-zero) the
 * horizontal damping branch correctly does <i>not</i> apply, giving the familiar loose cloud
 * around the body rather than a narrow vertical column.
 */
public class BlightSwirlParticle extends EffectSwirlParticle {

    /** Blight's established screen-tint colour, 0xFFFFEB, as vanilla's r/g/b "speed" channels. */
    private static final double BLIGHT_R = 1.0D;
    private static final double BLIGHT_G = 1.0D;
    private static final double BLIGHT_B = 0.92D;

    protected BlightSwirlParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, sprites, BLIGHT_R, BLIGHT_G, BLIGHT_B);
    }

    /**
     * Sprite set for the {@code blight_swirl_enhanced} texture-variant carrier type (see
     * {@link com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesParticles#BLIGHT_SWIRL_ENHANCED}),
     * captured by its own {@code registerSpriteSet} call in
     * {@link com.temog.notminelegacy.buildingbridges.client.BuildingBridgesClientEvents#onRegisterParticleProviders}.
     * The server never sends that type, so this field is populated purely as a texture source for
     * {@link Provider#createParticle} to borrow from when the Particle Effects enhancement is
     * active. Left {@code null} (and silently ignored) until that registration runs, and forever
     * {@code null} if it somehow never does — a cosmetic feature must never crash.
     */
    @Nullable
    private static SpriteSet enhancedSprites;

    /** Called once from the enhanced type's own {@code registerSpriteSet} registration. */
    public static void setEnhancedSprites(@Nullable SpriteSet sprites) {
        enhancedSprites = sprites;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level,
                                        double x, double y, double z,
                                        double xSpeed, double ySpeed, double zSpeed) {
            SpriteSet chosen = this.sprites;
            if (enhancedSprites != null && ParticleEffectsBridge.isEnhancementActive("blight_swirl")) {
                chosen = enhancedSprites;
            }
            // xSpeed/ySpeed/zSpeed are ignored on purpose: vanilla uses those channels to carry the
            // effect colour, and our colour is baked into the sprite (see the class javadoc).
            return new BlightSwirlParticle(level, x, y, z, chosen);
        }
    }
}
