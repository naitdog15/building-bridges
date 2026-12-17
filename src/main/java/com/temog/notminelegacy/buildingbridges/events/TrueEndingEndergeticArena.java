package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.SpikeFeature;
import net.minecraft.world.scores.Objective;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Makes True Ending work on Endergetic's arena.
 *
 * <p>True Ending finds two things by searching downwards for bedrock, which that arena does not
 * have where it looks:
 * <ul>
 *   <li>the top of each spike, to place the phantom that guards a caged crystal. This class does
 *       that job itself and marks True Ending's marker entity as already handled.</li>
 *   <li>the exit fountain, for the effect after a kill. A bedrock block is hidden under the
 *       fountain so the search ends there, and the effect's marker is moved up to the fountain.</li>
 * </ul>
 * <p>True Ending's crystal-placement effect (sound and particles) starts from an advancement that
 * only matches bedrock. A crystal placed on Endergetic's activation runes runs the same function directly.
 * Only entity tags, scoreboard names and function names from True Ending are used.
 */
@Mod.EventBusSubscriber(modid = "buildingbridges")
public final class TrueEndingEndergeticArena {
    private static final String SPIKE_MARKER = "trueEnding_endspike";
    private static final String SPIKE_CAGED = "trueEnding_endspike_caged";
    private static final String GUARD_PHANTOM = "trueEnding_guardphantom";
    private static final String SPIKE_DONE = "buildingbridges_spike_done";
    private static final String PORTAL_MARKER = "trueEnding_exitportal";
    /** How far under the fountain the hidden bedrock sits; Endergetic rebuilds from one block under it up. */
    private static final int HIDDEN_BEDROCK_DEPTH = 3;

    private static final List<Marker> PENDING_SPIKES = new ArrayList<>();
    private static final List<java.util.UUID> PENDING_CRYSTAL_EFFECTS = new ArrayList<>();

    /** How many crystal-placement effects BB has started in this session. */
    public static volatile int crystalEffectRuns;

    private TrueEndingEndergeticArena() {}

    private static boolean active(Level level) {
        return !level.isClientSide() && level.dimension() == Level.END
                && EndDragonFightConfig.trueEndingPresent(level)
                && EndDragonFightConfig.trueEnding() && EndDragonFightConfig.endergeticArena();
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof Marker marker) || !active(event.getLevel())) {
            return;
        }
        if (marker.getTags().contains(SPIKE_MARKER) && !marker.getTags().contains(SPIKE_DONE)) {
            // True Ending skips markers with the caged tag; the rest of the work happens on the next level tick.
            // A marker saved with the caged tag but without the done tag is queued again after a reload.
            marker.addTag(SPIKE_CAGED);
            if (!PENDING_SPIKES.contains(marker)) {
                PENDING_SPIKES.add(marker);
            }
        } else if (marker.getTags().contains(PORTAL_MARKER) && event.getLevel() instanceof ServerLevel level) {
            BlockPos portal = portalLocation(level);
            if (portal != null) {
                marker.setPos(portal.getX() + 0.5, portal.getY() + 1, portal.getZ() + 0.5);
            }
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !active(event.getLevel())
                || !event.getItemStack().is(Items.END_CRYSTAL)) {
            return;
        }
        ResourceLocation block = ForgeRegistries.BLOCKS.getKey(event.getLevel().getBlockState(event.getPos()).getBlock());
        if (block != null && block.getNamespace().equals("endergetic") && block.getPath().endsWith("activation_rune")) {
            PENDING_CRYSTAL_EFFECTS.add(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level) || !active(level)) {
            return;
        }
        if (!PENDING_CRYSTAL_EFFECTS.isEmpty()) {
            List<java.util.UUID> players = new ArrayList<>(PENDING_CRYSTAL_EFFECTS);
            PENDING_CRYSTAL_EFFECTS.clear();
            level.getServer().getFunctions().get(new ResourceLocation("true_ending", "respawning/place_end_crystal")).ifPresent(function -> {
                for (java.util.UUID id : players) {
                    ServerPlayer player = level.getServer().getPlayerList().getPlayer(id);
                    if (player != null && player.level() == level) {
                        level.getServer().getFunctions().execute(function, player.createCommandSourceStack().withSuppressedOutput().withPermission(2));
                        crystalEffectRuns++;
                    }
                }
            });
        }
        if (!PENDING_SPIKES.isEmpty()) {
            List<Marker> markers = new ArrayList<>(PENDING_SPIKES);
            PENDING_SPIKES.clear();
            markers.forEach(marker -> {
                if (!marker.isRemoved() && marker.level() == level) {
                    setUpSpike(level, marker);
                }
            });
        }
        if (level.getGameTime() % 20 == 0) {
            hideBedrockUnderFountain(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING_SPIKES.clear();
        PENDING_CRYSTAL_EFFECTS.clear();
    }

    private static void setUpSpike(ServerLevel level, Marker marker) {
        for (SpikeFeature.EndSpike spike : SpikeFeature.getSpikesForLevel(level)) {
            if (Math.abs(spike.getCenterX() + 0.5 - marker.getX()) > 3
                    || Math.abs(spike.getCenterZ() + 0.5 - marker.getZ()) > 3) {
                continue;
            }
            if (!spike.isGuarded()) {
                break;
            }
            int x = spike.getCenterX();
            int y = spike.getHeight();
            int z = spike.getCenterZ();
            marker.setPos(x + 0.5, y, z + 0.5);
            marker.addTag(SPIKE_DONE);
            // The four extra obsidian blocks True Ending adds to a caged tower.
            for (int dx = -2; dx <= 2; dx += 4) {
                for (int dz = -2; dz <= 2; dz += 4) {
                    level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.OBSIDIAN.defaultBlockState(), 3);
                }
            }
            if (guardPhantomsEnabled(level)) {
                spawnGuardPhantom(level, x + 0.5, y + 3, z + 7.5);
            }
            return;
        }
        marker.discard();
    }

    private static boolean guardPhantomsEnabled(ServerLevel level) {
        Objective settings = level.getScoreboard().getObjective("trueEnding_settings");
        return settings == null || !level.getScoreboard().hasPlayerScore("guardphantom", settings)
                || level.getScoreboard().getOrCreatePlayerScore("guardphantom", settings).getScore() != 0;
    }

    private static void spawnGuardPhantom(ServerLevel level, double x, double y, double z) {
        Phantom phantom = EntityType.PHANTOM.create(level);
        if (phantom == null) {
            return;
        }
        phantom.moveTo(x, y, z, 0.0F, 0.0F);
        phantom.addTag(GUARD_PHANTOM);
        phantom.setNoAi(true);
        level.addFreshEntity(phantom);
    }

    private static void hideBedrockUnderFountain(ServerLevel level) {
        BlockPos portal = portalLocation(level);
        if (portal == null) {
            return;
        }
        BlockPos hidden = portal.below(HIDDEN_BEDROCK_DEPTH);
        if (level.isLoaded(hidden) && !level.getBlockState(hidden).is(Blocks.BEDROCK)) {
            level.setBlock(hidden, Blocks.BEDROCK.defaultBlockState(), 3);
        }
    }

    private static BlockPos portalLocation(ServerLevel level) {
        return level.getDragonFight() == null ? null
                : level.getDragonFight().saveData().exitPortalLocation().orElse(null);
    }
}
