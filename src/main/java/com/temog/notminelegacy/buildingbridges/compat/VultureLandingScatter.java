package com.temog.notminelegacy.buildingbridges.compat;

import com.temog.notminelegacy.buildingbridges.compat.alexsmobs.IAMFlyLandable;
import com.temog.notminelegacy.buildingbridges.config.FlyConfig;
import com.temog.notminelegacy.whatremains.entity.CorpseEntity;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * LB-06 §4.3 / D4's vulture-landing fly scatter — a vulture landing to feed startles nearby
 * corpse flies into a hard flee. Shared by both vulture-feeding goals (Naturalist's
 * {@code NaturalistVultureCorpseGoal} and Alex's Mobs' {@code AMSoulVultureCorpseGoal}) via one
 * hook call each, from the transition edge into {@code VulturePhase.PERCHED} in each goal's own
 * {@code setPhase(VulturePhase)}.
 *
 * <p><b>R2-2 replaced the base plan's design here — this class is the whole of it.</b> The
 * original plan built a separate AM-importing {@code CorpseFlyScatter} class plus a
 * {@code @Nullable} static hook installed at registration time from the Alex's-Mobs-gated block
 * in {@code BuildingBridges}, so that {@code NaturalistVultureCorpseGoal} — which must classload
 * fine with Naturalist installed and Alex's Mobs ABSENT — never touched an AM import. The
 * adversarial review found that whole apparatus unnecessary: {@link IAMFlyLandable} is
 * <b>not</b> an Alex's Mobs type. It is a BuildingBridges-owned interface whose entire runtime
 * signature is vanilla {@link Entity}, so referencing it classloads nothing from Alex's Mobs at
 * all. That collapses this feature down to CLAUDE.md's inter-module switchboard preference #1
 * ("no class reference at all — look the other module's content up by registry name"): this
 * class matches candidates against a private {@code "alexsmobs:fly"} {@link ResourceLocation}
 * literal instead of an {@code instanceof EntityFly} check, so it has ZERO Alex's Mobs imports
 * and both vulture goals may call it <b>directly and unconditionally</b> — no gate, no hook, no
 * indirection needed. With Alex's Mobs absent, nothing in the scan below ever matches that id
 * and the loop is a harmless no-op. With it present, {@code AMFlyLandedStateMixin} — the only
 * class that ever implements {@link IAMFlyLandable}, and itself only applied when Alex's Mobs is
 * loaded — makes the {@code instanceof IAMFlyLandable} check true for exactly the entities the
 * id match already picked out, so the panic request only ever reaches a real corpse fly.
 *
 * <p><b>One {@code getEntitiesOfClass} scan per landing, not a per-tick cost.</b> Same
 * justification {@code AMFlyHitPanicMixin} already documents for its own neighbour-panic scan:
 * a vulture actually completing a landing (see either goal's {@code completeLanding()}) is a
 * rare, discrete event, not something evaluated every server tick, so one AABB entity query here
 * is not worth avoiding or caching.
 *
 * <p><b>Fires on the transition edge only, never per-tick while PERCHED.</b> Both vulture goals
 * are responsible for guarding their call into this class so it runs exactly once per landing
 * episode — see each goal's own {@code setPhase(VulturePhase)}. Firing on every tick spent
 * PERCHED would mean a fled fly could never successfully return and re-land while the vulture
 * keeps feeding, directly contradicting D4 ("burst flee on landing; flies return and re-land
 * normally even with the vulture still perched; each new landing re-triggers"). There is
 * deliberately no matching "a vulture is present" suppression added to the fly's own landing
 * goal either — see {@code AMFlyCorpseAttractionGoal}'s javadoc; D4 explicitly forbids any
 * landing suppression on that side.
 */
public final class VultureLandingScatter {

    private VultureLandingScatter() {}

    /**
     * Mirrors Alex's Mobs' own registry id for its corpse-fly entity, {@code alexsmobs:fly}, as
     * a private literal rather than an import of any AM constant — the module-dependency
     * switchboard rule (CLAUDE.md) applies to registry ids exactly as it does to classes: this
     * mirror is what lets this class exist with zero Alex's Mobs coupling at all.
     */
    private static final ResourceLocation FLY_ENTITY_ID = new ResourceLocation("alexsmobs", "fly");

    /**
     * Startles every corpse-attracted fly within {@link FlyConfig#VULTURE_LANDING_SCATTER_RADIUS}
     * of {@code corpse} into a hard panic naming {@code vulture} as the thing to flee from.
     *
     * <p>Server-side only — mirrors {@link IAMFlyLandable}'s own javadoc, which documents the
     * panic-request channel this hands off to as a purely server-side signal, never read
     * client-side. A no-op when {@link FlyConfig#VULTURE_LANDING_SCATTER_ENABLED} is false, when
     * {@code corpse} is null (defensive only — neither current caller can actually reach this
     * with a null corpse, since both only call it from inside their own landing-completion path,
     * which has already validated the corpse non-null by that point), or — the common case
     * whenever Alex's Mobs isn't installed at all — when nothing in range matches
     * {@link #FLY_ENTITY_ID}.
     */
    public static void onVultureLanded(LivingEntity vulture, @Nullable CorpseEntity corpse) {
        if (corpse == null) {
            return;
        }
        Level level = vulture.level();
        if (level.isClientSide) {
            return;
        }
        if (!FlyConfig.bridgeEnabled() || !FlyConfig.VULTURE_LANDING_SCATTER_ENABLED.get()) {
            return;
        }

        double radius = FlyConfig.VULTURE_LANDING_SCATTER_RADIUS.get();
        AABB scanBox = corpse.getBoundingBox().inflate(radius);
        List<Entity> candidates = level.getEntitiesOfClass(Entity.class, scanBox,
                candidate -> FLY_ENTITY_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(candidate.getType())));
        for (Entity candidate : candidates) {
            if (candidate instanceof IAMFlyLandable landable) {
                landable.buildingbridges$requestPanic(vulture);
            }
        }
    }
}
