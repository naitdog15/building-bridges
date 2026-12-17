package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Charged Veyrite blocks irradiate whoever stands in them (Oh No, More Meteors! charge 1..3 is read by property name).
 * Once a second per player (staggered by entity id) the 7x5x7 cube around them is read; every charged block adds
 * {@code base / max(1, d * 0.342)} (base 2, 5, 9 by charge, d the distance from the block to the target) times the
 * shielding on the line between, the sum is capped at 40 and given as one Veyrite-sourced dose for 60 ticks. Charge only
 * ever falls, so the field fades with the blocks. The scan is a counted, deferrable read under {@link ScanBudget}.
 */
public final class VeyriteFallout {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Weave");
    private static final ResourceLocation VEYRITE = new ResourceLocation(WeaveGate.ONMM, "veyrite");
    public static final String IMC_METHOD = "veyrite_exposure_external";
    private static final int RX = 3;
    private static final int RY = 2;
    private static final int COST = (2 * RX + 1) * (2 * RY + 1) * (2 * RX + 1);
    private static final double[] BASE = {0.0D, 2.0D, 5.0D, 9.0D};
    public static final double CAP = 40.0D;
    public static final int TICKS = 60;
    private static final double FALLOFF = 0.342D;
    /** Doses under this are not worth a contagion call (a weak block far away, or a wall of lead). */
    private static final double MIN_DOSE = 1.0D;

    private static Block veyrite;
    private static IntegerProperty charge;
    private static boolean resolved;
    /** Targets whose scan waits in the budget queue, so one is never queued twice. Server thread only. */
    private static final Set<UUID> PENDING = new HashSet<>();

    private VeyriteFallout() {}

    /** Mod bus, enqueue stage: tells ONMM that another mod applies the Veyrite exposure, so its Poison floor stands down. */
    public static void sendExposureImc(InterModEnqueueEvent event) {
        if (!WeaveGate.fallout()) {
            return;
        }
        InterModComms.sendTo(WeaveGate.ONMM, IMC_METHOD, () -> "buildingbridges");
        LOGGER.info("Veyrite fallout is on: told Oh No, More Meteors! to leave the Veyrite exposure to Building Bridges");
    }

    private static void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        Block block = ForgeRegistries.BLOCKS.getValue(VEYRITE);
        if (block != null && ForgeRegistries.BLOCKS.getKey(block).equals(VEYRITE)) {
            Property<?> property = block.getStateDefinition().getProperty("charge");
            if (property instanceof IntegerProperty integer) {
                veyrite = block;
                charge = integer;
            }
        }
    }

    /** Called once a second for each target (staggered by the caller). */
    public static void tick(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || !WeaveDose.canReceive(target)) {
            return;
        }
        resolve();
        if (veyrite == null) {
            return;
        }
        int reserve = reserve(target);
        if (ScanBudget.tryReserve(reserve)) {
            expose(level, target, reserve);
        } else if (PENDING.add(target.getUUID())) {
            UUID id = target.getUUID();
            var dimension = level.dimension();
            boolean queued = ScanBudget.defer(reserve, dimension, () -> {
                PENDING.remove(id);
                var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
                ServerLevel now = server == null ? null : server.getLevel(dimension);
                if (now != null && now.getEntity(id) instanceof LivingEntity found && found.isAlive()) {
                    expose(now, found, reserve);
                } else {
                    ScanBudget.settle(reserve, 0);
                }
            }, () -> PENDING.remove(id));
            if (!queued) {
                PENDING.remove(id);
            }
        }
    }

    /** Worst-case reads of one exposure scan: the cube plus two rays to the body for each of {@link #MAX_RAYS} blocks. */
    private static int reserve(LivingEntity target) {
        double h = target.getBbHeight();
        double length = Math.sqrt(2.0D * (RX + 0.5D) * (RX + 0.5D) + (RY + 1.5D + h) * (RY + 1.5D + h));
        return COST + MAX_RAYS * 2 * ScanBudget.rayCost(length);
    }

    private static void expose(ServerLevel level, LivingEntity target, int reserve) {
        if (!WeaveGate.fallout() || !WeaveDose.canReceive(target)) {
            ScanBudget.settle(reserve, 0);
            return;
        }
        BlockPos feet = target.blockPosition();
        Vec3 body = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        double total = 0.0D;
        int rays = 0;
        double shieldSum = 0.0D;
        long before = NuclearBridge.rayReads();
        outer:
        for (int dx = -RX; dx <= RX; dx++) {
            for (int dz = -RX; dz <= RX; dz++) {
                for (int dy = -RY; dy <= RY; dy++) {
                    cursor.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    if (state.getBlock() != veyrite) {
                        continue;
                    }
                    int c = state.getValue(charge);
                    if (c <= 0) {
                        continue;
                    }
                    Vec3 centre = Vec3.atCenterOf(cursor);
                    double dose = BASE[Math.min(c, BASE.length - 1)] / Math.max(1.0D, centre.distanceTo(body) * FALLOFF);
                    BlockPos source = cursor.immutable();
                    double factor;
                    if (rays < MAX_RAYS) {
                        factor = NuclearBridge.shieldFactor(level, centre, target, source);
                        shieldSum += factor;
                        rays++;
                    } else {
                        factor = shieldSum / rays;
                    }
                    dose *= factor;
                    total += dose;
                    if (total >= CAP) {
                        break outer;
                    }
                }
            }
        }
        ScanBudget.settle(reserve, COST + (int) (NuclearBridge.rayReads() - before));
        total = Math.min(CAP, total);
        if (total >= MIN_DOSE) {
            WeaveDose.contagion(target, total, TICKS, WeaveDose.Source.VEYRITE);
        }
    }

    /** Charged blocks whose shielding is traced in one scan; past them a block takes the mean shield of those traced. */
    private static final int MAX_RAYS = 8;

    public static void clear() {
        PENDING.clear();
    }
}
