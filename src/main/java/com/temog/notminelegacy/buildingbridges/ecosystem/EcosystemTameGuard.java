package com.temog.notminelegacy.buildingbridges.ecosystem;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Central tame/sit guard: ecosystem goals must never hunt, target, chase or scare tamed
 * pets, and those pets must not run fear/scavenge goals themselves. Protected pets are: every tamed
 * TamableAnimal in the Critters and Companions namespace, plus tamed {@code capybara_uam:capybara}
 * (exact registry id, nothing else in that namespace).
 * Vanilla types only (no optional-mod imports) — both checks are registry-key matches.
 * Deliberately a no-op for every other entity.
 */
public final class EcosystemTameGuard {

    private static final String CAC_NAMESPACE = "crittersandcompanions";
    /** The one non-CAC tamed pet that is also protected: capybara_uam:capybara (exact id, not the namespace). */
    private static final ResourceLocation CAPYBARA_ID = new ResourceLocation("capybara_uam", "capybara");

    private EcosystemTameGuard() {}

    /** True for a tamed Critters and Companions pet (never a valid ecosystem target). */
    public static boolean isProtectedPet(LivingEntity e) {
        if (!(e instanceof TamableAnimal t) || !t.isTame()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id != null && (CAC_NAMESPACE.equals(id.getNamespace()) || CAPYBARA_ID.equals(id));
    }

    /**
     * True for a Critters and Companions dragonfly wearing armour (non-empty CHEST slot, which is
     * exactly what CAC's DragonflyEntity#getArmor reads). Mirrors CAC's FrogMixin.canEat immunity,
     * which BB's custom frog hunt goal bypasses. Registry-id match only, no CAC imports.
     */
    public static boolean isArmouredCritterDragonfly(LivingEntity e) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id != null && CAC_NAMESPACE.equals(id.getNamespace()) && "dragonfly".equals(id.getPath())
                && !e.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
    }

    /**
     * True only for a tamed Critters and Companions pet or a tamed capybara_uam:capybara (see
     * {@link #isProtectedPet}) — such a pet must not run BB ecosystem fear/scavenge goals. This gates
     * BB goals only; a mod's own native goals (e.g. the capybara's follow-owner / carry) are unaffected.
     * Other mods' tamed or sitting pets are deliberately left untouched.
     */
    public static boolean mustNotAct(Mob self) {
        return isProtectedPet(self);
    }
}
