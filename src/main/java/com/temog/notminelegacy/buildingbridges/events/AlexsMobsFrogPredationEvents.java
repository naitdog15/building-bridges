package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SwitchedGoal;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.FrogFlyHuntGoal;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Wires {@link FrogFlyHuntGoal} onto every vanilla {@link Frog} the moment it joins a level.
 * See that goal's javadoc (and {@code data/buildingbridges/ecosystem/frog.json}'s {@code doc}
 * block) for why a supplemental goalSelector entry is needed on top of the native Brain
 * tongue-attack. Registered only from {@code BuildingBridges}'s {@code alexsmobs}-loaded block —
 * the goal itself no-ops harmlessly without it (frog.json's air_prey resolves empty), but there's
 * no reason to pay the per-join instanceof check when AM isn't installed.
 */
public final class AlexsMobsFrogPredationEvents {

    private AlexsMobsFrogPredationEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(AlexsMobsFrogPredationEvents.class);
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof Frog frog)) return;

        // Guard against double-registration (e.g. dimension travel).
        if (frog.goalSelector.getAvailableGoals().stream()
                .anyMatch(g -> SwitchedGoal.unwrap(g.getGoal()) instanceof FrogFlyHuntGoal)) return;

        frog.goalSelector.addGoal(1, SwitchedGoal.on(AmNatPredationToggle::on, new FrogFlyHuntGoal(frog)));
    }
}
