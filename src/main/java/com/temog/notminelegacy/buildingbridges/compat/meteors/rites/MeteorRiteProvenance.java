package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Marks a meteor as the paid answer of a meteor rite. Written into the entity's persistent data (ForgeData) under
 * "buildingbridges": riteDelivery (UUID), riteVariant, riteCentre [x, y, z], riteRingMin, riteRingMax, riteSize.
 * Vanilla types only, so even a failing impact hook can read it.
 *
 * @param size the tuned size the rite checked its columns with (0 when unknown)
 */
public record MeteorRiteProvenance(UUID delivery, String variant, BlockPos centre, int ringMin, int ringMax, int size) {
    public static final String TAG_ROOT = "buildingbridges";
    public static final String KEY_DELIVERY = "riteDelivery";

    /** True when the meteor carries a rite delivery id. Cheap, vanilla only, never throws. */
    public static boolean isPaid(Entity e) {
        try {
            CompoundTag root = e.getPersistentData();
            return root.contains(TAG_ROOT, 10) && root.getCompound(TAG_ROOT).hasUUID(KEY_DELIVERY);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @Nullable
    public static MeteorRiteProvenance read(Entity e) {
        CompoundTag root = e.getPersistentData();
        if (!root.contains(TAG_ROOT, 10)) return null;
        CompoundTag bb = root.getCompound(TAG_ROOT);
        if (!bb.hasUUID(KEY_DELIVERY)) return null;
        int[] c = bb.getIntArray("riteCentre");
        BlockPos centre = c.length == 3 ? new BlockPos(c[0], c[1], c[2]) : e.blockPosition();
        return new MeteorRiteProvenance(bb.getUUID(KEY_DELIVERY), bb.getString("riteVariant"), centre,
                bb.getInt("riteRingMin"), bb.getInt("riteRingMax"), bb.getInt("riteSize"));
    }

    /** Writes the provenance into the entity's BB sub-compound (created when missing). */
    public void write(Entity e) {
        CompoundTag root = e.getPersistentData();
        CompoundTag bb;
        if (root.contains(TAG_ROOT, 10)) {
            bb = root.getCompound(TAG_ROOT);
        } else {
            bb = new CompoundTag();
            root.put(TAG_ROOT, bb);
        }
        bb.putUUID(KEY_DELIVERY, delivery);
        bb.putString("riteVariant", variant);
        bb.putIntArray("riteCentre", new int[] {centre.getX(), centre.getY(), centre.getZ()});
        bb.putInt("riteRingMin", ringMin);
        bb.putInt("riteRingMax", ringMax);
        bb.putInt("riteSize", size);
    }

    static MeteorRiteProvenance of(MeteorRiteDelivery d, int size) {
        return new MeteorRiteProvenance(d.id, d.variant, new BlockPos(d.centreX, d.centreY, d.centreZ), d.ringMin, d.ringMax, size);
    }
}
