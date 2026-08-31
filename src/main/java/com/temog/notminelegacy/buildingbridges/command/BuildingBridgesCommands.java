package com.temog.notminelegacy.buildingbridges.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.starfish_studios.naturalist.common.entity.Bear;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.BearTemper;
import com.temog.notminelegacy.buildingbridges.compat.naturalist.IBearTameCompanion;
import com.temog.notminelegacy.buildingbridges.registry.BuildingBridgesBlocks;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * BuildingBridges debug/admin commands, registered under "/bb".
 *
 * Requires permission level 2 (operator).
 *
 * Commands:
 *   /bb bear temper <1-5>
 *       Points at the bear in your crosshair (up to 10 blocks) and sets its temper.
 *       Bypasses the grief lock — always produces a clean, unlocked temper state.
 *       Setting 5 = Protective (unlocked); Enraged (locked 5) is organic-only.
 *
 *   /bb bear glow [radius]
 *       Makes every bear within [radius] blocks (default 64) glow for 60 s — find lost bears.
 *
 *   /bb den glowbear
 *       Point at a bear den (within ~8 blocks of its buried marker, up to 64 blocks away).
 *       Glows the den's resident bear(s) for 60 s; if the den has no assigned resident,
 *       glows any bears loaded nearby instead (and tells you the den is unclaimed).
 */
public final class BuildingBridgesCommands {

