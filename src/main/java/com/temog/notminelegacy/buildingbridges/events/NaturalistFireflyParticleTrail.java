package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.FireflyBridgeCompat;
import com.temog.notminelegacy.buildingbridges.config.FireflyConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Client-side particle trail: emits particular:firefly particles around
 * Naturalist firefly entities so the entity visually leaves a glow trail.
 * Mechanical placement of Glow Goop blocks lives in
 * {@link NaturalistFireflyGoopSeeder} on the server side.
 * Active only when both naturalist and particular are present.
 */
@Mod.EventBusSubscriber(
        modid = BuildingBridges.MODID,
        bus = Mod.EventBusSubscriber.Bus.FORGE,
        value = Dist.CLIENT
)
public final class NaturalistFireflyParticleTrail {

    private static final String NATURALIST_MODID = "naturalist";
    private static final String PARTICULAR_MODID = "particular";
    private static final ResourceLocation FIREFLY_ENTITY_ID =
            new ResourceLocation(NATURALIST_MODID, "firefly");
    private static final ResourceLocation PARTICULAR_FIREFLY_ID =
            new ResourceLocation(PARTICULAR_MODID, "firefly");

    private static Boolean active;
    private static EntityType<?> fireflyType;
    private static ParticleOptions trailParticle;
    private static boolean particleResolved;

    private NaturalistFireflyParticleTrail() {}

    public static boolean isActive() {
        if (active == null) {
            active = FireflyBridgeCompat.canUseFireflyTrails();
        }
        return active;
    }

    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!isActive() || !FireflyConfig.bridgeEnabledMirrored() || !FireflyConfig.TRAIL_ENABLED.get()) {
            return;
        }
        LivingEntity entity = event.getEntity();
        Level level = entity.level();
        if (!level.isClientSide) {
            return;
        }
        int interval = FireflyConfig.TRAIL_INTERVAL_TICKS.get();
        if (((entity.tickCount + entity.getId()) % interval) != 0) {
            return;
        }
        if (!isNaturalistFirefly(entity)) {
            return;
        }
        resolveParticle();
        if (trailParticle == null) {
            return;
        }
        var player = Minecraft.getInstance().player;
        if (player == null) {
            return;
        }
        double maxDistance = FireflyConfig.TRAIL_MAX_DISTANCE_BLOCKS.get();
        if (player.distanceToSqr(entity) > maxDistance * maxDistance) {
            return;
        }

        double x = entity.getX() + (level.random.nextDouble() - 0.5D) * 0.3D;
        double y = entity.getY() + 0.35D + level.random.nextDouble() * 0.2D;
        double z = entity.getZ() + (level.random.nextDouble() - 0.5D) * 0.3D;
        level.addParticle(trailParticle, x, y, z, 0.0D, -0.01D, 0.0D);
    }

    private static boolean isNaturalistFirefly(LivingEntity entity) {
        if (fireflyType == null) {
            // Forge trap: ENTITY_TYPES.getValue(unknownId) returns the registry default (minecraft:pig),
            // not null, so a null check alone is dead; containsKey gates ids from absent mods.
            fireflyType = ForgeRegistries.ENTITY_TYPES.containsKey(FIREFLY_ENTITY_ID)
                    ? ForgeRegistries.ENTITY_TYPES.getValue(FIREFLY_ENTITY_ID) : null;
        }
        return fireflyType != null && entity.getType() == fireflyType;
    }

    private static void resolveParticle() {
        if (particleResolved) {
            return;
        }
        particleResolved = true;
        ParticleType<?> type = ForgeRegistries.PARTICLE_TYPES.getValue(PARTICULAR_FIREFLY_ID);
        if (type instanceof SimpleParticleType simple) {
            trailParticle = simple;
        }
    }
}
