package com.temog.notminelegacy.buildingbridges.compat.critters;

import com.temog.notminelegacy.buildingbridges.client.ClientCritterColours;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Shared static API for the Critters and Companions snail colour and dragonfly variant that
 * Building Bridges adds. Vanilla/Forge types only (no CAC or Naturalist compile dependency).
 *
 * <p>Storage: server-side values live in the entity's ForgeData ({@link Entity#getPersistentData()}),
 * so they are saved with the entity and survive chunk unload. They are mirrored to clients by
 * {@code CritterColourSyncPacket} (on every set, and on PlayerEvent.StartTracking). On the client
 * the getters read {@link ClientCritterColours}.
 *
 * <p>Snail colour: {@code -1} = undyed/default CAC look, {@code 0..15} = Naturalist dye order
 * (equal to vanilla DyeColor ids: white 0 ... brown 12 ... black 15).
 * Dragonfly variant: {@code -1} = unset, {@code 0..2}.
 *
 * <p>Migration helpers: {@link #natColorToBBColour(int)} and {@link #bbColourToNatColor(int)}.
 */
public final class CritterColours {

    public static final String SNAIL_COLOUR_KEY = "bb_snail_colour";
    public static final String DRAGONFLY_VARIANT_KEY = "bb_dragonfly_variant";

    public static final byte KIND_SNAIL = 0;
    public static final byte KIND_DRAGONFLY = 1;

    public static final ResourceLocation CAC_SNAIL = new ResourceLocation("crittersandcompanions", "snail");
    public static final ResourceLocation CAC_DRAGONFLY = new ResourceLocation("crittersandcompanions", "dragonfly");

    /** Naturalist's brown (Snail.Color.BROWN), which is also the wild default there. */
    public static final int NATURALIST_BROWN = 12;

    private CritterColours() {}

    public static boolean isCacSnail(Entity e) {
        return e != null && CAC_SNAIL.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
    }

    public static boolean isCacDragonfly(Entity e) {
        return e != null && CAC_DRAGONFLY.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
    }

    // ---- snail colour ----

    /** -1 = undyed/default, 0..15 = Naturalist dye order. Client side reads the synced copy. */
    public static int getSnailColour(Entity e) {
        return get(e, KIND_SNAIL, SNAIL_COLOUR_KEY, 15);
    }

    /** Out-of-range becomes -1; persists and syncs to trackers. Server side only (no-op on client). */
    public static void setSnailColour(Entity e, int colour) {
        set(e, KIND_SNAIL, SNAIL_COLOUR_KEY, colour, 15);
    }

    // ---- dragonfly variant ----

    /** -1 = unset, 0..2. Client side reads the synced copy. */
    public static int getDragonflyVariant(Entity e) {
        return get(e, KIND_DRAGONFLY, DRAGONFLY_VARIANT_KEY, 2);
    }

    /** Out-of-range becomes -1; persists and syncs to trackers. Server side only (no-op on client). */
    public static void setDragonflyVariant(Entity e, int variant) {
        set(e, KIND_DRAGONFLY, DRAGONFLY_VARIANT_KEY, variant, 2);
    }

    // ---- sync ----

    /**
     * Sends whichever kind applies to this entity's type (snail colour or dragonfly variant, the
     * current value including -1) to one player. Used on PlayerEvent.StartTracking; no-op for
     * other entity types.
     */
    public static void sync(Entity e, ServerPlayer player) {
        if (e == null || player == null || e.level().isClientSide) return;
        try {
            if (isCacSnail(e)) {
                BuildingBridgesNetwork.sendCritterColourToPlayer(player, e.getId(), KIND_SNAIL,
                        read(e, SNAIL_COLOUR_KEY, 15));
            } else if (isCacDragonfly(e)) {
                BuildingBridgesNetwork.sendCritterColourToPlayer(player, e.getId(), KIND_DRAGONFLY,
                        read(e, DRAGONFLY_VARIANT_KEY, 2));
            }
        } catch (Throwable ignored) {
            // never break tracking over a cosmetic value
        }
    }

    // ---- migration mapping (Naturalist Snail.Color <-> BB colour) ----

    /** Naturalist Color id -> BB colour. Brown (12, indistinguishable from wild) or out of range -> -1. */
    public static int natColorToBBColour(int natColorId) {
        return (natColorId < 0 || natColorId == NATURALIST_BROWN || natColorId > 15) ? -1 : natColorId;
    }

    /** BB colour -> Naturalist Color id; -1 (undyed) -> 12 (brown). */
    public static int bbColourToNatColor(int bb) {
        return (bb < 0 || bb > 15) ? NATURALIST_BROWN : bb;
    }

    // ---- internals ----

    private static int get(Entity e, byte kind, String key, int max) {
        if (e == null) return -1;
        if (e.level().isClientSide) {
            return ClientCritterColours.get(e.getId(), kind);
        }
        return read(e, key, max);
    }

    private static int read(Entity e, String key, int max) {
        var pd = e.getPersistentData();
        if (!pd.contains(key)) return -1;
        int v = pd.getInt(key);
        return (v < 0 || v > max) ? -1 : v;
    }

    private static void set(Entity e, byte kind, String key, int value, int max) {
        if (e == null || e.level().isClientSide) return;
        int v = (value < 0 || value > max) ? -1 : value;
        if (v < 0) {
            e.getPersistentData().remove(key);
        } else {
            e.getPersistentData().putInt(key, v);
        }
        if (e.level() instanceof ServerLevel) {
            try {
                BuildingBridgesNetwork.sendCritterColourToTracking(e, kind, v);
            } catch (Throwable ignored) {
                // entity not yet added/tracked: StartTracking will deliver the value later
            }
        }
    }
}
