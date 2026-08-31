package com.temog.notminelegacy.buildingbridges.compat;

import com.mojang.logging.LogUtils;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.Optional;

public final class AlexsMobsSupplementariesCompat {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final String ALEXS_MOBS_MOD_ID = "alexsmobs";
    public static final String SUPPLEMENTARIES_MOD_ID = "supplementaries";

    private static final String RAINBOW_TYPE_TAG = "RainbowTypeAlexsMobs";
    private static final ResourceLocation RHINOCEROS_ENTITY_ID = new ResourceLocation(ALEXS_MOBS_MOD_ID, "rhinoceros");

    private static Boolean active;
    private static boolean resolved;
    private static Item soapItem;
    private static Block rainbowGlassBlock;
    private static SoundEvent soapWashSound;
    private static ParticleType<?> sudsParticle;
    private static Method getOrCreateCitadelTag;
    private static Method setCitadelTag;
    private static Method getAppliedPotionId;
    private static Method resetPotion;

    private AlexsMobsSupplementariesCompat() {
    }

    public static boolean isActive() {
        if (active == null) {
            active = ModList.get().isLoaded(ALEXS_MOBS_MOD_ID)
                    && ModList.get().isLoaded(SUPPLEMENTARIES_MOD_ID);
            if (active) {
                LOGGER.info("[BuildingBridges] Alex's Mobs + Supplementaries detected: Rainbow Jelly soap compat enabled");
            }
        }
        return active;
    }

    public static boolean isSoap(ItemStack stack) {
        return getSoapItem().map(soap -> stack.is(soap)).orElse(false);
    }

    public static Optional<Block> getRainbowGlassBlock() {
        if (!isActive()) {
            return Optional.empty();
        }
        resolve();
        return Optional.ofNullable(rainbowGlassBlock);
    }

    public static SoundEvent getWashSound() {
        if (!isActive()) {
            return SoundEvents.GENERIC_SPLASH;
        }
        resolve();
        return soapWashSound == null ? SoundEvents.GENERIC_SPLASH : soapWashSound;
    }

    public static ParticleOptions getWashParticle() {
        if (!isActive()) {
            return ParticleTypes.HAPPY_VILLAGER;
        }
        resolve();
        return sudsParticle == null ? ParticleTypes.HAPPY_VILLAGER : (ParticleOptions) sudsParticle;
    }

    public static boolean hasRainbowJelly(LivingEntity entity) {
        CompoundTag tag = getCitadelTag(entity);
        return tag != null && tag.getInt(RAINBOW_TYPE_TAG) > 0;
    }

    public static boolean clearRainbowJelly(LivingEntity entity) {
        CompoundTag tag = getCitadelTag(entity);
        if (tag == null || tag.getInt(RAINBOW_TYPE_TAG) <= 0) {
            return false;
        }
        tag.remove(RAINBOW_TYPE_TAG);
        setCitadelTag(entity, tag);
        return true;
    }

    /**
     * True if {@code entity} is AM's {@code EntityRhinoceros} — identified purely by registry
     * key, never a direct class reference, so this stays safe to call even when Alex's Mobs
     * isn't installed (the lookup then simply never matches anything).
     */
    public static boolean isRhinoceros(LivingEntity entity) {
        return RHINOCEROS_ENTITY_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
    }

    /** True if {@code entity} is a Rhinoceros currently carrying a potion coated on its horn. */
    public static boolean hasHornPotion(LivingEntity entity) {
        if (!isRhinoceros(entity)) {
            return false;
        }
        resolve();
        if (getAppliedPotionId == null) {
            return false;
        }
        try {
            String id = (String) getAppliedPotionId.invoke(entity);
            return id != null && !id.isEmpty();
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[BuildingBridges] Failed to read Rhinoceros applied potion id", e);
            return false;
        }
    }

    /** Clears a Rhinoceros's horn-coated potion. Returns {@code false} if there was nothing to clear. */
    public static boolean clearHornPotion(LivingEntity entity) {
        if (!hasHornPotion(entity)) {
            return false;
        }
        try {
            resetPotion.invoke(entity);
            return true;
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[BuildingBridges] Failed to reset Rhinoceros applied potion", e);
            return false;
        }
    }

    private static Optional<Item> getSoapItem() {
        if (!isActive()) {
            return Optional.empty();
        }
        resolve();
        return Optional.ofNullable(soapItem);
    }

    private static void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;

        soapItem = ForgeRegistries.ITEMS.getValue(new ResourceLocation(SUPPLEMENTARIES_MOD_ID, "soap"));
        if (soapItem == null || soapItem == Items.AIR) {
            soapItem = null;
            LOGGER.warn("[BuildingBridges] Could not find supplementaries:soap");
        }

        rainbowGlassBlock = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(ALEXS_MOBS_MOD_ID, "rainbow_glass"));
        if (rainbowGlassBlock == null || rainbowGlassBlock == Blocks.AIR) {
            rainbowGlassBlock = null;
            LOGGER.warn("[BuildingBridges] Could not find alexsmobs:rainbow_glass");
        }

        soapWashSound = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation(SUPPLEMENTARIES_MOD_ID, "item.soap.wash"));
        sudsParticle = ForgeRegistries.PARTICLE_TYPES.getValue(new ResourceLocation(SUPPLEMENTARIES_MOD_ID, "suds"));

        try {
            Class<?> citadelData = Class.forName("com.github.alexthe666.citadel.server.entity.CitadelEntityData");
            getOrCreateCitadelTag = citadelData.getMethod("getOrCreateCitadelTag", LivingEntity.class);
            setCitadelTag = citadelData.getMethod("setCitadelTag", LivingEntity.class, CompoundTag.class);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[BuildingBridges] Could not resolve Citadel entity data hooks for Rainbow Jelly soap compat", e);
            getOrCreateCitadelTag = null;
            setCitadelTag = null;
        }

        try {
            Class<?> rhinoClass = Class.forName("com.github.alexthe666.alexsmobs.entity.EntityRhinoceros");
            getAppliedPotionId = rhinoClass.getMethod("getAppliedPotionId");
            resetPotion = rhinoClass.getMethod("resetPotion");
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[BuildingBridges] Could not resolve EntityRhinoceros potion hooks for soap compat", e);
            getAppliedPotionId = null;
            resetPotion = null;
        }
    }

    private static CompoundTag getCitadelTag(LivingEntity entity) {
        if (!isActive()) {
            return null;
        }
        resolve();
        if (getOrCreateCitadelTag == null) {
            return null;
        }
        try {
            return (CompoundTag) getOrCreateCitadelTag.invoke(null, entity);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[BuildingBridges] Failed to read Citadel entity data", e);
            return null;
        }
    }

    private static void setCitadelTag(LivingEntity entity, CompoundTag tag) {
        if (setCitadelTag == null) {
            return;
        }
        try {
            setCitadelTag.invoke(null, entity, tag);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[BuildingBridges] Failed to write Citadel entity data", e);
        }
    }
}
