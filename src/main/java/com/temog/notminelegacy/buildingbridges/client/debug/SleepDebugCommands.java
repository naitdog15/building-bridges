package com.temog.notminelegacy.buildingbridges.client.debug;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IElephantBridge;
import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IRhinocerosBridge;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Optional;

/**
 * Debug commands for any mob with a sleep cycle we can drive.
 *
 * <pre>
 *   /sleep  — force the mob you're looking at into its sleeping stage right now
 *   /wake   — cancel that and wake it
 * </pre>
 *
 * <p>Works on AM's Rhinoceros (our {@link IRhinocerosBridge}), AM's Elephant (our
 * {@link IElephantBridge}), and every Naturalist {@code SleepingAnimal} (Bear, Lion, Snake).
 * Because those sleep cycles are time-gated
 * (a rhino/lion naps at midday, a bear on its own schedule), {@code /sleep} can't just flip
 * the flag — the natural goal would immediately un-set it. Instead it stamps a
 * <b>forced-sleep deadline</b> ({@link #FORCE_SLEEP_KEY}) into the entity's persistent data;
 * both our rhino sleep goal and {@code NaturalistSleepGoalForceMixin} honour that deadline and
 * hold the mob asleep regardless of time-of-day until it expires (or {@code /wake} clears it).
 * The rhino stays a light sleeper even when forced — a nearby sound still wakes it.
 *
 * <p>The Naturalist half is isolated behind {@link NaturalistSleepDebug} and only touched when
 * {@code naturalist} is loaded, so the command still works (rhino-only) without it.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SleepDebugCommands {

    /** Persistent-NBT key holding the game-time tick until which a forced (command) sleep holds. */
    public static final String FORCE_SLEEP_KEY = "BB_ForceSleepUntil";

    /**
     * Persistent-NBT key holding the game-time tick until which a forced <i>wake</i> holds — this
     * keeps {@code /wake} working even during the mob's natural sleep window (otherwise the cycle
     * would just re-sleep it or leave the goal running with the flag cleared). Takes priority over
     * {@link #FORCE_SLEEP_KEY}.
     */
    public static final String FORCE_WAKE_KEY = "BB_ForceWakeUntil";

    /** How long a {@code /sleep} nap is forced (ticks) before the natural cycle resumes; {@code /wake} clears it early. */
    private static final long FORCE_SLEEP_DURATION = 24000L;

    /** How long {@code /wake} keeps the mob awake before its natural cycle resumes. */
    private static final long FORCE_WAKE_DURATION = 600L;

    private static final double REACH = 10.0;
    private static final String NATURALIST_MODID = "naturalist";

    private SleepDebugCommands() {}

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("sleep")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> toggleLookedAt(ctx.getSource(), true)));

        event.getDispatcher().register(
                Commands.literal("wake")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> toggleLookedAt(ctx.getSource(), false)));
    }

    private static int toggleLookedAt(CommandSourceStack source, boolean sleep) throws CommandSyntaxException {
        Player player = source.getPlayerOrException();
        LivingEntity mob = findLookedAtLiving(player);
        if (mob == null) {
            source.sendFailure(Component.literal("Not looking at a mob (within " + (int) REACH + " blocks)."));
            return 0;
        }

        boolean handled = false;
        if (mob instanceof IRhinocerosBridge rhino) {
            applyForce(mob, sleep);
            rhino.buildingbridges$setSleeping(sleep);
            handled = true;
        } else if (mob instanceof IElephantBridge elephant) {
            applyForce(mob, sleep);
            elephant.buildingbridges$setSleeping(sleep);
            handled = true;
        } else if (ModList.get().isLoaded(NATURALIST_MODID) && NaturalistSleepDebug.isSleeper(mob)) {
            applyForce(mob, sleep);
            NaturalistSleepDebug.setSleeping(mob, sleep);
            handled = true;
        }

        if (!handled) {
            source.sendFailure(Component.literal(
                    mob.getName().getString() + " has no sleep cycle to control."));
            return 0;
        }

        final String verb = sleep ? "put to sleep" : "woken";
        source.sendSuccess(() -> Component.literal(
                mob.getName().getString() + " #" + mob.getId() + " " + verb + "."), false);
        return Command.SINGLE_SUCCESS;
    }

    /** Stamp the forced-sleep / forced-wake deadline (mutually exclusive) in the entity's persistent data. */
    private static void applyForce(LivingEntity mob, boolean sleep) {
        long now = mob.level().getGameTime();
        if (sleep) {
            mob.getPersistentData().putLong(FORCE_SLEEP_KEY, now + FORCE_SLEEP_DURATION);
            mob.getPersistentData().remove(FORCE_WAKE_KEY);
        } else {
            mob.getPersistentData().putLong(FORCE_WAKE_KEY, now + FORCE_WAKE_DURATION);
            mob.getPersistentData().remove(FORCE_SLEEP_KEY);
        }
    }

    /** The living entity the player is looking at within {@link #REACH} blocks, nearest first, or null. */
    private static LivingEntity findLookedAtLiving(Player player) {
        Vec3 eye   = player.getEyePosition();
        Vec3 look  = player.getViewVector(1.0F);
        Vec3 reach = eye.add(look.scale(REACH));
        AABB search = player.getBoundingBox().expandTowards(look.scale(REACH)).inflate(1.0);
        List<Entity> candidates = player.level().getEntities(player, search,
                e -> e instanceof LivingEntity && e != player);
        LivingEntity best = null;
        double closest = Double.MAX_VALUE;
        for (Entity e : candidates) {
            Optional<Vec3> hit = e.getBoundingBox().inflate(0.3).clip(eye, reach);
            if (hit.isPresent()) {
                double dist = eye.distanceToSqr(hit.get());
                if (dist < closest) {
                    closest = dist;
                    best = (LivingEntity) e;
                }
            }
        }
        return best;
    }
}
