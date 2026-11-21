package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The pending meteor rite deliveries of one world, saved in the overworld's data folder
 * (data/buildingbridges_meteor_rites.dat). Also remembers the last few delivered ids so a stray copy of an
 * already delivered meteor can be recognised. Fetched from the running server every time, never cached in a
 * static field (singleplayer reuses the JVM between worlds). Server thread only.
 */
final class MeteorRiteDeliveryData extends SavedData {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorRiteDeliveryData.class);
    static final String NAME = "buildingbridges_meteor_rites";
    private static final int RECENT_MAX = 64;

    private final Map<UUID, MeteorRiteDelivery> byId = new LinkedHashMap<>();
    /** Entity UUID -> delivery, for SPAWNED and IMPACT entries. Rebuilt on load. */
    private final Map<UUID, MeteorRiteDelivery> byEntity = new HashMap<>();
    private final ArrayDeque<UUID> recent = new ArrayDeque<>();

    static MeteorRiteDeliveryData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(MeteorRiteDeliveryData::load, MeteorRiteDeliveryData::new, NAME);
    }

    boolean isEmpty() {
        return byId.isEmpty();
    }

    /** True when there is nothing to look at for a joining meteor (no pending entry and no recent id). */
    boolean idle() {
        return byId.isEmpty() && recent.isEmpty();
    }

    Collection<MeteorRiteDelivery> all() {
        return byId.values();
    }

    @Nullable
    MeteorRiteDelivery byId(UUID id) {
        return byId.get(id);
    }

    @Nullable
    MeteorRiteDelivery byEntity(UUID entity) {
        return byEntity.get(entity);
    }

    boolean recentlyDelivered(UUID id) {
        return recent.contains(id);
    }

    void add(MeteorRiteDelivery d) {
        byId.put(d.id, d);
        if (d.entity != null) byEntity.put(d.entity, d);
        setDirty();
    }

    /** Points the delivery at a (new) entity, or at none. */
    void setEntity(MeteorRiteDelivery d, @Nullable UUID entity) {
        if (d.entity != null) byEntity.remove(d.entity);
        d.entity = entity;
        if (entity != null) byEntity.put(entity, d);
        setDirty();
    }

    /**
     * Writes the pending deliveries to disk now (with every other dirty data file of the overworld). Used once per
     * paid site, right after its receipt is recorded and before any block of the site is written, so the receipt is
     * always on disk before the site can be. Never throws.
     */
    void flushNow(MinecraftServer server) {
        setDirty();
        try {
            server.overworld().getDataStorage().save();
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] could not save the meteor rite data right away; it is saved with the next world save", t);
        }
    }

    /** Removes a finished delivery and remembers its id. */
    void complete(MeteorRiteDelivery d) {
        byId.remove(d.id);
        if (d.entity != null) byEntity.remove(d.entity);
        recent.addLast(d.id);
        while (recent.size() > RECENT_MAX) recent.removeFirst();
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (MeteorRiteDelivery d : byId.values()) list.add(d.save());
        tag.put("pending", list);
        ListTag done = new ListTag();
        for (UUID id : recent) {
            CompoundTag t = new CompoundTag();
            t.putUUID("id", id);
            done.add(t);
        }
        tag.put("recent", done);
        return tag;
    }

    private static MeteorRiteDeliveryData load(CompoundTag tag) {
        MeteorRiteDeliveryData data = new MeteorRiteDeliveryData();
        ListTag list = tag.getList("pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            MeteorRiteDelivery d = MeteorRiteDelivery.load(list.getCompound(i));
            if (d == null) {
                LOGGER.warn("[BuildingBridges] an unreadable pending meteor rite was skipped: {}", list.getCompound(i));
                continue;
            }
            data.byId.put(d.id, d);
            if (d.entity != null) data.byEntity.put(d.entity, d);
        }
        ListTag done = tag.getList("recent", Tag.TAG_COMPOUND);
        for (int i = 0; i < done.size(); i++) {
            CompoundTag t = done.getCompound(i);
            if (t.hasUUID("id")) data.recent.addLast(t.getUUID("id"));
        }
        if (!data.byId.isEmpty()) {
            LOGGER.info("[BuildingBridges] {} meteor rite(s) still pending from the last session; they resume when their chunks tick",
                    data.byId.size());
        }
        return data;
    }
}
