package com.temog.notminelegacy.buildingbridges.client.debug;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.client.VariantCombinerHelper;
import com.mojang.brigadier.Command;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Debug commands for testing the herd variant system.
 *
 * Commands:
 *   /herdtest convert   — Force the nearest cow/pig/chicken to shake and convert
 *   /herdtest speedup   — Enable fast timings (5s check, 20s threshold, 2 neighbors)
 *   /herdtest normal    — Restore production timings
 *   /herdtest status    — Show current mode and cache size
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HerdTestCommands {

    private HerdTestCommands() {}

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("herdtest")
                        .requires(src -> src.hasPermission(2)) // op-only
                        .then(Commands.literal("convert")
                                .executes(ctx -> {
                                    var player = ctx.getSource().getPlayerOrException();
                                    AABB box = player.getBoundingBox().inflate(16.0);
                                    List<Entity> nearby = player.level().getEntities(player, box,
                                            e -> e instanceof Cow || e instanceof Pig || e instanceof Chicken);
                                    if (nearby.isEmpty()) {
                                        ctx.getSource().sendFailure(
                                                Component.literal("No cow/pig/chicken within 16 blocks"));
                                        return 0;
                                    }
                                    Entity target = nearby.get(0);
                                    boolean ok = VariantCombinerHelper.forceConvert(target);
                                    if (ok) {
                                        ctx.getSource().sendSuccess(() ->
                                                Component.literal("Forced " + target.getType().toShortString()
                                                        + " #" + target.getId() + " to start converting (shaking)"),
                                                true);
                                    } else {
                                        ctx.getSource().sendFailure(
                                                Component.literal("Could not convert — entity may not be tracked yet"));
                                    }
                                    return Command.SINGLE_SUCCESS;
                                }))
                        .then(Commands.literal("speedup")
                                .executes(ctx -> {
                                    VariantCombinerHelper.enableDebugMode();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal("[HerdTest] Speedup ON — check=5s, threshold=10s, minMajority=2, chance=100%"),
                                            true);
                                    return Command.SINGLE_SUCCESS;
                                }))
                        .then(Commands.literal("normal")
                                .executes(ctx -> {
                                    VariantCombinerHelper.disableDebugMode();
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal("[HerdTest] Normal timings restored"),
                                            true);
                                    return Command.SINGLE_SUCCESS;
                                }))
                        .then(Commands.literal("status")
                                .executes(ctx -> {
                                    String mode = VariantCombinerHelper.isDebugMode() ? "SPEEDUP" : "NORMAL";
                                    ctx.getSource().sendSuccess(() ->
                                            Component.literal("[HerdTest] Mode: " + mode),
                                            false);
                                    return Command.SINGLE_SUCCESS;
                                }))
        );
    }
}
