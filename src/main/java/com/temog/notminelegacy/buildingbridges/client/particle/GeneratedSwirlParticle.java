package com.temog.notminelegacy.buildingbridges.client.particle;

import com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlOptions;
import com.temog.notminelegacy.buildingbridges.effectswirl.client.GeneratedSwirlArtSpec;
import com.temog.notminelegacy.buildingbridges.effectswirl.client.GeneratedSwirlAssets;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * Per-effect ambient swirl backed by generated atlas frames, with the bundled grayscale swirl as
 * a runtime-tinted safety net.
 *
 * <p>The inherited motion receives the option color as vanilla-style notional RGB channels, but
 * generated artwork is already colored and remains untinted. If any generated frame is absent,
 * the complete fallback set is selected and the particle's raw render channels are set directly
 * because {@link EffectSwirlParticle#setColor(float, float, float)} intentionally remains a
 * no-op for the established baked-color subclasses.
 *
 * <p>Frames are looked up once per spawn, never cached across particles or reloads. Frame zero is
 * assigned in the constructor because rendering may occur before the first tick; subsequent
 * ticks loop the full sequence on the art spec's 16-tick cycle, independent of lifetime.
 */
public final class GeneratedSwirlParticle extends EffectSwirlParticle {
    private final TextureAtlasSprite[] frames;

    private GeneratedSwirlParticle(ClientLevel level, double x, double y, double z,
                                   GeneratedSwirlOptions options) {
        super(level, x, y, z,
                channel(options.color(), 16),
                channel(options.color(), 8),
                channel(options.color(), 0));

        GeneratedSwirlAssets.ResolvedFrames resolved =
                GeneratedSwirlAssets.resolveFrames(options.effectId());
        this.frames = resolved.frames();
        this.setSprite(this.frames[0]);

        if (resolved.fallback()) {
            this.rCol = (float) channel(options.color(), 16);
            this.gCol = (float) channel(options.color(), 8);
            this.bCol = (float) channel(options.color(), 0);
        }
        if (options.ambient()) {
            this.alpha = 0.15F;
        }
    }

    private static double channel(int color, int shift) {
        return (double) (color >> shift & 255) / 255.0D;
    }

    @Override
    public void tick() {
        super.tick();
        int frame = Math.floorMod(
                this.age * GeneratedSwirlArtSpec.FRAME_COUNT
                        / GeneratedSwirlArtSpec.CYCLE_TICKS,
                GeneratedSwirlArtSpec.FRAME_COUNT);
        this.setSprite(this.frames[frame]);
    }

    /**
     * Registered through {@code registerSpriteSet} so the particle engine binds the master JSON
     * during every reload. Its supplied {@code SpriteSet} is intentionally unused: generated
     * effect identity selects explicit atlas ids instead of positions in the master list.
     */
    public static final class Provider implements ParticleProvider<GeneratedSwirlOptions> {
        @Override
        public Particle createParticle(GeneratedSwirlOptions options, ClientLevel level,
                                       double x, double y, double z,
                                       double xSpeed, double ySpeed, double zSpeed) {
            return new GeneratedSwirlParticle(level, x, y, z, options);
        }
    }
}
