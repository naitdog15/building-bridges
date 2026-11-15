package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Operator-only debug commands for the AE2 meteor variant:
 * <pre>
 *   /bb meteors spawn ae2 [size 1..50] [seed]   drops a tagged Oh My Meteors meteor 48 blocks above the operator
 *   /bb meteors place ae2 [size 1..50] [seed]   builds the landing site at the block the operator looks at (no flight, no blast)
 * </pre>
 * Registered under both "bb" and "buildingbridges". Brigadier merges the "meteors" literal with the one in
 * MeteorsStatusCommand, so the status command and these two share one branch. The merged parent keeps the
 * first registrant's requirement, so every node here sets hasPermission(2) itself.
 *
 * Nothing here references Oh My Meteors or AE2 classes: the meteor is created through the entity registry and
 * resized through MeteorsOmmReflection. When the module is inactive the commands answer "inactive" and touch nothing.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsAe2Command {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsAe2Command.class);

    /** Size used when the operator gives none. */
    private static final int DEFAULT_SIZE = 6;
    /** How high above the operator the debug meteor starts. */
    private static final int SPAWN_HEIGHT = 48;
    /** How far the place command looks for a block. */
    private static final double LOOK_DISTANCE = 64.0;

    private MeteorsAe2Command() {}

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        try {
            CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
            dispatcher.register(root("bb"));
            dispatcher.register(root("buildingbridges"));
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] Could not register the Meteors AE2 debug commands", e);
        }
    }

    private static LiteralArgumentBuilder<CommandSourceStack> root(String name) {
        return Commands.literal(name)
                .requires(MeteorsAe2Command::isOp)
                .then(Commands.literal("meteors")
                        .requires(MeteorsAe2Command::isOp)
                        .then(Commands.literal("spawn")
                                .requires(MeteorsAe2Command::isOp)
                                .then(Commands.literal("ae2")
                                        .requires(MeteorsAe2Command::isOp)
                                        .executes(ctx -> spawn(ctx, DEFAULT_SIZE, null))
                                        .then(Commands.argument("size", IntegerArgumentType.integer(1, 50))
                                                .executes(ctx -> spawn(ctx, IntegerArgumentType.getInteger(ctx, "size"), null))
                                                .then(Commands.argument("seed", LongArgumentType.longArg())
                                                        .executes(ctx -> spawn(ctx,
                                                                IntegerArgumentType.getInteger(ctx, "size"),
                                                                LongArgumentType.getLong(ctx, "seed")))))))
                        .then(Commands.literal("place")
                                .requires(MeteorsAe2Command::isOp)
                                .then(Commands.literal("ae2")
                                        .requires(MeteorsAe2Command::isOp)
                                        .executes(ctx -> place(ctx, DEFAULT_SIZE, null))
                                        .then(Commands.argument("size", IntegerArgumentType.integer(1, 50))
                                                .executes(ctx -> place(ctx, IntegerArgumentType.getInteger(ctx, "size"), null))
                                                .then(Commands.argument("seed", LongArgumentType.longArg())
                                                        .executes(ctx -> place(ctx,
                                                                IntegerArgumentType.getInteger(ctx, "size"),
                                                                LongArgumentType.getLong(ctx, "seed"))))))));
    }

    private static boolean isOp(CommandSourceStack src) {
        return src.hasPermission(2);
    }

    // ---------------------------------------------------------------- spawn

    private static int spawn(CommandContext<CommandSourceStack> ctx, int size, Long seedArg) {
        CommandSourceStack src = ctx.getSource();
        try {
            if (!MeteorsCompatModule.isActive()) {
                return fail(src, "Meteors compat is inactive (disabled in config or ae2 / ohmymeteors not both loaded).");
            }
            if (!MeteorsAe2Variant.active()) {
                return fail(src, "The AE2 meteor variant is switched off (ae2VariantEnabled=false), so a tagged meteor would land as plain Oh My Meteors.");
            }
            ServerPlayer player = src.getPlayer();
            if (player == null) {
                return fail(src, "Must be run by a player.");
            }
            if (!ForgeRegistries.ENTITY_TYPES.containsKey(MeteorsAe2Marker.METEOR_PROJECTILE)) {
                return fail(src, "The entity " + MeteorsAe2Marker.METEOR_PROJECTILE + " is not registered.");
            }
            EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(MeteorsAe2Marker.METEOR_PROJECTILE);
            ServerLevel level = src.getLevel();
            Entity meteor = type == null ? null : type.create(level);
            if (meteor == null) {
                return fail(src, "Could not create an Oh My Meteors meteor entity.");
            }
            double y = Math.min(player.getY() + SPAWN_HEIGHT, level.getMaxBuildHeight() - 2);
            meteor.setPosRaw(player.getX(), y, player.getZ());
            // Same call Oh My Meteors' own spawn command uses, aimed straight down.
            if (meteor instanceof Projectile projectile) {
                projectile.shootFromRotation(player, 90.0F, player.getYRot(), 0.0F, 0.2F, 0.0F);
            }
            if (!MeteorsOmmReflection.setSize(meteor, size)) {
                return fail(src, "Could not set the meteor size (Oh My Meteors setSize(I)V not reachable); nothing was spawned.");
            }
            long seed = seedArg != null ? seedArg : level.getRandom().nextLong();
            // Marker first (it also writes the shared omm_variant claim), so the join roll sees it and leaves it alone.
            MeteorsAe2Marker.write(meteor, MeteorsAe2Marker.ROLL_AE2, seed);
            if (!level.addFreshEntity(meteor)) {
                return fail(src, "The world refused the meteor entity (addFreshEntity returned false); nothing was spawned.");
            }

            String note = "";
            if (!MeteorsCompatConfig.ae2VariantAllowedDimensions().contains(level.dimension().location())) {
                note = " WARNING: " + level.dimension().location()
                        + " is not in ae2VariantAllowedDimensions, so it will land as plain Oh My Meteors.";
            }
            send(src, "Spawned an AE2 meteor: size " + size + ", seed " + seed + ", at "
                    + fmt(meteor.getX()) + " " + fmt(meteor.getY()) + " " + fmt(meteor.getZ()) + "." + note);
            return 1;
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] /meteors spawn ae2 failed", e);
            src.sendFailure(Component.literal("Spawning the AE2 meteor failed: " + e + " (see the log)."));
            return 0;
        }
    }

    // ---------------------------------------------------------------- place

    private static int place(CommandContext<CommandSourceStack> ctx, int size, Long seedArg) {
        CommandSourceStack src = ctx.getSource();
        try {
            if (!MeteorsCompatModule.isActive()) {
                return fail(src, "Meteors compat is inactive (disabled in config or ae2 / ohmymeteors not both loaded).");
            }
            ServerPlayer player = src.getPlayer();
            if (player == null) {
                return fail(src, "Must be run by a player.");
            }
            HitResult hit = player.pick(LOOK_DISTANCE, 1.0F, false);
            if (!(hit instanceof BlockHitResult blockHit) || hit.getType() != HitResult.Type.BLOCK) {
                return fail(src, "Look at a block within " + (int) LOOK_DISTANCE + " blocks.");
            }
            BlockPos target = blockHit.getBlockPos();
            ServerLevel level = src.getLevel();
            long seed = seedArg != null ? seedArg : level.getRandom().nextLong();

            MeteorsAe2SitePlacer.PlanResult planned = MeteorsAe2SitePlacer.plan(level, target, size, seed);
            if (planned.plan() == null) {
                return fail(src, "No site: " + planned.reject() + " (size " + size + ", seed " + seed + ").");
            }
            MeteorsAe2SitePlacer.Plan plan = planned.plan();

            // Same region check the real impact does. Primes the reflection handles first; the audit needs no entity.
            MeteorsOmmReflection.auditSeam();
            for (BlockPos probe : plan.probePoints()) {
                if (!MeteorsOmmReflection.regionAllows(level, probe)) {
                    return fail(src, "No site: region protection (or the Oh My Meteors region check is unavailable) refused "
                            + probe.getX() + " " + probe.getY() + " " + probe.getZ() + ".");
                }
            }

            MeteorsStatus.ae2LastSeed = seed;
            MeteorsAe2SitePlacer.ApplyResult result = MeteorsAe2SitePlacer.apply(level, plan);
            MeteorsAe2SiteSettings s = plan.settings();
            send(src, "Placed an AE2 site at " + s.centre().getX() + " " + s.centre().getY() + " " + s.centre().getZ()
                    + ": size " + size + ", seed " + seed + ", radius " + s.radius() + ", crater " + s.craterType()
                    + (s.pureCrater() ? " (pure)" : "")
                    + "; changed " + result.changed() + " blocks, " + result.protectedSkipped() + " protected skipped, cube "
                    + (result.cubePlaced() ? "placed" : "not placed") + (result.capped() ? ", change cap reached" : "") + ".");
            return 1;
        } catch (RuntimeException e) {
            LOGGER.warn("[BuildingBridges] /meteors place ae2 failed", e);
            src.sendFailure(Component.literal("Placing the AE2 site failed: " + e + " (see the log)."));
            return 0;
        }
    }

    // ---------------------------------------------------------------- small helpers

    private static int fail(CommandSourceStack src, String text) {
        src.sendFailure(Component.literal(text));
        return 0;
    }

    private static void send(CommandSourceStack src, String text) {
        src.sendSuccess(() -> Component.literal(text), false);
    }

    private static String fmt(double d) {
        return Long.toString(Math.round(d));
    }
}
