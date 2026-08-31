package com.temog.notminelegacy.buildingbridges.compat.chestvariants;

import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Method;

/**
 * Reflection accessor for the capybara_uam Capybara entity. Building Bridges has
 * no compile-time dependency on the capybara backport jar (it lives in the
 * capybara_uam workspace), so every member is resolved lazily by name and the
 * whole bridge disables itself — with one warning — if anything fails to resolve.
 *
 * Resolved members (all mod-owned names, stable across mappings):
 * - getContainerType()/setContainerType(int), getChestCount()/setChestCount(int):
 *   public getters/setters over synced EntityDataAccessors (client-readable too)
 * - createInventory(): protected, rebuilds the SimpleContainer preserving contents
 */
public final class CapybaraChestBridge {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CAPYBARA_CLASS = "com.temog.unnamedanimalmod.common.entity.Capybara";

    /** Mirrors Capybara.CONTAINER_NONE / CONTAINER_CHEST / CONTAINER_ENDER_CHEST / CONTAINER_SHULKER_BOX. */
    public static final int CONTAINER_NONE = 0;
    public static final int CONTAINER_CHEST = 1;
    public static final int CONTAINER_ENDER_CHEST = 2;
    public static final int CONTAINER_SHULKER_BOX = 3;

    /**
     * Mirrors Capybara.CONTAINER_SHELL_MARKER — the NBT key Capybara.dropShell()
     * temporarily stamps onto a dropped chest-shell stack so its same-tick
     * EntityJoinLevelEvent can be told apart from cargo that happens to also be a
     * plain chest, without depending on drop order. Capybara strips this key right
     * after the drop regardless of whether anything reads it first.
     */
    public static final String CONTAINER_SHELL_MARKER = "CapybaraContainerShell";

    private static boolean resolveAttempted;
    private static boolean available;
    private static Class<?> capybaraClass;
    private static Method getContainerType;
    private static Method setContainerType;
    private static Method getChestCount;
    private static Method setChestCount;
    private static Method createInventory;
    private static Method dropAndClearContainer; // optional — absent on older capybara_uam builds

    private CapybaraChestBridge() {}

    private static boolean resolve() {
        if (resolveAttempted) return available;
        resolveAttempted = true;
        if (!ModList.get().isLoaded(ChestVariantBridge.CAPYBARA_MODID)) {
            return false;
        }
        try {
            capybaraClass = Class.forName(CAPYBARA_CLASS);
            getContainerType = capybaraClass.getMethod("getContainerType");
            setContainerType = capybaraClass.getMethod("setContainerType", int.class);
            getChestCount = capybaraClass.getMethod("getChestCount");
            setChestCount = capybaraClass.getMethod("setChestCount", int.class);
            createInventory = capybaraClass.getDeclaredMethod("createInventory");
            createInventory.setAccessible(true);
            try {
                dropAndClearContainer = capybaraClass.getMethod("dropAndClearContainer");
            } catch (NoSuchMethodException e) {
                // Older capybara_uam build — variant-over-ender/shulker swap stays off.
                LOGGER.info("[BuildingBridges] Capybara.dropAndClearContainer() not found (older capybara_uam build) — variant-over-container swap disabled");
            }
            available = true;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] capybara_uam is loaded but the Capybara entity could not be resolved — capybara variant chest chain disabled", t);
        }
        return available;
    }

    public static boolean isCapybara(Entity entity) {
        return entity != null && resolve() && capybaraClass.isInstance(entity);
    }

    public static int getContainerType(Entity capybara) {
        try {
            return (Integer) getContainerType.invoke(capybara);
        } catch (Throwable t) {
            return CONTAINER_NONE;
        }
    }

    public static int getChestCount(Entity capybara) {
        try {
            return (Integer) getChestCount.invoke(capybara);
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * Drops the equipped container item + contents and resets the container state
     * (Capybara.dropAndClearContainer, added for the swap feature). Returns false
     * when the method is unavailable (older capybara_uam jar) or reflection fails.
     */
    public static boolean dropAndClearContainer(Entity capybara) {
        if (dropAndClearContainer == null) return false;
        try {
            dropAndClearContainer.invoke(capybara);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] Failed to swap capybara container via reflection", t);
            return false;
        }
    }

    /**
     * Equips a single chest (count 1) or upgrades to a double chest (count 2),
     * mirroring Capybara.equipContainer's chest branch. Returns false (and changes
     * nothing further) if reflection fails.
     */
    public static boolean equipChest(Entity capybara, int count) {
        try {
            if (count == 1) {
                setContainerType.invoke(capybara, CONTAINER_CHEST);
            }
            setChestCount.invoke(capybara, count);
            createInventory.invoke(capybara);
            return true;
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] Failed to equip variant chest on capybara via reflection", t);
            return false;
        }
    }
}
