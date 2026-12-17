package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.CreateNuclearHooks;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.NuclearBridge;
import com.temog.notminelegacy.buildingbridges.config.NuclearBridgeConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Cindrite target conduction (C2b). Heated Cindrite near a mob that is carrying a radiation dose (and near players) strips
 * part of its Radiation Resistance: a transient {@code -min(0.05 W, 0.30)} on Create Nuclear's irradiated resistance, where
 * {@code W} is the sum over the Cindrite in the 9x9x9 cube around the mob's feet of {@code heat / 3 x kernel x shield}
 * (kernel 1.0 / 0.75 / 0.5 / 0.25 by block distance, shield measured from the block's centre to the mob's eyes). Six
 * heat-3 blocks beside a mob give W 6, the 0.30 cap, so a full suit (1.0) is worth 0.70. The scan runs once a second
 * per mob (staggered by entity id), is counted against {@link ScanBudget}, and at most {@value #PER_TICK} mobs are
 * scanned in one tick. The modifier lasts 45 ticks and is not saved.
 */
public final class CindriteConduction {
    public static final int RADIUS = 4;
    /** Block reads of one scan. */
    public static final int COST = 9 * 9 * 9;
    static final String KEY_UNTIL = "bb_weave_cind_until";
    private static final UUID MODIFIER = UUID.fromString("6c1d3b52-9a4e-4f07-8d6b-2e5f0a7c9b33");
    private static final TagKey<EntityType<?>> IMMUNE =
            TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation("forge", "immune_to_radiation"));
    /** Heated blocks whose shielding is traced in one scan; past them a block takes the mean shield of those traced. */
    private static final int MAX_RAYS = 16;
    /** Worst-case reads of one scan: the cube plus {@link #MAX_RAYS} rays (eye clamped to {@code RADIUS + 1} above the feet). */
    public static final int RESERVE = COST + MAX_RAYS * ScanBudget.rayCost(
            Math.sqrt(2.0D * (RADIUS + 0.5D) * (RADIUS + 0.5D) + (2.0D * RADIUS + 1.5D) * (2.0D * RADIUS + 1.5D)));
    private static final int RETRY_CAP = 4096;
    private static final int PER_TICK = 64;
    private static final int HOLD = 45;
    /**
     * Mobs whose scan found no budget, in the order they asked, with the tick they first asked. While any wait, a newly
     * due mob joins the end instead of scanning, so the waiting ones are served first. An entry expires after
     * {@value #HOLD} ticks (the mob just waits for its next second), so mobs that left never pile up. Server thread only.
     */
    private static final LinkedHashMap<Integer, Long> RETRY = new LinkedHashMap<>();
    private static long countedTick = Long.MIN_VALUE;
    private static int scannedThisTick;

    private CindriteConduction() {}

    /** One living tick of any mob, server side. Cheap unless the mob is due a scan or carries the modifier. */
    public static void tick(LivingEntity entity) {
        if (!(entity.level() instanceof ServerLevel level)) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        long now = level.getGameTime();
        boolean marked = data.contains(KEY_UNTIL);
        if (marked && now > data.getLong(KEY_UNTIL)) {
            clear(entity, data);
            marked = false;
        }
        if (countedTick != now) {
            countedTick = now;
            scannedThisTick = 0;
            for (Iterator<Map.Entry<Integer, Long>> it = RETRY.entrySet().iterator(); it.hasNext();) {
                if (now - it.next().getValue() > HOLD) {
                    it.remove();
                } else {
                    break;
                }
            }
        }
        boolean waiting = RETRY.containsKey(entity.getId());
        boolean due = (entity.tickCount + entity.getId()) % 20 == 0 || waiting;
        if (!due) {
            return;
        }
        if (!eligible(entity) || !mayBeHot(level, entity)) {
            if (marked) {
                clear(entity, data);
            }
            RETRY.remove(entity.getId());
            return;
        }
        if (!waiting && !RETRY.isEmpty()) {
            queueRetry(entity.getId(), now);
            return;
        }
        if (scannedThisTick >= PER_TICK || !ScanBudget.tryReserveLow(RESERVE)) {
            queueRetry(entity.getId(), now);
            return;
        }
        scannedThisTick++;
        RETRY.remove(entity.getId());
        double w = conduction(level, entity);
        double amount = Math.min(0.05D * w, 0.30D);
        if (amount < 1.0E-4D) {
            if (marked) {
                clear(entity, data);
            }
            return;
        }
        apply(entity, data, amount, now + HOLD);
    }

    /** Players, and mobs with a running dose; not the immune, spectators or creative players the weave spares. */
    private static boolean eligible(LivingEntity entity) {
        if (!entity.isAlive() || entity.getType().is(IMMUNE) || CreateNuclearHooks.resistanceAttribute() == null) {
            return false;
        }
        if (entity instanceof Player player) {
            return !(player.isSpectator() || (player.isCreative() && WeaveGate.creativeImmune()));
        }
        return CreateNuclearHooks.contagionTicks(entity) > 0;
    }

    /**
     * Cheap pre-check, no block reads: false when none of the chunk sections the scan would cover has a heated Cindrite
     * state in its palette. Most mobs in most places stop here.
     */
    private static boolean mayBeHot(ServerLevel level, LivingEntity entity) {
        BlockPos feet = entity.blockPosition();
        int minY = Math.max(level.getMinBuildHeight(), feet.getY() - RADIUS);
        int maxY = Math.min(level.getMaxBuildHeight() - 1, feet.getY() + RADIUS);
        for (int cx = (feet.getX() - RADIUS) >> 4; cx <= (feet.getX() + RADIUS) >> 4; cx++) {
            for (int cz = (feet.getZ() - RADIUS) >> 4; cz <= (feet.getZ() + RADIUS) >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    continue;
                }
                for (int y = minY >> 4; y <= maxY >> 4; y++) {
                    int index = chunk.getSectionIndexFromSectionY(y);
                    if (index >= 0 && index < chunk.getSectionsCount()
                            && chunk.getSection(index).maybeHas(state -> WeaveScan.heatOf(state) > 0)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** W: the heat-weighted, shield-scaled sum of the Cindrite around the mob. */
    static double conduction(ServerLevel level, LivingEntity entity) {
        BlockPos feet = entity.blockPosition();
        Vec3 eye = entity.getEyePosition();
        if (eye.y > feet.getY() + RADIUS + 1.0D) {
            eye = new Vec3(eye.x, feet.getY() + RADIUS + 1.0D, eye.z);
        }
        boolean shielding = NuclearBridgeConfig.SHIELDING.get();
        double w = 0.0D;
        int rays = 0;
        double shieldSum = 0.0D;
        long before = NuclearBridge.rayReads();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    cursor.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir()) {
                        continue;
                    }
                    int heat = WeaveScan.heatOf(state);
                    if (heat <= 0) {
                        continue;
                    }
                    int d = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
                    double part = heat / 3.0D * (d <= 1 ? 1.0D : d == 2 ? 0.75D : d == 3 ? 0.5D : 0.25D);
                    if (shielding) {
                        double factor;
                        if (rays < MAX_RAYS) {
                            factor = NuclearBridge.shieldBetween(level, Vec3.atCenterOf(cursor), eye, cursor.immutable());
                            shieldSum += factor;
                            rays++;
                        } else {
                            factor = shieldSum / rays;
                        }
                        part *= factor;
                    }
                    w += part;
                }
            }
        }
        ScanBudget.settle(RESERVE, COST + (int) (NuclearBridge.rayReads() - before));
        return w;
    }

    private static void apply(LivingEntity entity, CompoundTag data, double amount, long until) {
        Attribute attribute = CreateNuclearHooks.resistanceAttribute();
        AttributeInstance instance = attribute == null ? null : entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(MODIFIER);
        if (existing == null || Math.abs(existing.getAmount() + amount) > 1.0E-6D) {
            instance.removeModifier(MODIFIER);
            instance.addTransientModifier(new AttributeModifier(MODIFIER, "Cindrite conduction", -amount,
                    AttributeModifier.Operation.ADDITION));
        }
        data.putLong(KEY_UNTIL, until);
    }

    private static void clear(LivingEntity entity, CompoundTag data) {
        data.remove(KEY_UNTIL);
        Attribute attribute = CreateNuclearHooks.resistanceAttribute();
        AttributeInstance instance = attribute == null ? null : entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(MODIFIER);
        }
    }

    private static void queueRetry(int id, long now) {
        if (!RETRY.containsKey(id) && RETRY.size() < RETRY_CAP) {
            RETRY.put(id, now);
        }
    }

    public static int retryQueued() {
        return RETRY.size();
    }

    public static void clearAll() {
        RETRY.clear();
        countedTick = Long.MIN_VALUE;
    }
}
