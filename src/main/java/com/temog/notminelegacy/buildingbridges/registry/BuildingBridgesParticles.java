package com.temog.notminelegacy.buildingbridges.registry;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlOptions;

import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Particle types owned by BuildingBridges. The fixed types serve the "Particle Effects" compat
 * bridge (see
 * {@link com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge});
 * the generated type provides the mod-agnostic per-effect particle pipeline. BuildingBridges owns
 * both because their purpose is to bridge status effects or artwork owned by other modules.
 *
 * <p>Mirrors {@code RemnantStarsParticles} / {@code MixedBlessingsParticles} exactly: a single
 * {@link DeferredRegister} of {@link ParticleType}, {@link SimpleParticleType}s registered as
 * {@link RegistryObject}s, and one {@link #register(IEventBus)} call from the module's main class.
 */
@SuppressWarnings("null")
public final class BuildingBridgesParticles {
    private BuildingBridgesParticles() {}

    public static final DeferredRegister<ParticleType<?>> PARTICLES =
            DeferredRegister.create(ForgeRegistries.PARTICLE_TYPES, BuildingBridges.MODID);

    /**
     * Ambient Blight swirl — the replacement for vanilla's generic per-effect swirl on entities
     * afflicted by {@code remnantstars:blight} (whose vanilla swirls are suppressed separately by
     * {@code BlightEffectVisibilityMixin}). Motion/size/lifetime are a faithful replication of
     * vanilla's {@link net.minecraft.client.particle.SpellParticle}; only the artwork differs.
     * Emitted server-side by {@code remnantstars}' {@code BlightParticleEvents}.
     */
    public static final RegistryObject<SimpleParticleType> BLIGHT_SWIRL = PARTICLES.register(
        "blight_swirl",
        () -> new SimpleParticleType(false)
    );

    /**
     * Pure texture-variant carrier for the Particle Effects bridge — the server NEVER sends this
     * type (the emitter always sends {@link #BLIGHT_SWIRL}). It exists solely so that its own
     * {@code registerSpriteSet} registration hands us a second {@link net.minecraft.client.particle.SpriteSet}
     * (built from {@code blight_swirl_enhanced.json}), which
     * {@code BlightSwirlParticle.Provider} substitutes in client-side when the enhancement is
     * active — keeping the choice of texture a per-client rendering decision instead of a server
     * broadcast decision. Same design as {@code RemnantStarsParticles.BLIGHT_BURST_ENHANCED}.
     */
    public static final RegistryObject<SimpleParticleType> BLIGHT_SWIRL_ENHANCED = PARTICLES.register(
        "blight_swirl_enhanced",
        () -> new SimpleParticleType(false)
    );

    /**
     * Ambient Immobilized swirl — the replacement for vanilla's generic per-effect swirl on
     * entities afflicted by {@code mixedblessings:immobilized} (whose vanilla swirls are
     * suppressed separately by {@code ImmobilizedEffectVisibilityMixin}). Motion/size/lifetime
     * are a faithful replication of vanilla's {@link net.minecraft.client.particle.SpellParticle},
     * exactly like {@link #BLIGHT_SWIRL}; only the artwork and notional colour differ. The effect
     * itself is owned by MixedBlessings, not BuildingBridges — this particle exists here because
     * BuildingBridges owns the "Particle Effects" cross-mod bridge (see
     * {@link com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge}).
     * Emitted server-side by this module's own {@code events.ImmobilizedParticleEvents}.
     */
    public static final RegistryObject<SimpleParticleType> IMMOBILIZED = PARTICLES.register(
        "immobilized",
        () -> new SimpleParticleType(false)
    );

    /**
     * Pure texture-variant carrier for the Particle Effects bridge — mirrors
     * {@link #BLIGHT_SWIRL_ENHANCED} exactly: the server never sends this type, it exists solely
     * so its own {@code registerSpriteSet} registration hands us a second
     * {@link net.minecraft.client.particle.SpriteSet} (built from
     * {@code immobilized_enhanced.json}), which {@code ImmobilizedSwirlParticle.Provider}
     * substitutes in client-side when the enhancement is active.
     */
    public static final RegistryObject<SimpleParticleType> IMMOBILIZED_ENHANCED = PARTICLES.register(
        "immobilized_enhanced",
        () -> new SimpleParticleType(false)
    );

    /**
     * Registry-id-addressed ambient swirl for every covered non-vanilla status effect. The custom
     * options carry the effect id, fallback tint and ambience; generated artwork itself remains
     * client-local and is resolved from the particle atlas at spawn time.
     */
    public static final RegistryObject<ParticleType<GeneratedSwirlOptions>> GENERATED_EFFECT_SWIRL =
            PARTICLES.register("generated_effect_swirl",
                    () -> new ParticleType<GeneratedSwirlOptions>(
                            false, GeneratedSwirlOptions.DESERIALIZER) {
                        @Override
                        public com.mojang.serialization.Codec<GeneratedSwirlOptions> codec() {
                            return GeneratedSwirlOptions.CODEC;
                        }
                    });

    /**
     * The Sky Stone (AE2) meteor look, shown by Oh No, More Meteors! through its foreign variant look hook
     * (see compat/meteors/MeteorsSkyStoneLook). Plain SimpleParticleTypes; the client providers are in
     * BuildingBridgesClientEvents, the frames are sky_stone_&lt;kind&gt;_0..3 under textures/particle.
     */
    public static final RegistryObject<SimpleParticleType> SKY_STONE_FLAME = PARTICLES.register(
        "sky_stone_flame", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> SKY_STONE_SMOKE = PARTICLES.register(
        "sky_stone_smoke", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> SKY_STONE_FLASH = PARTICLES.register(
        "sky_stone_flash", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> SKY_STONE_SPARK = PARTICLES.register(
        "sky_stone_spark", () -> new SimpleParticleType(false));
    public static final RegistryObject<SimpleParticleType> SKY_STONE_BURST = PARTICLES.register(
        "sky_stone_burst", () -> new SimpleParticleType(false));

    public static void register(IEventBus bus) {
        PARTICLES.register(bus);
    }
}
