package com.temog.notminelegacy.buildingbridges.mixin.common;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Grants MixedBlessings' {@code heightened_senses} status alongside (in place of, per this mixin)
 * Naturalist's Forest Dasher line, so drinking/splashing/lingering/tipped-arrowing any of the three
 * Forest Dasher potions gives the pack effect with attribute-identical numbers to the vanilla
 * Speed+Weakness pair it otherwise grants (HEIGHTENED_SENSES_PLAN.md §3, §7).
 *
 * <h2>Why a {@code Potion#getEffects()} mixin, not an AT + registered-list mutation</h2>
 * The obvious-looking fix — AT-widen {@link Potion#effects} and splice Naturalist's three
 * registered {@code Potion} instances' lists during common setup — loses to a race:
 * {@code FMLCommonSetupEvent} is parallel-dispatched across mods, so another mod (or Naturalist
 * itself, or an early tooltip/JEI cache) can call {@link Potion#getEffects()} and cache the
 * original list before our mutation runs, with no invalidation hook to fix it after the fact.
 * Overriding the getter itself has no such ordering dependency: every caller, at every point in the
 * mod lifecycle, goes through this method to learn what a potion does. Covers drink
 * ({@code PotionItem#finishUsingItem}), splash/lingering (the same getter feeds
 * {@code AreaEffectCloud#setPotion} and tooltip/color derivation), and tipped arrows
 * ({@code Arrow#doPostHurtEffects}) all from one hook — no AccessTransformer needed at all.
 * {@link Potion#hasInstantEffects()} reads {@code this.effects} directly rather than calling
 * {@code getEffects()}, but both the vanilla pair and heightened_senses are non-instantaneous, so
 * leaving that field (and method) untouched is still correct either way.
 *
 * <h2>Decoupling (repo module rule)</h2>
 * BuildingBridges must never hard-import MixedBlessings (a status effect is MixedBlessings'
 * content per this project's module-ownership rule) or Naturalist. Both the three Forest Dasher
 * potions and the {@code heightened_senses} effect are resolved purely by {@link ResourceLocation}
 * through {@link ForgeRegistries#POTIONS}/{@link ForgeRegistries#MOB_EFFECTS} — the same technique
 * {@code MixedBlessingsEffectBridge}/{@code AreaEffectCloudSwirlMixin} already use in this module —
 * so either mod being absent, or MixedBlessings renaming its effect id, just drops the substitution
 * and this getter falls through to vanilla's own list. Every id below is a private literal mirror
 * of the owning mod's own registration string, never an imported constant.
 *
 * <h2>Caching</h2>
 * {@link ForgeRegistries#POTIONS}/{@link ForgeRegistries#MOB_EFFECTS} lookups are resolved once,
 * lazily, on first call (mirrors {@code AreaEffectCloudSwirlMixin#resolveTable} — the answer can't
 * change for the rest of this JVM/world once registries are frozen, and by the time any potion is
 * actually drunk/thrown/loaded that's long since happened). Only the three {@link Potion} registry
 * singletons and the resolved {@link MobEffect} are cached — a fresh {@link MobEffectInstance} is
 * built on every {@link #getEffects()} call instead of caching one, because every real vanilla
 * consumer of this getter (potion drink, tipped arrow, splash) copies each returned instance via
 * {@code new MobEffectInstance(...)} before handing it to {@code LivingEntity#addEffect}, which
 * stores the exact object reference it's given and ticks its duration down in place — sharing one
 * cached, mutable {@link MobEffectInstance} across every drinker would let them stomp on each
 * other's remaining duration.
 */
@Mixin(Potion.class)
public abstract class NaturalistForestDasherPotionMixin {

    private static final ResourceLocation FOREST_DASHER_ID =
            new ResourceLocation("naturalist", "forest_dasher");
    private static final ResourceLocation LONG_FOREST_DASHER_ID =
            new ResourceLocation("naturalist", "long_forest_dasher");
    private static final ResourceLocation STRONG_FOREST_DASHER_ID =
            new ResourceLocation("naturalist", "strong_forest_dasher");
    private static final ResourceLocation HEIGHTENED_SENSES_ID =
            new ResourceLocation("mixedblessings", "heightened_senses");

    // {duration ticks, amplifier} per HEIGHTENED_SENSES_PLAN.md §3's mapping table.
    private static final int[] FOREST_DASHER_DURATION_AMPLIFIER = {400, 0};
    private static final int[] LONG_FOREST_DASHER_DURATION_AMPLIFIER = {800, 0};
    private static final int[] STRONG_FOREST_DASHER_DURATION_AMPLIFIER = {400, 1};

    @Nullable
    private static Map<Potion, int[]> forestDasherTable;
    private static boolean resolved;

    /**
     * Built once, on first use, and cached permanently — see the class javadoc's "Caching"
     * section. Naturalist being absent simply leaves the map without that entry (or entirely
     * empty), which reads as "not a Forest Dasher potion" below with no null-check gymnastics.
     */
    private static Map<Potion, int[]> resolveForestDasherTable() {
        if (!resolved) {
            resolved = true;
            Map<Potion, int[]> table = new HashMap<>();
            put(table, FOREST_DASHER_ID, FOREST_DASHER_DURATION_AMPLIFIER);
            put(table, LONG_FOREST_DASHER_ID, LONG_FOREST_DASHER_DURATION_AMPLIFIER);
            put(table, STRONG_FOREST_DASHER_ID, STRONG_FOREST_DASHER_DURATION_AMPLIFIER);
            forestDasherTable = table;
        }
        return forestDasherTable;
    }

    private static void put(Map<Potion, int[]> table, ResourceLocation potionId, int[] durationAmplifier) {
        Potion potion = ForgeRegistries.POTIONS.getValue(potionId);
        if (potion == null) {
            return;
        }
        table.put(potion, durationAmplifier);
    }

    @Inject(method = "getEffects", at = @At("HEAD"), cancellable = true)
    private void buildingBridges$onGetEffects(CallbackInfoReturnable<List<MobEffectInstance>> cir) {
        Potion self = (Potion) (Object) this;
        int[] durationAmplifier = resolveForestDasherTable().get(self);
        if (durationAmplifier == null) {
            return;
        }
        // Master switch (config menu): off = Naturalist's own Speed+Weakness pair, no override.
        if (!com.temog.notminelegacy.buildingbridges.config.toggle.ForestDasherToggle.onShared()) {
            return;
        }
        MobEffect heightenedSenses = ForgeRegistries.MOB_EFFECTS.getValue(HEIGHTENED_SENSES_ID);
        if (heightenedSenses == null) {
            // MixedBlessings absent (or renamed its effect id) — fall through to vanilla's own
            // Speed+Weakness pair rather than returning an empty/broken list.
            return;
        }
        cir.setReturnValue(List.of(new MobEffectInstance(heightenedSenses, durationAmplifier[0], durationAmplifier[1])));
    }
}
