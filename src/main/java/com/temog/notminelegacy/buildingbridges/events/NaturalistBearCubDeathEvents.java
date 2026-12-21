package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Cub-lifecycle events that drive wild bear temper:
 *
 *   Cub hurt (by LivingEntity) — nearby adult bears lock to Enraged (5, LOCKED). Natural
 *               damage (fall, fire, drowning — source entity is null) is ignored.
 *   Cub death  — nearby adult bears lock to Enraged regardless of cause. Overrides everything.
 *   Cub birth  — both parents rise to Protective (5, not locked). The 40-tick proximity scan
 *               in aiStep keeps them at 5 while the cub remains nearby, then drops to 4.
 *
 * Protective (5, not locked) vs Enraged (5, LOCKED):
 *   Protective = passive watchfulness when cubs are present (proximity-driven).
 *   Enraged    = active rage from a direct threat — locked for 3 in-game days, only clears
 *               once the timer expires AND no cubs remain in range.
 */
public final class NaturalistBearCubDeathEvents {

    private NaturalistBearCubDeathEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(NaturalistBearCubDeathEvents.class);
    }

    @SubscribeEvent
    public static void onCubHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof com.starfish_studios.naturalist.common.entity.Bear cub)) return;
        if (!cub.isBaby()) return;
        if (cub.level().isClientSide()) return;
        // Natural damage (fall, fire, drowning, etc.) has no responsible LivingEntity — ignore it.
        if (!(event.getSource().getEntity() instanceof LivingEntity)) return;

        cub.level().getEntitiesOfClass(
            com.starfish_studios.naturalist.common.entity.Bear.class,
            cub.getBoundingBox().inflate(24.0, 8.0, 24.0),
            bear -> !bear.isBaby() && bear != cub
        ).forEach(bear -> {
            if (bear instanceof IBearTameCompanion tame && tame.buildingbridges$participating()) {
                tame.buildingbridges$lockTemper();
            }
        });
    }

    @SubscribeEvent
    public static void onCubDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof com.starfish_studios.naturalist.common.entity.Bear cub)) return;
        if (!cub.isBaby()) return;
        if (cub.level().isClientSide()) return;

        cub.level().getEntitiesOfClass(
            com.starfish_studios.naturalist.common.entity.Bear.class,
            cub.getBoundingBox().inflate(24.0, 8.0, 24.0),
            bear -> !bear.isBaby() && bear != cub
        ).forEach(bear -> {
            if (bear instanceof IBearTameCompanion tame && tame.buildingbridges$participating()) {
                tame.buildingbridges$lockTemper();
            }
        });
    }

    @SubscribeEvent
    public static void onCubBirth(BabyEntitySpawnEvent event) {
        if (!(event.getChild() instanceof com.starfish_studios.naturalist.common.entity.Bear)) return;
        if (event.getParentA() == null || event.getParentA().level().isClientSide()) return;

        // Both parents rise to temper 5 (Protective) on birth of a cub.
        // Not locked — they can be calmed with honey once the cub moves away.
        if (event.getParentA() instanceof IBearTameCompanion tameA && tameA.buildingbridges$participating())
            tameA.buildingbridges$setCubProtective();
        if (event.getParentB() instanceof IBearTameCompanion tameB && tameB.buildingbridges$participating())
            tameB.buildingbridges$setCubProtective();
    }
}
