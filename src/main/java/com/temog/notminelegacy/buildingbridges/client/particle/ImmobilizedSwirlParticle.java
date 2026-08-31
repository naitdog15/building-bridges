package com.temog.notminelegacy.buildingbridges.client.particle;

import com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;

import javax.annotation.Nullable;

/**
 * Ambient Immobilized swirl — the Particle-Effects-styled stand-in for vanilla's generic
 * per-effect swirl ({@link net.minecraft.client.particle.SpellParticle}) on entities affected by
 * {@code mixedblessings:immobilized}. Vanilla's own swirl for that effect is suppressed
 * separately by {@code ImmobilizedEffectVisibilityMixin}.
 *
 * <p>All shared motion/size/lifetime/sprite-animation behaviour lives in
 * {@link EffectSwirlParticle} (see its class javadoc, and {@link BlightSwirlParticle} for the
 * sibling {@code remnantstars:blight} instance of this same family). This class supplies only
 * Immobilized's own notional colour and its own base/enhanced {@link SpriteSet} bookkeeping.
 * Emitted server-side by this module's own {@code events.ImmobilizedParticleEvents}.
 *
 * <p><b>The colour channels.</b> We have no colour to encode — our sprites carry their colour
 * baked in — so this class substitutes Immobilized's own effect colour, {@code 0x1a0a2e}
 * (r=0.102, g=0.039, b=0.180), as the notional colour passed to {@link EffectSwirlParticle},
 * exactly the same technique {@link BlightSwirlParticle} uses for its own warm-white. Because red
 * and blue are both non-zero here too, the horizontal damping branch correctly does <i>not</i>
 * apply, giving the same loose cloud around the body rather than collapsing into a narrow
 * vertical column.
 */
public class ImmobilizedSwirlParticle extends EffectSwirlParticle {

    /** Immobilized's established effect colour, 0x1a0a2e, as vanilla's r/g/b "speed" channels. */
    private static final double IMMOBILIZED_R = 0.102D;
    private static final double IMMOBILIZED_G = 0.039D;
    private static final double IMMOBILIZED_B = 0.180D;

    protected ImmobilizedSwirlParticle(ClientLevel level, double x, double y, double z, SpriteSet sprites) {
        super(level, x, y, z, sprites, IMMOBILIZED_R, IMMOBILIZED_G, IMMOBILIZED_B);
    }

    /**
     * Sprite set for the {@code immobilized_enhanced} texture-variant carrier type (see
     * {@link com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesParticles#IMMOBILIZED_ENHANCED}),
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
            if (enhancedSprites != null && ParticleEffectsBridge.isEnhancementActive("immobilized")) {
                chosen = enhancedSprites;
            }
            // xSpeed/ySpeed/zSpeed are ignored on purpose: vanilla uses those channels to carry the
            // effect colour, and our colour is baked into the sprite (see the class javadoc).
            return new ImmobilizedSwirlParticle(level, x, y, z, chosen);
        }
    }
}
