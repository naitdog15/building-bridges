package com.temog.notminelegacy.buildingbridges.compat;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Applies MixedBlessings' "immobilized" {@code MobEffect} without BuildingBridges importing any
 * MixedBlessings Java class — grip/dismount integration is BuildingBridges' job, but the pack
 * status effect itself is owned end-to-end by MixedBlessings per this project's module ownership
 * rule ("new pack-specific enchantments + status effects -> MixedBlessings"), so the effect is
 * looked up by its registry name instead of referencing {@code MixedBlessingsEffects.IMMOBILIZED}
 * directly. {@code "mixedblessings:immobilized"} is MixedBlessings' own registration key, mirrored
 * here as a private literal rather than imported — the same technique already used elsewhere in
 * this codebase for Quark's {@code "Quark:DonkChest"} NBT key, mirrored privately in both OO and
 * BB rather than one importing it from the other.
 *
 * <p>The registry lookup doubles as the "is MixedBlessings installed" check callers want: a null
 * result means the effect isn't registered under that name (renamed/removed on MixedBlessings'
 * side, or looked up before Forge's {@code DeferredRegister} event fires — not a real concern for
 * anything gated on live gameplay like a mob attack, since registries are fully populated long
 * before a world loads).
 */
public final class MixedBlessingsEffectBridge {

    private static final ResourceLocation IMMOBILIZED_ID = new ResourceLocation("mixedblessings", "immobilized");

    /** Ceiling the grip keeps the effect topped up to — not a fixed total duration. */
    public static final int GRIP_IMMOBILIZE_TICKS = 40; // 2 seconds

    /**
     * Call once per tick for as long as the target is still gripped (e.g. still riding the
     * crocodilian that grabbed it). Not a timed one-shot: this re-applies a fresh
     * {@value #GRIP_IMMOBILIZE_TICKS}-tick instance only when the current remaining duration has
     * already decayed to that ceiling or below (or there's no instance at all) — it never stacks
     * (same amplifier every call) and never extends the effect past the ceiling. Stop calling this
     * the instant the target is free; whatever duration is left on the effect at that point simply
     * counts down and clears on its own, with no special handling needed here.
     */
    public static void topUpGripImmobilize(LivingEntity target) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(IMMOBILIZED_ID);
        if (effect == null) return;
        MobEffectInstance existing = target.getEffect(effect);
        if (existing != null && existing.getDuration() > GRIP_IMMOBILIZE_TICKS) return;
        target.addEffect(new MobEffectInstance(effect, GRIP_IMMOBILIZE_TICKS, 0));
    }

    /**
     * True only while MixedBlessings is present (effect registered) AND the entity currently has
     * it. Used to block sneak-to-dismount while gripped ({@code ImmobilizedDismountLockMixin})
     * without that mixin needing to know which mob applied the effect or even whether
     * MixedBlessings exists — if MixedBlessings isn't installed this is always false, so callers
     * naturally no-op back to vanilla behavior.
     */
    public static boolean hasImmobilized(LivingEntity entity) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(IMMOBILIZED_ID);
        return effect != null && entity.hasEffect(effect);
    }

    private MixedBlessingsEffectBridge() {}
}
