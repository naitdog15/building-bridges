package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.MixedBlessingsEffectBridge;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesParticles;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Emits the ambient Immobilized swirl around any entity currently affected by
 * {@code mixedblessings:immobilized}, standing in for vanilla's generic per-effect swirl (which is
 * suppressed for this effect by {@code ImmobilizedEffectVisibilityMixin}, regardless of how the
 * {@link net.minecraft.world.effect.MobEffectInstance} was constructed).
 *
 * <p><b>Which particle.</b> The particle type and its client-side class both live in
 * BuildingBridges ({@code BuildingBridgesParticles.IMMOBILIZED} /
 * {@code buildingbridges.client.particle.ImmobilizedSwirlParticle}) — that module owns the
 * "Particle Effects" compat bridge, and this swirl exists specifically to be the
 * Particle-Effects-styled stand-in for MixedBlessings' Immobilized effect. This handler reaches
 * the effect purely through {@link MixedBlessingsEffectBridge#hasImmobilized(LivingEntity)} (a
 * registry-name lookup) — never a compile-time import of MixedBlessings — so it self-gates to a
 * no-op if MixedBlessings isn't installed, per this project's module ownership rule that
 * BuildingBridges must never hard-depend on MixedBlessings. Mirrors {@code remnantstars}'
 * {@code BlightParticleEvents} exactly, one effect-module-owner removed.
 *
 * <p><b>Cadence.</b> Identical to {@code BlightParticleEvents}, tuned to vanilla's own
 * effect-particle density in {@link LivingEntity#tickEffects()}: one particle every
 * {@link #PARTICLE_INTERVAL_TICKS} = 2 ticks (a mean of 0.5 particles/tick, matching vanilla's
 * {@code random.nextBoolean()} roll for a visible entity), dropping to one every
 * {@link #INVISIBLE_INTERVAL_TICKS} = 15 while the entity is invisible (matching vanilla's
 * {@code random.nextInt(15) == 0}). A deterministic gate instead of a coin flip keeps the packet
 * rate bounded and evenly paced rather than clustering.
 *
 * <p><b>Placement</b> is literally vanilla's: {@code getRandomX(0.5)}, {@code getRandomY()},
 * {@code getRandomZ(0.5)} — a uniform box hugging the entity's own bounding box, so the swirl
 * scales correctly from a small mob to a large one. Each particle is sent individually with zero
 * spread/speed so the server picks the position (vanilla's uniform distribution) rather than the
 * client applying a gaussian around a single centre point.
 *
 * <p>Kept server-side via {@link ServerLevel#sendParticles} (reaches every tracking client with no
 * custom networking), and the per-entity stagger is retained so a group of afflicted entities
 * doesn't pulse in unison.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ImmobilizedParticleEvents {

    private ImmobilizedParticleEvents() {}

    /** ~0.5 particles/tick — matches vanilla's {@code nextBoolean()} roll for a visible entity. */
    private static final int PARTICLE_INTERVAL_TICKS = 2;
    /** Matches vanilla's {@code nextInt(15) == 0} roll for an invisible entity. */
    private static final int INVISIBLE_INTERVAL_TICKS = 15;
    private static final int PARTICLE_COUNT = 1;
    /** Vanilla's own horizontal spread scale for ENTITY_EFFECT / AMBIENT_ENTITY_EFFECT. */
    private static final double SPREAD = 0.5;

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        Level level = entity.level();
        if (level.isClientSide) return;
        if (!MixedBlessingsEffectBridge.hasImmobilized(entity)) return;

        int interval = entity.isInvisible() ? INVISIBLE_INTERVAL_TICKS : PARTICLE_INTERVAL_TICKS;

        // Stagger per-entity via id so every afflicted entity doesn't emit on the same tick.
        if ((entity.tickCount + entity.getId()) % interval != 0) return;

        ((ServerLevel) level).sendParticles(BuildingBridgesParticles.IMMOBILIZED.get(),
                entity.getRandomX(SPREAD), entity.getRandomY(), entity.getRandomZ(SPREAD),
                PARTICLE_COUNT, 0.0, 0.0, 0.0, 0.0);
    }
}
