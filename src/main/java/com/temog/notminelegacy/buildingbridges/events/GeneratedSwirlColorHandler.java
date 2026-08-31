package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.effectswirl.CoveredEffects;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraftforge.event.entity.living.PotionColorCalculationEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Keeps vanilla's own synced potion-swirl colour/ambience from ever including an effect that
 * already draws its own bespoke particles elsewhere in this repository — see
 * {@link CoveredEffects#hasBespokeParticles} for the exact set (the four built-in ambient emitters
 * plus anything the user's own config denylist adds).
 *
 * <h2>Why this exists even though {@code isVisible()} normally already excludes these effects</h2>
 * Every known application site for the four built-in bespoke effects constructs their
 * {@link MobEffectInstance} with {@code visible = false}, and {@link PotionUtils#getColor}
 * already ignores non-visible instances when it blends the colour {@link LivingEntity}
 * recomputes every time its active effects change — so in the overwhelmingly common case this
 * handler's early-return means it changes nothing and costs one cheap scan. The problem this class
 * actually guards against is any OTHER, not-yet-audited path that grants the same effect without
 * remembering to pass {@code visible = false} — e.g. a bridge helper that reaches for a short
 * {@code MobEffectInstance} constructor (which defaults to visible), an {@code /effect give}
 * command, or a future feature nobody has checked against this rule yet. When that happens, the
 * stray visible instance's colour would otherwise blend straight into vanilla's synced swirl and
 * reintroduce the exact double-particle bug this class exists to prevent — a generic tinted swirl
 * layered on top of, not instead of, the bespoke effect's own emitter.
 *
 * <h2>Why this is a {@link PotionColorCalculationEvent} handler and NOT another
 * {@code isVisible()} override</h2>
 * {@code remnantstars.mixin.common.BlightEffectVisibilityMixin} and
 * {@code buildingbridges.mixin.common.ImmobilizedEffectVisibilityMixin} take exactly that shortcut
 * for their own one effect apiece, and it is latently unsafe: {@link MobEffectInstance}'s NBT
 * serialisation writes the {@code ShowParticles} tag by calling {@code isVisible()} itself, so an
 * override that unconditionally answers {@code false} bakes that lie into the save file — the
 * instance's REAL {@code visible} field could be {@code true} the entire time and nobody would
 * know, until a reload reads {@code ShowParticles} straight back into the field and silently makes
 * the override's lie permanent. This handler never touches {@code isVisible()}, the {@code visible}
 * field, or anything that gets saved — it only ever rewrites the transient, recomputed-on-every-
 * change {@code DATA_EFFECT_COLOR_ID} / {@code DATA_EFFECT_AMBIENCE_ID} entity data that
 * {@code LivingEntity#updateInvisibilityStatus} produces fresh each time, which is exactly what
 * this Forge event exists to let mods adjust. Do not extend the mixin pattern to more effects;
 * extend {@link CoveredEffects#hasBespokeParticles} instead and this handler picks it up for free.
 *
 * <p>Registered via {@link Mod.EventBusSubscriber} rather than a manual
 * {@code MinecraftForge.EVENT_BUS.register(...)} call from {@code BuildingBridges}' constructor
 * (contrast {@code EntityEffectVisualSyncTracker}): this class holds no lifecycle state of its own
 * — nothing to clear on server stop, no per-entity bookkeeping — so a manual call site would add
 * nothing a plain annotation doesn't already say.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GeneratedSwirlColorHandler {

    private GeneratedSwirlColorHandler() {}

    /**
     * {@link EventPriority#LOW} so this runs after any other mod's own adjustment to the same
     * event — this handler's job is to have the final say on whether a bespoke-particle effect's
     * colour leaked into the blend, not to pre-empt some other legitimate change to it.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPotionColorCalculation(PotionColorCalculationEvent event) {
        if (event.getEntity().level().isClientSide) {
            // Defensive only: vanilla posts this event from a single call site that already sits
            // behind its own "not client side" guard, so this branch is not expected to run today.
            // Kept in case a future mod (or a future vanilla refactor) posts it from elsewhere.
            return;
        }

        Collection<MobEffectInstance> effects = event.getEffects();
        boolean anyBespoke = false;
        for (MobEffectInstance instance : effects) {
            if (CoveredEffects.hasBespokeParticles(instance.getEffect())) {
                anyBespoke = true;
                break;
            }
        }
        if (!anyBespoke) {
            // Zero footprint in the overwhelmingly common case: nothing to exclude, so leave
            // vanilla's own computed colour/ambience exactly as every other mod already saw it.
            return;
        }

        List<MobEffectInstance> withoutBespoke = new ArrayList<>(effects.size());
        for (MobEffectInstance instance : effects) {
            if (!CoveredEffects.hasBespokeParticles(instance.getEffect())) {
                withoutBespoke.add(instance);
            }
        }

        if (withoutBespoke.isEmpty()) {
            // PotionUtils.getColor(Collection) special-cases an EMPTY collection to 3694022
            // (water-blue) rather than 0 — that sentinel means "no potion item," not "no visible
            // effect," and would be wrong here: every effect on this entity was a bespoke one we
            // just filtered out, so there is nothing left for vanilla to show at all.
            event.setColor(0);
            event.shouldHideParticles(false);
            return;
        }

        event.setColor(PotionUtils.getColor(withoutBespoke));
        event.shouldHideParticles(LivingEntity.areAllEffectsAmbient(withoutBespoke));
    }
}