    private BuildingBridgesCommands() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(BuildingBridgesCommands.class);
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(
            Commands.literal("bb")
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("bear")
                    .then(Commands.literal("temper")
                        .then(Commands.argument("level", IntegerArgumentType.integer(1, 5))
                            .executes(ctx -> setBearTemper(
                                ctx, IntegerArgumentType.getInteger(ctx, "level")))))
                    .then(Commands.literal("glow")
                        .executes(ctx -> glowNearbyBears(ctx, 64))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(4, 256))
                            .executes(ctx -> glowNearbyBears(
                                ctx, IntegerArgumentType.getInteger(ctx, "radius"))))))
                .then(Commands.literal("den")
                    .then(Commands.literal("glowbear")
                        .executes(BuildingBridgesCommands::glowDenBear)))
        );
    }

    // ------------------------------------------------------------------ //

    private static int setBearTemper(CommandContext<CommandSourceStack> ctx, int level)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();

        Bear bear = raycastBear(player);
        if (bear == null) {
            ctx.getSource().sendFailure(
                Component.literal("No bear found in crosshair (max 10 blocks)."));
            return 0;
        }
        if (!(bear instanceof IBearTameCompanion tame)) {
            ctx.getSource().sendFailure(
                Component.literal("Bear is missing the taming mixin — report this as a bug."));
            return 0;
        }

        int oldLevel = tame.buildingbridges$getTemper();
        boolean wasLocked = tame.buildingbridges$isTemperLocked();

        tame.buildingbridges$forceTemper(level);

        BearTemper oldBt  = BearTemper.fromValue(oldLevel);
        BearTemper newBt  = BearTemper.fromValue(level);
        String oldLabel   = oldBt.wildLabel(wasLocked);
        String newLabel   = newBt.wildLabel(false); // forceTemper always clears lock
        String tameTag    = tame.buildingbridges$isTame() ? " [tamed]" : " [wild]";

        ctx.getSource().sendSuccess(() -> Component.literal(
            "Bear temper: " + oldLevel + " (" + oldLabel + ")"
            + " → " + level + " (" + newLabel + ")"
            + tameTag), false);
        return 1;
    }

    /**
     * Raycasts from the player's eye in their look direction (up to 10 blocks) and
     * returns the nearest Naturalist Bear whose bounding box is intersected, or null.
     */
    private static Bear raycastBear(ServerPlayer player) {
        Vec3 eye     = player.getEyePosition();
        Vec3 look    = player.getLookAngle();
        Vec3 end     = eye.add(look.scale(10.0));

        // Build a scan AABB that covers the ray's sweep volume, inflated slightly for
        // thick-entity tolerance, then intersect precisely per-entity below.
        AABB scanBox = new AABB(eye, end).inflate(1.0);

        Bear found  = null;
        double best = Double.MAX_VALUE;

        for (Entity e : player.level().getEntities(player, scanBox)) {
            if (!(e instanceof Bear b)) continue;
            // Inflate bounding box slightly so the crosshair doesn't have to be pixel-perfect.
            Optional<Vec3> hit = b.getBoundingBox().inflate(0.3).clip(eye, end);
            if (hit.isEmpty()) continue;
            double dist = eye.distanceToSqr(hit.get());
            if (dist < best) { best = dist; found = b; }
        }
        return found;
    }

    // ------------------------------------------------------------------ //
    //  Bear-finding glow helpers
    // ------------------------------------------------------------------ //

    /** Glow duration applied by the locate commands (60 s). */
    private static final int GLOW_TICKS = 1200;

    /** Glows every bear within {@code radius} of the player — a blunt "where are my bears" tool. */
    private static int glowNearbyBears(CommandContext<CommandSourceStack> ctx, int radius)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        AABB box = player.getBoundingBox().inflate(radius);
        List<Bear> bears = player.serverLevel().getEntitiesOfClass(Bear.class, box, Entity::isAlive);
        if (bears.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal("No bears within " + radius + " blocks."));
            return 0;
        }
        bears.forEach(BuildingBridgesCommands::applyGlow);
        final int n = bears.size();
        ctx.getSource().sendSuccess(() -> Component.literal(
            "Glowing " + n + (n == 1 ? " bear" : " bears") + " within " + radius + " blocks for 60s."), false);
        return n;
    }

    /**
     * Looks at a den (raycast up to 64 blocks; falls back to the player's position), finds the
     * nearest buried den marker, and glows the bear(s) that call it home. If none are assigned,
     * glows any bears loaded nearby and reports that the den is unclaimed.
     */
    private static int glowDenBear(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();

        HitResult hr = player.pick(64.0, 1.0f, false);
        BlockPos center = (hr.getType() == HitResult.Type.BLOCK)
                ? ((BlockHitResult) hr).getBlockPos() : player.blockPosition();

        BlockPos den = findNearbyDenMarker(level, center, 8);
        if (den == null) {
            ctx.getSource().sendFailure(Component.literal(
                "No bear den here — point at the den opening (within ~8 blocks of its marker) and retry."));
            return 0;
        }

        List<Bear> bears = level.getEntitiesOfClass(Bear.class, new AABB(den).inflate(80.0), Entity::isAlive);
        if (bears.isEmpty()) {
            ctx.getSource().sendFailure(Component.literal(
                "Den at " + fmt(den) + " — no bears loaded within 80 blocks. "
                + "It may be unclaimed, or the resident is in an unloaded chunk."));
            return 0;
        }

        List<Bear> residents = new ArrayList<>();
        for (Bear b : bears) {
            if (b instanceof IBearTameCompanion t && t.buildingbridges$hasDen()) {
                BlockPos bd = t.buildingbridges$getDenPos();
                if (bd != null && bd.closerThan(den, 3.0)) residents.add(b);
            }
        }

        List<Bear> glow = residents.isEmpty() ? bears : residents;
        glow.forEach(BuildingBridgesCommands::applyGlow);

        double best = Double.MAX_VALUE;
        for (Bear b : glow) best = Math.min(best, b.distanceToSqr(player));
        final int dist = (int) Math.sqrt(best);
        final int n = glow.size();
        final String denStr = fmt(den);

        if (residents.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                "No bear is assigned to the den at " + denStr + " yet. Glowing "
                + n + (n == 1 ? " nearby bear" : " nearby bears") + " for 60s (nearest " + dist + " blocks)."), false);
        } else {
            ctx.getSource().sendSuccess(() -> Component.literal(
                "Glowing " + n + (n == 1 ? " resident bear" : " resident bears") + " of the den at "
                + denStr + " for 60s (nearest " + dist + " blocks)."), false);
        }
        return n;
    }

    private static void applyGlow(Bear bear) {
        // ambient=false, visible(particles)=false, showIcon=false — just the see-through outline.
        bear.addEffect(new MobEffectInstance(MobEffects.GLOWING, GLOW_TICKS, 0, false, false, false));
    }

    /** Nearest {@link BuildingBridgesBlocks#BEAR_DEN_MARKER} within a cube of the given radius, or null. */
    private static BlockPos findNearbyDenMarker(ServerLevel level, BlockPos center, int radius) {
        Block marker = BuildingBridgesBlocks.BEAR_DEN_MARKER.get();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    m.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (level.getBlockState(m).is(marker)) {
                        double d = center.distSqr(m);
                        if (d < bestDist) { bestDist = d; best = m.immutable(); }
                    }
                }
            }
        }
        return best;
    }

    private static String fmt(BlockPos p) {
        return p.getX() + ", " + p.getY() + ", " + p.getZ();
    }
}
