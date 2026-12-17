package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.storage.WorldData;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Sets up the dragon fight once a world's levels exist and before the first tick.
 *
 * <p>Endergetic installs its own fight manager in every End. With the vanilla arena selected it is
 * swapped back to the vanilla one, except in a world whose exit podium Endergetic already built:
 * the vanilla manager would not recognise that podium, so such a world keeps Endergetic's arena.
 * The reverse holds too: a world whose podium is the vanilla bedrock one keeps the vanilla arena even
 * if the config later asks for Endergetic's.
 */
@Mod.EventBusSubscriber(modid = "buildingbridges")
public final class EndArenaSetup {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/End");
    private static final String ENDERGETIC_FIGHT =
            "com.teamabnormals.endergetic.common.levelgen.EndergeticDragonFightManager";
    private static final String TRUE_ENDING_SETTINGS = "trueEnding_settings";
    private static final String OWN_OBJECTIVE = "buildingbridges_end";
    private static final String APPLIED_MARKER = "buildingbridges_applied";

    private EndArenaSetup() {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        EndDragonFightConfig.setKeptEndergeticArena(false);
        EndDragonFightConfig.setKeptVanillaArena(false);
        ServerLevel end = server.getLevel(Level.END);
        if (end != null) {
            restoreVanillaFight(server, end);
        }
        applyTrueEndingIfActive(server, false);
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) {
            applyTrueEndingIfActive(event.getPlayerList().getServer(), true);
        }
    }

    private static void applyTrueEndingIfActive(MinecraftServer server, boolean reload) {
        if (EndDragonFightConfig.trueEnding()
                && server.getFunctions().get(new ResourceLocation("true_ending", "load")).isPresent()) {
            applyTrueEndingChoices(server.getScoreboard(), reload);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        EndDragonFightConfig.setKeptEndergeticArena(false);
        EndDragonFightConfig.setKeptVanillaArena(false);
    }

    private static void restoreVanillaFight(MinecraftServer server, ServerLevel end) {
        EndDragonFight fight = end.getDragonFight();
        if (fight == null || !ENDERGETIC_FIGHT.equals(fight.getClass().getName())) {
            return;
        }
        WorldData data = server.getWorldData();
        EndDragonFight.Data saved = data.endDragonFightData();
        if (!EndDragonFightConfig.vanillaArena()) {
            // Endergetic's arena was asked for: a world whose podium is the vanilla bedrock one keeps vanilla.
            if (saved.exitPortalLocation().map(pos -> hasVanillaPodium(end, pos)).orElse(false)) {
                EndDragonFightConfig.setKeptVanillaArena(true);
                LOGGER.info("This world's End already has the vanilla podium: keeping the vanilla arena.");
                end.setDragonFight(new EndDragonFight(end, data.worldGenOptions().seed(), saved));
            }
            return;
        }
        if (saved.exitPortalLocation().map(pos -> hasEndergeticPodium(end, pos)).orElse(false)) {
            EndDragonFightConfig.setKeptEndergeticArena(true);
            LOGGER.info("This world's End already has Endergetic's podium: keeping Endergetic's arena.");
            return;
        }
        end.setDragonFight(new EndDragonFight(end, data.worldGenOptions().seed(), saved));
    }

    private static boolean hasVanillaPodium(ServerLevel end, BlockPos portal) {
        int bedrock = 0;
        for (BlockPos pos : BlockPos.betweenClosed(portal.offset(-4, -2, -4), portal.offset(4, 6, 4))) {
            if (end.getBlockState(pos).is(Blocks.BEDROCK)) {
                bedrock++;
            }
        }
        return bedrock > 10 && !hasEndergeticPodium(end, portal);
    }

    private static boolean hasEndergeticPodium(ServerLevel end, BlockPos portal) {
        for (BlockPos pos : BlockPos.betweenClosed(portal.offset(-4, -2, -4), portal.offset(4, 6, 4))) {
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(end.getBlockState(pos).getBlock());
            if (id != null && id.getNamespace().equals("endergetic") && id.getPath().contains("mystical_obsidian")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Written once per world, so an admin can still change True Ending's settings in game afterwards.
     * The marker lives on a Building Bridges objective, which True Ending's settings reset does not touch.
     */
    private static void applyTrueEndingChoices(Scoreboard scoreboard, boolean reload) {
        Objective settings = scoreboard.getObjective(TRUE_ENDING_SETTINGS);
        if (settings == null) {
            settings = scoreboard.addObjective(TRUE_ENDING_SETTINGS, ObjectiveCriteria.DUMMY,
                    Component.literal(TRUE_ENDING_SETTINGS), ObjectiveCriteria.RenderType.INTEGER);
        }
        Objective own = scoreboard.getObjective(OWN_OBJECTIVE);
        if (own == null) {
            own = scoreboard.addObjective(OWN_OBJECTIVE, ObjectiveCriteria.DUMMY,
                    Component.literal(OWN_OBJECTIVE), ObjectiveCriteria.RenderType.INTEGER);
        }
        if (scoreboard.hasPlayerScore(APPLIED_MARKER, own)) {
            return;
        }
        if (scoreboard.hasPlayerScore(APPLIED_MARKER, settings)
                || (reload && scoreboard.hasPlayerScore("music_boss", settings))) {
            scoreboard.getOrCreatePlayerScore(APPLIED_MARKER, own).setScore(1);
            return;
        }
        int music = EndDragonFightConfig.TRUE_ENDING_MUSIC.get() ? 1 : 0;
        scoreboard.getOrCreatePlayerScore("music_boss", settings).setScore(music);
        scoreboard.getOrCreatePlayerScore("music_defeat", settings).setScore(music);
        scoreboard.getOrCreatePlayerScore(APPLIED_MARKER, own).setScore(1);
    }
}
