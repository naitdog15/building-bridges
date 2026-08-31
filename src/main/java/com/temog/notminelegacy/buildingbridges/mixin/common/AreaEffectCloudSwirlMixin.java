package com.temog.notminelegacy.buildingbridges.mixin.common;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraftforge.registries.ForgeRegistries;

import com.temog.notminelegacy.buildingbridges.effectswirl.CoveredEffects;
import com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlOptions;

/**
 * Swaps a lingering-potion cloud's own hovering swirl to the correct custom ambient particle
 * (Masquerade/Vertigo/Blight/Immobilized, or a generated swirl for any other
 * {@link CoveredEffects#isCovered covered} effect) instead of vanilla's generic tinted
 * {@code ParticleTypes.ENTITY_EFFECT}, for any {@link AreaEffectCloud} carrying one.
 *
 * <h2>Why the previous ({@code client}-side {@code @Redirect}) version never actually fired
 * (bug found 2026-07-24, playtested this time — the 2026-07-22 "effect identity" fix compiled
 * clean but was never exercised in-game before now)</h2>
 * {@link AreaEffectCloud#potion} and {@link AreaEffectCloud#effects} — the two fields that hold
 * which effects a cloud is carrying — are **plain server-side Java fields, never wired into
 * {@code defineSynchedData()}**. Only {@code DATA_COLOR}, {@code DATA_RADIUS},
 * {@code DATA_WAITING} and {@code DATA_PARTICLE} are synced {@code EntityDataAccessor}s. A
 * client-side {@link AreaEffectCloud} instance therefore always sees {@code getPotion() ==
 * Potions.EMPTY} and an empty {@code effects} list, no matter what the server-side cloud is
 * actually carrying — so a client-only redirect that matches by effect identity (this mixin's
 * previous approach) can never find a match; it isn't a timing or ordering bug, the input data
 * simply never crosses the network. (The colour-based approach this superseded on 2026-07-22 was
 * a real bug too — {@code PotionUtils.getColor} zeroes out for all-invisible effect lists, which
 * is exactly what Blight/Immobilized are forced to via their own visibility-suppression mixins —
 * but fixing only that one left this deeper problem, which affects the fix for the same reason it
 * affected the original: both ran client-side against fields nothing ever sends there.)
 *
 * <h2>Fix: resolve server-side, where the data actually exists, and push the result through
 * the field that IS synced</h2>
 * {@link AreaEffectCloud#getParticle()}/{@code setParticle} back the already-synced
 * {@code DATA_PARTICLE} accessor. Calling the public {@code setParticle(ParticleOptions)} setter
 * from server-side code is enough — vanilla's own entity-tracking sync (plus the
 * {@code PlayerEvent.StartTracking}-equivalent initial-sync every entity gets) delivers the new
 * value to every client for free, no custom packet needed. From then on, vanilla's own
 * {@code AreaEffectCloud#tick()} client branch (and, if installed, Particle Effects' own
 * {@code AreaEffectCloudEntityMixin}, which reads the same {@code getParticle()}/{@code
 * getColor()} state) both see the swapped particle exactly as if it had been the cloud's
 * original type — no client-side interception of the render loop is needed at all, so this can't
 * conflict with another mod's mixin on the same method the way the old {@code @Redirect} risked.
 *
 * <p>Hooked at the two methods that ever populate a cloud's effects — {@link
 * AreaEffectCloud#setPotion(Potion)} (the {@code ThrownPotion} lingering-potion path, and the
 * NBT {@code "Potion"} tag) and {@link AreaEffectCloud#addEffect(MobEffectInstance)} (the NBT
 * {@code "Effects"} list, and any raw {@code CustomPotionEffects}-derived summon) — both TAIL,
 * both idempotent (only overwrites the default {@code ParticleTypes.ENTITY_EFFECT}, so an
 * explicit {@code "Particle"} NBT tag — which vanilla applies before either of these tags run —
 * is never clobbered). {@code setPotion} runs first in every real flow, matching the original
 * "potion beats directly-added effects" priority naturally rather than needing an explicit order
 * table.
 *
 * <h2>Generated-swirl extension for the full covered set (ROUTE_PLAN §13.2, revised)</h2>
 * The four hardcoded entries below are checked first (unchanged priority); when none of a cloud's
 * effects match one of them, every effect is checked against {@link CoveredEffects#isCovered}
 * instead, and the first match gets a {@link GeneratedSwirlOptions} particle set the exact same
 * way. Unlike the splash-burst and tipped-arrow spawn sites (see {@code GeneratedSwirlColorLookup}),
 * this site resolves by real effect identity, not colour — {@code setPotion}/{@code addEffect}
 * run server-side, where the actual {@link MobEffectInstance} list is available, so there is no
 * collision risk here at all. {@link GeneratedSwirlOptions} is a perfectly ordinary
 * {@link ParticleOptions} (registered type, codec, network serialization), so storing one in
 * {@code DATA_PARTICLE} and letting vanilla's own entity-data sync deliver it needs nothing
 * special on top of what this fix already does for the four hardcoded effects. A cloud can only
 * ever hold one {@code DATA_PARTICLE} value at a time — exactly like the four-hardcoded-effect
 * case already accepted before this extension — so a cloud carrying two or more distinct covered
 * effects simultaneously still shows only one of them; the first one found (potion effects in
 * their declared order, hardcoded table before the dynamic covered lookup) wins.
 *
 * <h2>Decoupling</h2>
 * BuildingBridges must never hard-import MixedBlessings or RemnantStars. Every effect and particle
 * type below is resolved purely by {@link ResourceLocation} through
 * {@link ForgeRegistries#MOB_EFFECTS} / {@link ForgeRegistries#PARTICLE_TYPES} — the same technique
 * {@code BlightParticleEvents}/{@code ImmobilizedParticleEvents}/{@code MixedBlessingsEffectBridge}
 * already use — so a missing module (or a renamed id on its side) just drops that one chain out of
 * the lookup table rather than crashing or hard-depending on anything.
 */
