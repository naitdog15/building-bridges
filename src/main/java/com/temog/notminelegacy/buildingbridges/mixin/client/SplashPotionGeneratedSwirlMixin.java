package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

import javax.annotation.Nullable;

import com.temog.notminelegacy.buildingbridges.effectswirl.client.GeneratedSwirlColorLookup;

/**
 * Swaps the colour-tinted effect burst a splash/lingering potion spawns on impact
 * ({@code LevelRenderer#levelEvent}, level-event ids {@value #SPLASH_POTION_BREAK} and
 * {@value #INSTANT_SPLASH_POTION_BREAK}) to the correct generated texture for any covered effect
 * whose colour matches the event's own payload exactly, instead of vanilla's generic tinted
 * {@code ParticleTypes.EFFECT}/{@code ParticleTypes.INSTANT_EFFECT}.
 *
 * <h2>Confirmed against the mapped 1.20.1 vanilla source</h2>
 * {@code LevelRenderer#levelEvent(int, BlockPos, int)}'s {@code case 2002: case 2007:} block
 * (shared by both ids) first spawns 8 {@code ItemParticleOption(ParticleTypes.ITEM,
 * ItemStack(Items.SPLASH_POTION))} "glass shard" particles via the public
 * {@code LevelRenderer#addParticle} entry point, then separately spawns 100
 * {@code ParticleTypes.EFFECT} (event 2002) or {@code ParticleTypes.INSTANT_EFFECT} (event 2007)
 * burst particles by calling the private {@code addParticleInternal(ParticleOptions, boolean,
 * D, D, D, D, D, D)} overload <em>directly</em> — the only other direct call to that exact overload
 * inside {@code levelEvent} is case 2006's dragon-breath burst, which spawns later in the method
 * body, so {@code ordinal = 0} unambiguously selects the splash/lingering burst and never the
 * dragon-breath one. Because the 8 shard particles go through the public {@code addParticle}
 * wrapper (a separate method call, invisible to a mixin scoped to {@code levelEvent}'s own
 * bytecode) rather than a direct {@code addParticleInternal} call, this {@code @WrapOperation}
 * structurally can never touch them — satisfying "only the colour-tinted burst, not the shards"
 * without needing a separate guard for it.
 *
 * <p>Mirrors Particle Effects' own 1.20.1 {@code WorldRendererMixin} splash block (the
 * {@code <=1.21.1}-gated one; the other classes in that reference directory,
 * {@code WorldEventHandlerMixin}/{@code ClientWorldMixin}, are gated to newer versions and don't
 * apply here) — same target, same injection point, same technique: colour read from the
 * level-event's own {@code data} int payload rather than any new networking, looked up against a
 * colour-keyed table. This mixin only ever matters for colours Particle Effects' own lookup treats
 * as a miss, i.e. every {@link GeneratedSwirlColorLookup#lookup covered} colour (see
 * {@code CoveredEffects#hasParticleEffectsTexture}), and is fully independent of whether that mod
 * is installed at all.
 *
 * <h2>Reading the colour: an enclosing-method argument, not a mid-method local</h2>
 * Unlike a tipped arrow (see {@code ArrowGeneratedSwirlMixin}), there is no accessor anywhere that
 * exposes "the colour of the potion that just broke here" — {@code levelEvent}'s own {@code data}
 * parameter is the only place that value exists on the client at all. {@code @Local(argsOnly =
 * true, ordinal = 1)} binds to it by selecting the second {@code int}-typed <em>formal parameter</em>
 * of {@code levelEvent(int type, BlockPos pos, int data)} — {@code type} is ordinal 0, {@code data}
 * is ordinal 1 — which is stable for as long as that signature doesn't change, unlike capturing an
 * arbitrary computed local mid-method by slot position.
 */
@Mixin(LevelRenderer.class)
public abstract class SplashPotionGeneratedSwirlMixin {

    /** {@code LevelRenderer#levelEvent} id for a splash potion breaking. */
    private static final int SPLASH_POTION_BREAK = 2002;
    /** {@code LevelRenderer#levelEvent} id for an (also splash-tagged) instant-effect potion breaking. */
    private static final int INSTANT_SPLASH_POTION_BREAK = 2007;

    @WrapOperation(
        method = "levelEvent",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;addParticleInternal(Lnet/minecraft/core/particles/ParticleOptions;ZDDDDDD)Lnet/minecraft/client/particle/Particle;",
            ordinal = 0
        )
    )
    @Nullable
    private Particle buildingBridges$swapSplashSwirl(
            LevelRenderer instance, ParticleOptions particleoptions, boolean overrideLimiter,
            double x, double y, double z, double dx, double dy, double dz,
            Operation<Particle> original,
            @Local(argsOnly = true, ordinal = 1) int data) {
        if (particleoptions.getType() == ParticleTypes.EFFECT
                || particleoptions.getType() == ParticleTypes.INSTANT_EFFECT) {
            ParticleOptions swap = GeneratedSwirlColorLookup.lookup(data);
            if (swap != null) {
                return original.call(instance, swap, overrideLimiter, x, y, z, dx, dy, dz);
            }
        }
        return original.call(instance, particleoptions, overrideLimiter, x, y, z, dx, dy, dz);
    }
}
