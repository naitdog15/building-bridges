package com.temog.notminelegacy.buildingbridges.mixin.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;

import com.temog.notminelegacy.buildingbridges.client.EntityEffectVisualClientCache;
import com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsSwapBridge;
import com.temog.notminelegacy.buildingbridges.effectswirl.CoveredEffects;
import com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlOptions;

/**
 * Makes every simultaneously-active status effect render its own Particle Effects texture instead
 * of collapsing to a single blended vanilla swirl.
 *
 * <h2>The underlying mechanism</h2>
 * Vanilla has no concept of a per-effect particle. {@code LivingEntity#tickEffects} spawns at most
 * <em>one</em> {@code ParticleTypes.ENTITY_EFFECT} / {@code AMBIENT_ENTITY_EFFECT} per tick, tinted
 * with a single synced {@code DATA_EFFECT_COLOR_ID} that {@code PotionUtils#getColor(Collection)}
 * produced by averaging every visible effect's colour weighted by amplifier:
 * <pre>
 *     f = f / (float)j * 255.0F; ... return (int)f &lt;&lt; 16 | (int)f1 &lt;&lt; 8 | (int)f2;
 * </pre>
 * Particle Effects reverses that: it registers a textured particle type per vanilla effect and
 * looks it up by colour, {@code COLOR_TO_PARTICLES_MAP.get(colorWithoutAlpha)}. A blend of two or
 * more effects is a colour that belongs to no registered effect (and, unless it happens to match a
 * vanilla multi-effect potion such as Turtle Master, no registered potion either), so the lookup
 * misses and their code takes its documented fallback:
 * <pre>
 *     List&lt;ParticleOptions&gt; list = ParticleEffectsManager.getParticleEffects(...);
 *     if (list == null) { return markDebugData(14, originalCall); }   // plain vanilla swirl
 * </pre>
 * That is the reported "2+ effects reverts to the vanilla swirl". It is a structural consequence
 * of vanilla only ever emitting one blended particle, not a defect in their arithmetic.
 *
 * <p>Their 1.20.1 {@code LivingEntityMixin} does try to compensate, by overriding the blended
 * colour with the colour of one randomly picked entry of {@code getActiveEffectsMap().keySet()}.
 * That helps, but it is still one particle per tick (so only ever one effect's texture is on
 * screen at a time), and the pick is taken from <em>all</em> effects rather than the visible ones,
 * so a deliberately-invisible or non-{@code minecraft} effect — e.g. our {@code remnantstars:blight}
 * — can win the roll and drop that tick back to a vanilla swirl anyway.
 *
 * <h2>What this does</h2>
 * Injects immediately before vanilla's single {@code Level#addParticle} call, cancels it, and
 * instead emits one swirl per <em>visible</em> active effect, each carrying that effect's own pure
 * colour rather than the blend. Each spawn is bracketed by
 * {@link ParticleEffectsSwapBridge#beginSwap(ParticleOptions)} /
 * {@link ParticleEffectsSwapBridge#endSwap()} so Particle Effects' own colour-&gt;particle registry
 * resolves the texture; effects it has no texture for fall through to its own vanilla-swirl branch
 * automatically, tinted correctly for that single effect.
 *
 * <h3>No double spawn</h3>
 * The injection point is the {@code Level#addParticle} instruction itself, and the whole method
 * ends there, so {@code ci.cancel()} means vanilla's blended particle is never spawned and
 * Particle Effects' {@code @WrapOperation} around that same instruction is never entered. Our own
 * {@code addParticle} calls live in this merged handler method, not in {@code tickEffects}, and
 * their wrapper is scoped to {@code method = "tickEffects"}, so it cannot re-enter and re-handle
 * them either. We cancel only on the paths where we have actually taken over; every early return
 * below leaves vanilla's call — and therefore their wrapper — to run exactly as it does today.
 *
 * <h3>Blight</h3>
 * {@code remnantstars:blight} is forced to {@code isVisible() == false} by
 * {@code remnantstars.mixin.common.BlightEffectVisibilityMixin} because it emits its own particle
 * server-side. The visibility filter here is the same predicate vanilla's colour blend uses, so
 * Blight contributes no swirl and is never double-handled — and, unlike Particle Effects' random
 * pick, it can no longer steal a tick's particle from a visible effect.
 *
 * <h3>Bespoke-particle effects in general (Masquerade, Vertigo, Immobilized, and the config
 * denylist)</h3>
 * Blight and Immobilized additionally get an {@code isVisible()}-override mixin apiece
 * ({@code BlightEffectVisibilityMixin}, {@code ImmobilizedEffectVisibilityMixin}); Masquerade and
 * Vertigo do not — their own known application sites already construct the instance with
 * {@code visible = false}. Rather than add a third mixin of that shape (unsafe: it would corrupt
 * the {@code ShowParticles} NBT tag on save/reload, see {@code GeneratedSwirlColorHandler}'s
 * javadoc for the full mechanics), every instance reaching this method is additionally checked
 * against {@link CoveredEffects#hasBespokeParticles} — the built-in four plus the user's own
 * denylist — and skipped outright, in both branches below, regardless of what
 * {@code instance.isVisible()} happened to answer. This is what actually closes the "already has
 * its own particle art but still gets a generic swirl on top" bug for effects with no override
 * mixin: {@code isVisible()} alone only protects an effect while every application site remembers
 * to pass {@code visible = false}; {@code hasBespokeParticles} protects it unconditionally, and
 * extends automatically to any future effect the user denylists for the same reason.
 *
 * <h3>Generated-swirl substitution (fully client-side, no networking)</h3>
 * This same injection point is also where a <em>covered</em> effect (see {@link CoveredEffects}) —
 * a non-{@code minecraft} effect Particle Effects structurally can never texture itself — gets its
 * generated swirl instead of a Particle Effects texture or a vanilla blend. For each visible active
 * instance whose effect {@link CoveredEffects#isCovered is covered}, this spawns a
 * {@code buildingbridges:generated_effect_swirl} particle (see {@code GeneratedSwirlOptions} /
 * {@code GeneratedSwirlParticle}) directly via {@link Level#addParticle}, entirely client-side —
 * there is no server component to this feature at all, matching the fact that Particle Effects
 * itself (the mod this whole feature only ever activates alongside) is client-side-only too.
 * Covered instances are pulled out of the {@code visible} list before the Particle-Effects-swap
 * loop below runs, so a covered effect is never also handed to
 * {@link ParticleEffectsSwapBridge} — there is nothing productive for that bridge to do with an
 * effect Particle Effects was never going to recognise anyway. (Bespoke-particle instances are
 * pulled even earlier, before either list, per the section above — they never reach the covered
 * check at all.) Whenever at least one covered swirl was spawned this tick, the injection cancels
 * vanilla's call unconditionally (not just when the swap bridge resolved) — vanilla's single
 * blended particle would otherwise still fire and either double up on top of our replacement or,
 * worse, render using a colour blend that (absent the suppression this feature used to do
 * server-side, deleted when this substitution became client-side-only) now includes the covered
 * effect's own colour. {@code events.GeneratedSwirlColorHandler} was reintroduced for a narrower,
 * unrelated reason (see the section above) — it excludes bespoke-particle effects only, not the
 * generated-swirl covered set, so this particular gap is unchanged by it.
 *
 * <h4>Ordinary (non-player, non-mount) mobs</h4>
 * The real-instance path above covers the local player and their mount. Ordinary mobs instead use
 * BuildingBridges' identity/ambience relay described below, then perform the same covered-effect
 * classification locally so the server never needs Particle Effects awareness.
 *
 * <h3>Cost</h3>
 * Runs only on the client, only when vanilla had already decided to emit a particle this tick
 * (this is inside its {@code if (flag && i > 0)} branch), and returns after one
 * {@code Collection#size} check for the overwhelmingly common empty case. Note that the client's
 * {@code activeEffects} map is only populated for the local player, players' mounts and entities
 * whose effects were explicitly synced — vanilla never sends {@code ClientboundUpdateMobEffectPacket}
 * for ordinary mobs — so for a potion-affected mob {@code getActiveEffects()} alone finds nothing.
 *
 * <h3>Ordinary mobs (BuildingBridges' own sync)</h3>
 * For a non-player entity with no client-side effect instances, this falls back to
 * {@link EntityEffectVisualClientCache#get(int)} — registry integer ids plus ambience flags that
 * BuildingBridges pushes to tracking players whenever a mob's visible-effect snapshot changes
 * server-side (see {@code events.EntityEffectVisualSyncTracker} /
 * {@code network.EntityEffectVisualsPacket}). The client resolves ids and colours locally. If any
 * id cannot be resolved, this tick is left completely to vanilla/Particle Effects rather than
 * cancelling and dropping a swirl.
 *
 * <p>Priority is pinned below Particle Effects' default (1000) so this mixin is applied first and
 * its injection point still sees the raw {@code Level#addParticle} instruction, before their
 * {@code @WrapOperation} relocates it out of {@code tickEffects}.
 */
