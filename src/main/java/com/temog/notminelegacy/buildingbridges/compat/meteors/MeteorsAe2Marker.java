package com.temog.notminelegacy.buildingbridges.compat.meteors;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Reads and writes the AE2 meteor marker on an Oh My Meteors entity.
 *
 * The marker lives in the entity's Forge persistent data (saved as "ForgeData"), so it survives a chunk
 * unload and reload. Two parts:
 *  - the shared claim string "omm_variant" at the ROOT of the persistent data. Other add-ons use the same
 *    key, so only one variant can own a meteor. BB writes "buildingbridges:ae2".
 *  - BB's own detail keys (roll and site seed) inside the "buildingbridges" sub-compound.
 *
 * Data only: no OMM classes are touched, the entity is recognised by its registry name.
 */
public final class MeteorsAe2Marker {
    public static final ResourceLocation METEOR_PROJECTILE = new ResourceLocation("ohmymeteors", "meteor_projectile");
    public static final String TAG_ROOT = "buildingbridges";
    public static final String KEY_ROLL = "ae2MeteorRoll";
    public static final String KEY_SEED = "ae2MeteorSeed";
    public static final byte ROLL_NORMAL = 1;
    public static final byte ROLL_AE2 = 2;

    /** Shared claim key at the root of the persistent data (same key for every OMM variant add-on). */
    public static final String CLAIM_KEY = "omm_variant";
    /** Value BB writes into the claim key when a meteor becomes an AE2 meteor. */
    public static final String CLAIM_VALUE = "buildingbridges:ae2";

    private MeteorsAe2Marker() {}

    /** True when the entity is an Oh My Meteors meteor projectile (same registry-name test as the End guard). */
    public static boolean isOmmMeteor(Entity e) {
        if (e == null) {
            return false;
        }
        return METEOR_PROJECTILE.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
    }

    /** True when some variant (BB or another mod) already claimed this meteor, whatever the value. */
    public static boolean hasClaim(Entity e) {
        return e.getPersistentData().contains(CLAIM_KEY);
    }

    /** True when BB's roll key is present, meaning BB already decided for this meteor. */
    public static boolean hasRoll(Entity e) {
        CompoundTag bb = bbTag(e);
        return bb != null && bb.contains(KEY_ROLL);
    }

    /** True when the meteor is a BB AE2 meteor: roll is AE2 and the shared claim is still BB's. */
    public static boolean isVariant(Entity e) {
        CompoundTag bb = bbTag(e);
        if (bb == null || bb.getByte(KEY_ROLL) != ROLL_AE2) {
            return false;
        }
        CompoundTag root = e.getPersistentData();
        return root.contains(CLAIM_KEY) && CLAIM_VALUE.equals(root.getString(CLAIM_KEY));
    }

    /** The stored site seed, or 0 when absent. */
    public static long seed(Entity e) {
        CompoundTag bb = bbTag(e);
        return bb != null ? bb.getLong(KEY_SEED) : 0L;
    }

    /**
     * Stores the roll and seed. For ROLL_AE2 it also writes the shared claim. For ROLL_NORMAL nothing is written
     * at the root, so another add-on can still claim the meteor.
     */
    public static void write(Entity e, byte roll, long seed) {
        CompoundTag root = e.getPersistentData();
        CompoundTag bb;
        if (root.contains(TAG_ROOT, 10)) {
            bb = root.getCompound(TAG_ROOT);
        } else {
            bb = new CompoundTag();
            root.put(TAG_ROOT, bb);
        }
        bb.putByte(KEY_ROLL, roll);
        bb.putLong(KEY_SEED, seed);
        if (roll == ROLL_AE2) {
            root.putString(CLAIM_KEY, CLAIM_VALUE);
        }
    }

    private static CompoundTag bbTag(Entity e) {
        CompoundTag root = e.getPersistentData();
        return root.contains(TAG_ROOT, 10) ? root.getCompound(TAG_ROOT) : null;
    }
}
