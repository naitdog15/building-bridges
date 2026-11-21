package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Sky stone trickle for PLAIN Oh My Meteors craters. A short while after a plain impact it swaps a small share of the
 * stone-type blocks that line the crater for AE2 sky stone, so every meteor can leave a little of the AE2 mineral behind.
 *
 * <ul>
 *   <li>"Plain" = the meteor carries no claim at all, or the claim {@code ohnomoremeteors:plain}. Claimed meteors
 *       (Sky Stone itself, Cindrite, Rimerite, Veyrite, kitties) never run this pass; the Oh No, More Meteors!
 *       variants have their own crater extras, and the Sky Stone site is already the ore.</li>
 *   <li>Hook: MeteorProjectileSkyStoneTrickleMixin calls {@link #onPlainImpact} on every return of OMM's explodeMeteor,
 *       so the blast and the structure are done. The pass itself runs {@link #DELAY_TICKS} ticks later from a level
 *       tick, so a structure that finishes placing a moment later is covered too.</li>
 *   <li>Bounded to the crater box: a sphere around the impact point with a radius from the meteor size (capped).
 *       Only loaded chunks are touched; no chunk is ever loaded. Only blocks in the tag
 *       {@code buildingbridges:sky_stone_trickle_targets} that touch air (the visible crater lining) are candidates,
 *       so buried rock is left alone. At most {@link #MAX_SWAPS} swaps per impact.</li>
 *   <li>Every block that wins the chance roll is checked on its own before it is swapped: OMM's region check at that
 *       exact position (a crater next to a claim never writes inside it) and the site placer's protected-block rule
 *       (explosion-safe tag, unbreakable blocks, block entities). The sphere is still only an approximation of the
 *       crater: an exposed cave or cliff wall inside it that the claim check allows can get a little sky stone too.</li>
 *   <li>At most {@link #MAX_PASSES_PER_TICK} passes run in one level tick; the rest wait for the next ticks, so a
 *       shower spreads its scan cost instead of paying it all in one tick.</li>
 *   <li>Runs only while the AE2 bridge is active and the variant switch is on, the data pack that holds the tag is
 *       registered, OMM's region check allows the spot, and skyStoneTrickleChancePercent is above zero.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsSkyStoneTrickle {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsSkyStoneTrickle.class);

    /** The claim Oh No, More Meteors! writes for a meteor it decided to leave plain. */
    private static final String PLAIN_CLAIM = "ohnomoremeteors:plain";
    /** The claim BB writes for a plain meteor rite when ONMM is absent. */
    private static final String RITUAL_CLAIM = "buildingbridges:ritual";
    private static final TagKey<Block> TARGETS =
            TagKey.create(Registries.BLOCK, new ResourceLocation(BuildingBridges.MODID, "sky_stone_trickle_targets"));
    private static final ResourceLocation SKY_STONE = new ResourceLocation("ae2", "sky_stone_block");

    private static final int DELAY_TICKS = 10;
    private static final int MIN_RADIUS = 6;
    private static final int MAX_RADIUS = 20;
    private static final int MAX_SWAPS = 64;
    /** Queued passes waiting for their tick. A shower cannot grow this without bound. */
    private static final int MAX_PENDING = 24;
    /** Passes run per level tick at most; each pass scans up to a radius-20 sphere. */
    private static final int MAX_PASSES_PER_TICK = 2;
    /** Cached once: Direction.values() copies the array on every call. */
    private static final Direction[] DIRECTIONS = Direction.values();

    private record Pending(ResourceKey<Level> dimension, BlockPos centre, int radius, long runAt) {}

    private static final List<Pending> QUEUE = new ArrayList<>();
    private static boolean warned;

    private MeteorsSkyStoneTrickle() {}

    /** Called from the mixin on the server thread after OMM's explodeMeteor returned. Cheap: it only queues. */
    public static void onPlainImpact(Entity meteor) {
        if (!(meteor.level() instanceof ServerLevel level)) {
            return;
        }
        if (!MeteorsAe2Variant.active() || !MeteorsStatus.serverPackRegistered) {
            return;
        }
        if (MeteorsCompatConfig.skyStoneTrickleChancePercent() <= 0.0) {
            return;
        }
        if (!isPlain(meteor) || MeteorsOmmReflection.isScatter(meteor)) {
            return;
        }
        int size = MeteorsOmmReflection.getSize(meteor);
        if (size < 1) {
            return;
        }
        if (QUEUE.size() >= MAX_PENDING) {
            return;
        }
        int radius = Mth.clamp(size + 6, MIN_RADIUS, MAX_RADIUS);
        QUEUE.add(new Pending(level.dimension(), meteor.blockPosition().immutable(), radius,
                level.getGameTime() + DELAY_TICKS));
    }

    /** No claim at all, the explicit plain claim, or BB's plain ritual claim (a plain rite without ONMM). */
    private static boolean isPlain(Entity meteor) {
        if (!MeteorsAe2Marker.hasClaim(meteor)) {
            return true;
        }
        String claim = meteor.getPersistentData().getString(MeteorsAe2Marker.CLAIM_KEY);
        return PLAIN_CLAIM.equals(claim) || RITUAL_CLAIM.equals(claim);
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || QUEUE.isEmpty() || !(event.level instanceof ServerLevel level)) {
            return;
        }
        try {
            long now = level.getGameTime();
            int ran = 0;
            Iterator<Pending> it = QUEUE.iterator();
            while (it.hasNext() && ran < MAX_PASSES_PER_TICK) {
                Pending p = it.next();
                if (p.dimension() != level.dimension()) {
                    continue;
                }
                if (p.runAt() > now) {
                    continue;
                }
                it.remove();
                ran++;
                run(level, p);
            }
        } catch (RuntimeException | LinkageError e) {
            QUEUE.clear();
            if (!warned) {
                warned = true;
                LOGGER.warn("[BuildingBridges] Sky Stone trickle failed once and will stay quiet about it", e);
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        QUEUE.clear();
    }

    private static void run(ServerLevel level, Pending p) {
        if (!MeteorsAe2Variant.active() || !MeteorsOmmReflection.regionAllows(level, p.centre())) {
            return;
        }
        double chance = MeteorsCompatConfig.skyStoneTrickleChancePercent() / 100.0;
        if (chance <= 0.0 || !ForgeRegistries.BLOCKS.containsKey(SKY_STONE)) {
            return;
        }
        Block skyStone = ForgeRegistries.BLOCKS.getValue(SKY_STONE);
        if (skyStone == null || skyStone == Blocks.AIR) {
            return;
        }
        BlockState replacement = skyStone.defaultBlockState();
        RandomSource random = level.getRandom();
        int r = p.radius();
        long rSq = (long) r * r;
        BlockPos c = p.centre();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
        int swaps = 0;
        for (int dx = -r; dx <= r && swaps < MAX_SWAPS; dx++) {
            for (int dz = -r; dz <= r && swaps < MAX_SWAPS; dz++) {
                for (int dy = -r; dy <= r && swaps < MAX_SWAPS; dy++) {
                    if ((long) dx * dx + (long) dy * dy + (long) dz * dz > rSq) {
                        continue;
                    }
                    pos.set(c.getX() + dx, c.getY() + dy, c.getZ() + dz);
                    if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(pos);
                    if (!state.is(TARGETS)) {
                        continue;
                    }
                    if (!touchesAir(level, pos, near)) {
                        continue;
                    }
                    if (random.nextDouble() < chance) {
                        // Checked per block, and only for the few that won the roll: the crater may sit next to a claim.
                        BlockPos at = pos.immutable();
                        if (MeteorsAe2SitePlacer.isProtected(level, at, state) || !MeteorsOmmReflection.regionAllows(level, at)) {
                            continue;
                        }
                        level.setBlock(at, replacement, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                        swaps++;
                    }
                }
            }
        }
        if (swaps > 0) {
            LOGGER.debug("[BuildingBridges] Sky Stone trickle swapped {} block(s) in the crater at {}", swaps, c);
        }
    }

    /** True when any of the six neighbours is air and its chunk is loaded. */
    private static boolean touchesAir(ServerLevel level, BlockPos pos, BlockPos.MutableBlockPos near) {
        for (Direction d : DIRECTIONS) {
            near.setWithOffset(pos, d);
            if (level.hasChunkAt(near) && level.getBlockState(near).isAir()) {
                return true;
            }
        }
        return false;
    }
}