@Mixin(value = LivingEntity.class, priority = 400)
public abstract class ParticleEffectsMultiEffectParticleMixin {

    @Inject(
        method = "tickEffects",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
        ),
        cancellable = true
    )
    private void buildingBridges$spawnPerEffectParticles(CallbackInfo ci) {
        LivingEntity self = (LivingEntity) (Object) this;
        Level level = self.level();
        if (!level.isClientSide) {
            return;
        }

        Collection<MobEffectInstance> active = self.getActiveEffects();
        if (active.isEmpty()) {
            // Ordinary mobs: vanilla only supplies the blended colour, so use BuildingBridges'
            // identity/ambience snapshot. Players are deliberately excluded from this relay.
            if (self instanceof Player) {
                return;
            }

            Map<Integer, Boolean> syncedEffects =
                    EntityEffectVisualClientCache.get(self.getId());
            if (syncedEffects == null || syncedEffects.isEmpty()) {
                return;
            }

            List<SyncedEffectVisual> covered = new ArrayList<>(syncedEffects.size());
            List<SyncedEffectVisual> uncovered = new ArrayList<>(syncedEffects.size());
            for (Map.Entry<Integer, Boolean> entry : syncedEffects.entrySet()) {
                MobEffect effect = BuiltInRegistries.MOB_EFFECT.byId(entry.getKey());
                if (effect == null) {
                    // Registry mismatch/stale id: resolve everything before spawning anything,
                    // then leave vanilla intact instead of taking over and dropping an entry.
                    return;
                }
                ResourceLocation effectId = BuiltInRegistries.MOB_EFFECT.getKey(effect);
                if (effectId == null) {
                    return;
                }
                if (CoveredEffects.hasBespokeParticles(effect)) {
                    // Already draws its own particles (see CoveredEffects#hasBespokeParticles) —
                    // must never also receive a generic swirl here, covered or not. Server-side
                    // sync already filters on isVisible(), so this normally never fires; it exists
                    // for the same reason GeneratedSwirlColorHandler does: a stray application site
                    // that leaves the instance visible would otherwise reach this far.
                    continue;
                }

                SyncedEffectVisual visual = new SyncedEffectVisual(
                        effectId, effect, Boolean.TRUE.equals(entry.getValue()));
                if (CoveredEffects.isCovered(effect)) {
                    covered.add(visual);
                } else {
                    uncovered.add(visual);
                }
            }

            if (covered.isEmpty() && uncovered.isEmpty()) {
                // Every synced entry this tick was a bespoke-particle effect filtered out above —
                // nothing left for this mixin to add. Hand the tick back rather than cancelling a
                // vanilla particle we have nothing to replace (mirrors the "never cancel-and-drop"
                // philosophy below for an unresolvable registry entry).
                return;
            }

            if (covered.isEmpty() && uncovered.size() == 1) {
                // The normal single-colour vanilla/PE path is already correct.
                return;
            }

            boolean swapAvailable = ParticleEffectsSwapBridge.isSwapAvailable();
            if (covered.isEmpty() && !swapAvailable) {
                // Preserve the existing uncovered-only multi-effect fallback: it takes over only
                // when Particle Effects can perform its per-colour swap.
                return;
            }

            for (SyncedEffectVisual visual : covered) {
                GeneratedSwirlOptions options = new GeneratedSwirlOptions(
                        visual.effectId(), visual.effect().getColor(), visual.ambient());
                level.addParticle(options,
                        self.getRandomX(0.5D), self.getRandomY(), self.getRandomZ(0.5D),
                        0.0D, 0.0D, 0.0D);
            }

            for (SyncedEffectVisual visual : uncovered) {
                int color = visual.effect().getColor();
                double red = (double) (color >> 16 & 255) / 255.0D;
                double green = (double) (color >> 8 & 255) / 255.0D;
                double blue = (double) (color & 255) / 255.0D;

                ParticleOptions type = visual.ambient()
                        ? ParticleTypes.AMBIENT_ENTITY_EFFECT
                        : ParticleTypes.ENTITY_EFFECT;
                if (swapAvailable) {
                    ParticleEffectsSwapBridge.beginSwap(type);
                    try {
                        level.addParticle(type,
                                self.getRandomX(0.5D), self.getRandomY(), self.getRandomZ(0.5D),
                                red, green, blue);
                    } finally {
                        ParticleEffectsSwapBridge.endSwap();
                    }
                } else {
                    // A covered entry already forced takeover, so every uncovered entry still
                    // receives its own correctly tinted plain swirl when PE swapping is absent.
                    level.addParticle(type,
                            self.getRandomX(0.5D), self.getRandomY(), self.getRandomZ(0.5D),
                            red, green, blue);
                }
            }

            ci.cancel();
            return;
        }

        List<MobEffectInstance> visible = null;
        List<MobEffectInstance> covered = null;
        for (MobEffectInstance instance : active) {
            MobEffect effect = instance.getEffect();
            if (!instance.isVisible() || effect == null) {
                continue;
            }
            if (CoveredEffects.hasBespokeParticles(effect)) {
                // Already draws its own particles (see CoveredEffects#hasBespokeParticles) — must
                // never also fall into the "visible" bucket below and get a plain/PE-swapped swirl
                // on top of it. Reaching isVisible() == true here at all would mean some
                // application site left the instance visible; skip regardless rather than trusting
                // that can't happen.
                continue;
            }
            if (CoveredEffects.isCovered(effect)) {
                if (covered == null) {
                    covered = new ArrayList<>(active.size());
                }
                covered.add(instance);
                continue;
            }
            if (visible == null) {
                visible = new ArrayList<>(active.size());
            }
            visible.add(instance);
        }

        boolean spawnedCovered = false;
        if (covered != null) {
            for (MobEffectInstance instance : covered) {
                spawnGeneratedSwirl(level, self, instance);
            }
            spawnedCovered = true;
        }

        if (visible == null) {
            // No Particle-Effects-eligible effects. If a covered effect already took over this
            // tick's single addParticle call, still cancel it below; otherwise there was nothing
            // for this mixin to do at all, exactly as before this feature existed.
            if (spawnedCovered) {
                ci.cancel();
            }
            return;
        }

        boolean swapAvailable = ParticleEffectsSwapBridge.isSwapAvailable();
        if (!swapAvailable && !spawnedCovered) {
            // Neither a covered swirl nor a Particle Effects re-texture is possible this tick —
            // hand back to vanilla's single blended particle exactly as before this feature existed.
            return;
        }

        for (MobEffectInstance instance : visible) {
            MobEffect effect = instance.getEffect();
            int color = effect.getColor();
            double red = (double) (color >> 16 & 255) / 255.0D;
            double green = (double) (color >> 8 & 255) / 255.0D;
            double blue = (double) (color & 255) / 255.0D;

            // Per-effect ambience rather than vanilla's all-or-nothing synced flag: a beacon
            // effect keeps its faded ambient swirl even while a drunk potion is also running.
            ParticleOptions type = instance.isAmbient()
                    ? ParticleTypes.AMBIENT_ENTITY_EFFECT
                    : ParticleTypes.ENTITY_EFFECT;

            // A covered effect already forced a takeover of this tick's single vanilla call, so a
            // non-covered effect must render even without Particle Effects' own re-texturing —
            // otherwise it would simply vanish instead of falling back to its own plain swirl.
            if (swapAvailable) {
                ParticleEffectsSwapBridge.beginSwap(type);
                try {
                    level.addParticle(type,
                            self.getRandomX(0.5D), self.getRandomY(), self.getRandomZ(0.5D),
                            red, green, blue);
                } finally {
                    ParticleEffectsSwapBridge.endSwap();
                }
            } else {
                level.addParticle(type,
                        self.getRandomX(0.5D), self.getRandomY(), self.getRandomZ(0.5D),
                        red, green, blue);
            }
        }

        ci.cancel();
    }

    private record SyncedEffectVisual(
            ResourceLocation effectId, MobEffect effect, boolean ambient) {}

    /**
     * Spawns the client-side generated swirl for one covered, visible effect instance. Position
     * mirrors vanilla's own placement ({@link LivingEntity#getRandomX}/{@code getRandomY}/
     * {@code getRandomZ}) exactly like the Particle-Effects-swap loop above; the trailing three
     * "speed" arguments are unused by {@code GeneratedSwirlParticle.Provider} (colour comes from the
     * options themselves, see {@code GeneratedSwirlOptions}), so zero is passed for all three.
     */
    private static void spawnGeneratedSwirl(Level level, LivingEntity entity, MobEffectInstance instance) {
        MobEffect effect = instance.getEffect();
        ResourceLocation effectId = ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (effectId == null) {
            // CoveredEffects.isCovered(effect) already resolved a registry key for this exact
            // object to answer true; a null key here would mean the registry changed underneath
            // us mid-tick, which cannot happen — kept as a defensive no-op rather than an assert.
            return;
        }
        GeneratedSwirlOptions options =
                new GeneratedSwirlOptions(effectId, effect.getColor(), instance.isAmbient());
        level.addParticle(options,
                entity.getRandomX(0.5D), entity.getRandomY(), entity.getRandomZ(0.5D),
                0.0D, 0.0D, 0.0D);
    }
}
