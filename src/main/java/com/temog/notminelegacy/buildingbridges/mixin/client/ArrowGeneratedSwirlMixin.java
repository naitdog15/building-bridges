package com.temog.notminelegacy.buildingbridges.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;

import com.temog.notminelegacy.buildingbridges.effectswirl.client.GeneratedSwirlColorLookup;

/**
 * Swaps a tipped arrow's trailing swirl (embedded-in-block and in-flight, both routed through
 * {@code Arrow#makeParticle}) to the correct generated texture for any covered effect whose colour
 * matches {@link Arrow#getColor()} exactly, instead of vanilla's generic tinted
 * {@code ParticleTypes.ENTITY_EFFECT}.
 *
 * <h2>The gap this closes</h2>
 * A tipped arrow syncs only a single blended {@code DATA_EFFECT_COLOR_ID} int
 * ({@code Arrow#defineSynchedData} / {@code Arrow#updateColor}, via
 * {@code PotionUtils#getColor(Collection)}) — never the effect(s) it actually carries. There is no
 * per-instance data here at all, unlike the local-player/mount path
 * {@code ParticleEffectsMultiEffectParticleMixin} already covers, so an arrow tipped with a covered
 * effect renders with vanilla's plain swirl for every observer, including the shooter, without this
 * mixin.
 *
 * <p>Particle Effects' own 1.20.1 {@code ArrowEntityMixin} (see
 * {@code reference/Particle-Effects-master/src/main/java/net/lopymine/pe/mixin/ArrowEntityMixin.java})
 * performs the identical colour-keyed swap for the vanilla colours it has textures for, at this
 * exact injection point. This mixin only ever matters for the colours their lookup already treats
 * as a miss (Particle Effects' own {@code COLOR_TO_PARTICLES_MAP.get} returning empty/null) — i.e.
 * every {@link GeneratedSwirlColorLookup#lookup covered} colour, since Particle Effects
 * structurally never ships an entry for a non-{@code minecraft} effect (see
 * {@code CoveredEffects#hasParticleEffectsTexture}). Fully independent of whether that mod is
 * installed at all.
 *
 * <h2>Colour source: the arrow's own accessor, not a captured local</h2>
 * Particle Effects' own mixin instead captures {@code makeParticle}'s local {@code int color}
 * variable by ordinal position ({@code @Local(ordinal = 1)}), which only works because that local
 * happens to sit at slot 1 among int-typed locals in the current compiled bytecode — a detail that
 * silently breaks if the method body is ever recompiled with the locals reordered. {@link Arrow}
 * exposes that exact same value through a stable public accessor, {@link Arrow#getColor()}
 * (backed by the synced {@code ID_EFFECT_COLOR} data), so this mixin reads it directly instead of
 * depending on local-variable slot layout at all.
 *
 * <h2>Why only {@code ParticleTypes.ENTITY_EFFECT}</h2>
 * {@code makeParticle} only ever spawns that one particle type (guarded by
 * {@code this.getColor() != -1}); the type check below is a defensive, self-documenting guard
 * against a future vanilla change reusing this exact call site for something else, matching the
 * same defensive type check {@code AreaEffectCloudSwirlMixin} already uses at its own redirect.
 */
@Mixin(Arrow.class)
public abstract class ArrowGeneratedSwirlMixin {

    @WrapOperation(
        method = "makeParticle",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"
        )
    )
    private void buildingBridges$swapArrowSwirl(Level level, ParticleOptions particleoptions,
                                                 double x, double y, double z,
                                                 double dx, double dy, double dz,
                                                 Operation<Void> original) {
        if (particleoptions.getType() == ParticleTypes.ENTITY_EFFECT) {
            int color = ((Arrow) (Object) this).getColor();
            if (color != -1) {
                ParticleOptions swap = GeneratedSwirlColorLookup.lookup(color);
                if (swap != null) {
                    original.call(level, swap, x, y, z, dx, dy, dz);
                    return;
                }
            }
        }
        original.call(level, particleoptions, x, y, z, dx, dy, dz);
    }
}
