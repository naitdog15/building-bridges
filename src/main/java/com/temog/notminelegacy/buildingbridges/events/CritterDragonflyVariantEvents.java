package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.critters.CritterColours;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Server-side persistence of the CAC dragonfly variant (0 blue, 1 green, 2 red) in ForgeData
 * ({@code bb_dragonfly_variant}, same mechanism as the snail colour, synced by
 * CritterColourSyncPacket). Assigned exactly once: recovered from the migration stash
 * {@code bb_legacy_nat.Variant} when present, else random. An existing valid value is never changed;
 * taming and armour do not touch it. Registered only when crittersandcompanions AND naturalist are
 * loaded; gated server-side by {@link CrittersBridgeConfig#dragonflyColoursEnabled()} (server
 * authoritative, clients render what they receive).
 */
public final class CritterDragonflyVariantEvents {

    private static final String STASH_KEY = "bb_legacy_nat";

    private CritterDragonflyVariantEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CritterDragonflyVariantEvents.class);
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        try {
            Entity e = event.getEntity();
            if (e.level().isClientSide || !CritterColours.isCacDragonfly(e)) return;
            if (!CrittersBridgeConfig.dragonflyColoursEnabled()) return;
            if (CritterColours.getDragonflyVariant(e) != -1) return;
            int variant = -1;
            CompoundTag pd = e.getPersistentData();
            if (pd.contains(STASH_KEY, Tag.TAG_COMPOUND)) {
                CompoundTag stash = pd.getCompound(STASH_KEY);
                if (stash.contains("Variant")) {
                    int v = stash.getInt("Variant");
                    if (v >= 0 && v <= 2) variant = v;
                }
            }
            if (variant < 0) variant = e.level().getRandom().nextInt(3);
            CritterColours.setDragonflyVariant(e, variant);
        } catch (Throwable ignored) {
            // cosmetic feature: never break entity joins
        }
    }

    /** Guarded: CAC dragonflies do not breed (getBreedOffspring is null); if another mod supplies a child, inherit 50/50. */
    @SubscribeEvent
    public static void onBabySpawn(BabyEntitySpawnEvent event) {
        try {
            Mob a = event.getParentA();
            Mob b = event.getParentB();
            Entity child = event.getChild();
            if (child == null || !CritterColours.isCacDragonfly(child)
                    || !CritterColours.isCacDragonfly(a) || !CritterColours.isCacDragonfly(b)) return;
            if (!CrittersBridgeConfig.dragonflyColoursEnabled()) return;
            if (CritterColours.getDragonflyVariant(child) != -1) return;
            Mob source = child.level().getRandom().nextBoolean() ? a : b;
            int v = CritterColours.getDragonflyVariant(source);
            if (v >= 0) CritterColours.setDragonflyVariant(child, v);
        } catch (Throwable ignored) {
            // never break breeding
        }
    }
}
