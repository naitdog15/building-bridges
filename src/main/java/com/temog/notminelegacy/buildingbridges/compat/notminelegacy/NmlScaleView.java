package com.temog.notminelegacy.buildingbridges.compat.notminelegacy;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;

/**
 * Read-only view of Not Mine Legacy's universal entity scale, for BB features that care how big a
 * mob LOOKS rather than how big its hitbox is.
 *
 * <p>Not Mine Legacy and Building Bridges must never import each other, so nothing here touches an
 * NML class. NML keeps each entity's two scale multipliers in the entity's own persistent data, and
 * this reads that. The key and field names below are NML's own format (NML's {@code NMLScale}),
 * duplicated here on purpose -- the same call the Quark donkey-chest key already got. Persistent
 * data is server-side state, so this is only meaningful for server-side decisions, which is where
 * every caller (the Nautilus Shell, the capybara) makes them.
 *
 * <p>A hitbox-scaled entity needs no help: its real bounding box already moved, so existing size
 * gates see it. What a gate cannot see is a <i>render-only</i> scale, and that is what
 * {@link #visualRatio} captures: render scale divided by hitbox scale. The visual size of an entity
 * is its current hitbox times that ratio.
 */
public final class NmlScaleView {

    public static final String NOTMINELEGACY_MODID = "notminelegacy";

    private static final String NBT_KEY = "notminelegacy_scale";
    private static final String NBT_RENDER = "Render";
    private static final String NBT_HITBOX = "Hitbox";

    private NmlScaleView() {}

    public static boolean scaleProviderLoaded() {
        return ModList.get().isLoaded(NOTMINELEGACY_MODID);
    }

    /** Render scale over hitbox scale; 1.0 when NML has stored nothing for this entity. */
    public static double visualRatio(Entity entity) {
        CompoundTag data = entity.getPersistentData();
        if (!data.contains(NBT_KEY, Tag.TAG_COMPOUND)) {
            return 1.0D;
        }
        CompoundTag stored = data.getCompound(NBT_KEY);
        double render = stored.contains(NBT_RENDER) ? stored.getFloat(NBT_RENDER) : 1.0D;
        double hitbox = stored.contains(NBT_HITBOX) ? stored.getFloat(NBT_HITBOX) : 1.0D;
        return hitbox > 0.0D && render > 0.0D ? render / hitbox : 1.0D;
    }

    /** Width the entity looks like it has: current hitbox width times {@link #visualRatio}. */
    public static double visualWidth(Entity entity) {
        return entity.getBoundingBox().getXsize() * visualRatio(entity);
    }

    /** Height the entity looks like it has: current hitbox height times {@link #visualRatio}. */
    public static double visualHeight(Entity entity) {
        return entity.getBoundingBox().getYsize() * visualRatio(entity);
    }
}