@Mixin(AreaEffectCloud.class)
public abstract class AreaEffectCloudSwirlMixin {

    private static final ResourceLocation MASQUERADE_EFFECT_ID = new ResourceLocation("mixedblessings", "masquerade");
    private static final ResourceLocation MASQUERADE_SWIRL_ID = new ResourceLocation("mixedblessings", "masquerade_swirl");
    private static final ResourceLocation VERTIGO_EFFECT_ID = new ResourceLocation("mixedblessings", "vertigo");
    private static final ResourceLocation VERTIGO_SWIRL_ID = new ResourceLocation("mixedblessings", "vertigo_swirl");
    private static final ResourceLocation BLIGHT_EFFECT_ID = new ResourceLocation("remnantstars", "blight");
    private static final ResourceLocation BLIGHT_SWIRL_ID = new ResourceLocation("buildingbridges", "blight_swirl");
    private static final ResourceLocation IMMOBILIZED_EFFECT_ID = new ResourceLocation("mixedblessings", "immobilized");
    private static final ResourceLocation IMMOBILIZED_SWIRL_ID = new ResourceLocation("buildingbridges", "immobilized");

    @Nullable
    private static Map<MobEffect, ParticleOptions> effectToSwirl;
    private static boolean resolved;

    /**
     * Built once, on first use, and cached permanently — the answer can never change for the
     * rest of this JVM/world once registries are frozen.
     */
    private static Map<MobEffect, ParticleOptions> resolveTable() {
        if (!resolved) {
            resolved = true;
            Map<MobEffect, ParticleOptions> table = new HashMap<>();
            put(table, MASQUERADE_EFFECT_ID, MASQUERADE_SWIRL_ID);
            put(table, VERTIGO_EFFECT_ID, VERTIGO_SWIRL_ID);
            put(table, BLIGHT_EFFECT_ID, BLIGHT_SWIRL_ID);
            put(table, IMMOBILIZED_EFFECT_ID, IMMOBILIZED_SWIRL_ID);
            effectToSwirl = table;
        }
        return effectToSwirl;
    }

    private static void put(Map<MobEffect, ParticleOptions> table, ResourceLocation effectId, ResourceLocation particleId) {
        MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(effectId);
        if (effect == null) {
            return;
        }
        if (!(ForgeRegistries.PARTICLE_TYPES.getValue(particleId) instanceof SimpleParticleType simple)) {
            return;
        }
        table.put(effect, simple);
    }

    /**
     * Resolves the hardcoded table first (unchanged priority), then falls through to a generated
     * swirl for any other covered effect. Kept separate from {@link #resolveTable()} because the
     * hardcoded table's keys are fixed at registry-freeze time while a generated swirl's colour is
     * read live from the resolved effect, matching {@code GeneratedSwirlColorLookup}'s own reasons
     * for not baking colour into a cached literal.
     */
    @Nullable
    private static ParticleOptions resolveSwirl(MobEffect effect) {
        ParticleOptions hardcoded = resolveTable().get(effect);
        if (hardcoded != null) {
            return hardcoded;
        }
        if (!CoveredEffects.isCovered(effect)) {
            return null;
        }
        ResourceLocation effectId = ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (effectId == null) {
            return null;
        }
        return new GeneratedSwirlOptions(effectId, effect.getColor(), false);
    }

    @Inject(method = "setPotion", at = @At("TAIL"))
    private void buildingBridges$onSetPotion(Potion potion, CallbackInfo ci) {
        for (MobEffectInstance instance : potion.getEffects()) {
            ParticleOptions swirl = resolveSwirl(instance.getEffect());
            if (swirl != null) {
                applySwirlIfUnset((AreaEffectCloud) (Object) this, swirl);
                return;
            }
        }
    }

    @Inject(method = "addEffect", at = @At("TAIL"))
    private void buildingBridges$onAddEffect(MobEffectInstance instance, CallbackInfo ci) {
        ParticleOptions swirl = resolveSwirl(instance.getEffect());
        if (swirl != null) {
            applySwirlIfUnset((AreaEffectCloud) (Object) this, swirl);
        }
    }

    private static void applySwirlIfUnset(AreaEffectCloud self, ParticleOptions swirl) {
        if (self.getParticle().getType() == ParticleTypes.ENTITY_EFFECT) {
            self.setParticle(swirl);
        }
    }
}
