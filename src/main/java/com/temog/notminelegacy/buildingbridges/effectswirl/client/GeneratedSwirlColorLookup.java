package com.temog.notminelegacy.buildingbridges.effectswirl.client;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.effectswirl.CoveredEffects;
import com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlOptions;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Color-keyed generated-swirl substitution for the two vanilla spawn sites that only ever carry a
 * color, never a real effect identity: a splash-potion break burst
 * ({@code SplashPotionGeneratedSwirlMixin}) and a tipped arrow's trail
 * ({@code ArrowGeneratedSwirlMixin}). Both read an already-client-available RGB value (a
 * level-event payload int, or a synced arrow color) and look it up against a color table — never
 * against a real {@code MobEffectInstance}, because neither spawn site carries one. This class is
 * that shared, generalized table: every {@link CoveredEffects#isCovered covered} effect's own
 * {@link MobEffect#getColor()}, mapped to the {@link GeneratedSwirlOptions} that would render for
 * it (ROUTE_PLAN §13.2).
 *
 * <h2>Why {@code mixin/common/AreaEffectCloudSwirlMixin} does NOT use this class</h2>
 * A lingering-potion cloud looks like the same kind of color-only site at first glance, but it
 * isn't: {@code AreaEffectCloudSwirlMixin} resolves server-side, inside {@code setPotion}/
 * {@code addEffect}, where the cloud's real {@link MobEffectInstance} list is genuinely available
 * (that mixin exists specifically because the client-side color/identity approaches this class's
 * technique resembles were both found to never actually fire in-game — see that class's own
 * javadoc). Resolving by real identity there is strictly better than color-matching would be, so
 * it constructs its own {@link GeneratedSwirlOptions} directly from {@code CoveredEffects.isCovered}
 * rather than going through this lookup at all. This class exists only for the two sites that
 * truly have no better option than color.
 *
 * <h2>Why the config-respecting {@code covered} set, not the broader {@code eligible} one</h2>
 * {@link CoveredEffects#isGenerationEligible} answers "has Particle Effects left this effect
 * untextured" and ignores the master switch and user denylist entirely, because client art
 * generation must be preparable independently of any one server's configuration. Substitution here
 * is the opposite: it is live, in-world behavior, so it must honor exactly what
 * {@code ParticleEffectsMultiEffectParticleMixin}'s real-instance path already honors. Using
 * {@code eligible} instead of {@link CoveredEffects#isCovered covered} would let a disabled or
 * denylisted effect keep showing its generated swirl on splashes/arrows even though the master
 * switch or denylist has turned it off everywhere else — a config that looks obeyed but silently
 * isn't for these two cosmetic paths.
 *
 * <h2>Collision policy — never guess</h2>
 * A splash/arrow color is the <em>only</em> information available at these two spawn sites; there
 * is no {@code MobEffectInstance} to disambiguate with. If more than one registered
 * {@link MobEffect} — covered, vanilla, or built-in-denylisted — shares the exact same
 * {@link MobEffect#getColor()}, this class cannot tell which one actually produced that color, so
 * neither is substituted for it. Showing a specific but potentially wrong custom texture would be
 * a worse regression than falling back to vanilla's correct (if generic) tinted swirl. Every
 * dropped color is reported once, in a single aggregated warning per table build — never per
 * particle spawn, which would spam the log every time the ambiguous color is spawned in-world.
 *
 * <p>{@link #dropAmbiguousColors} is the shared implementation of that policy — public so any
 * future color-keyed lookup in this package can reuse it — and is registry-wide (checks every
 * {@code ForgeRegistries.MOB_EFFECTS} entry, not just the caller's own candidates, because a
 * covered effect can just as easily collide with a vanilla or built-in-denylisted color as with
 * another covered one).
 */
public final class GeneratedSwirlColorLookup {
    private static final Logger LOGGER = LogUtils.getLogger();

    @Nullable
    private static Map<Integer, ParticleOptions> table;
    private static boolean resolved;

    @Nullable
    private static Map<Integer, List<ResourceLocation>> colorCensus;
    private static boolean censusResolved;

    private GeneratedSwirlColorLookup() {}

    /**
     * Returns the generated swirl standing in for a bare RGB value already available at one of
     * the two color-only spawn sites, or {@code null} when that color has no safe substitution
     * (uncovered, or dropped by the collision guard above).
     */
    @Nullable
    public static ParticleOptions lookup(int colorRgb) {
        return resolveTable().get(colorRgb & 0xFFFFFF);
    }

    /**
     * Built once, on first use, and cached permanently — same reasoning as
     * {@code AreaEffectCloudSwirlMixin#resolveTable}: this can only run from a live client spawn
     * site, by which point every mod's registries are long frozen, so the answer can never change
     * for the rest of this JVM/world.
     */
    private static Map<Integer, ParticleOptions> resolveTable() {
        if (!resolved) {
            resolved = true;
            Map<Integer, ParticleOptions> candidates = new HashMap<>();
            for (ResourceLocation id : CoveredEffects.sortedEligibleIds()) {
                MobEffect effect = ForgeRegistries.MOB_EFFECTS.getValue(id);
                if (effect == null || !CoveredEffects.isCovered(effect)) {
                    continue;
                }
                int color = effect.getColor() & 0xFFFFFF;
                candidates.put(color, new GeneratedSwirlOptions(id, effect.getColor(), false));
            }
            table = dropAmbiguousColors(candidates, "GeneratedSwirlColorLookup");
        }
        return table;
    }

    /**
     * Filters a candidate color table down to only the colors exactly one registered
     * {@link MobEffect} owns, logging a single aggregated warning for whatever gets dropped.
     *
     * <p>Shared, rather than duplicated, so both this class's dynamic covered-set table and
     * {@code AreaEffectCloudSwirlMixin}'s four hardcoded entries are protected by the identical
     * check: a candidate color survives only if the registry-wide census below (every effect in
     * {@code ForgeRegistries.MOB_EFFECTS}, not just the caller's own candidates) shows exactly one
     * owner for it.
     *
     * @param candidates  candidate color (masked to 24-bit RGB) to the options that color would
     *                    resolve to if kept
     * @param logContext  short label for the calling table, folded into the single aggregated
     *                    warning if any colors are dropped
     * @return an immutable copy of {@code candidates} with every colliding color removed
     */
    public static Map<Integer, ParticleOptions> dropAmbiguousColors(
            Map<Integer, ParticleOptions> candidates, String logContext) {
        Map<Integer, List<ResourceLocation>> census = colorCensus();
        Map<Integer, ParticleOptions> safe = new HashMap<>(candidates.size());
        List<String> dropped = null;
        for (Map.Entry<Integer, ParticleOptions> entry : candidates.entrySet()) {
            int color = entry.getKey();
            List<ResourceLocation> owners = census.getOrDefault(color, List.of());
            if (owners.size() > 1) {
                if (dropped == null) {
                    dropped = new ArrayList<>();
                }
                dropped.add(String.format("#%06X shared by %s", color, owners));
                continue;
            }
            safe.put(color, entry.getValue());
        }
        if (dropped != null) {
            LOGGER.warn("[BuildingBridges] {}: dropped {} generated-swirl color substitution(s) "
                    + "because more than one registered MobEffect shares the exact same color "
                    + "(never guessing a winner): {}", logContext, dropped.size(), dropped);
        }
        return Map.copyOf(safe);
    }

    /**
     * Registry-wide color -&gt; owning-effect-ids census, built once. Every registered effect is
     * included regardless of covered/eligible/denylisted status, because {@link #dropAmbiguousColors}
     * must be able to detect a covered effect colliding with a vanilla or built-in-denylisted one,
     * not just with another covered effect.
     */
    private static Map<Integer, List<ResourceLocation>> colorCensus() {
        if (!censusResolved) {
            censusResolved = true;
            Map<Integer, List<ResourceLocation>> census = new HashMap<>();
            for (MobEffect effect : ForgeRegistries.MOB_EFFECTS.getValues()) {
                ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(effect);
                if (id == null) {
                    continue;
                }
                int color = effect.getColor() & 0xFFFFFF;
                census.computeIfAbsent(color, key -> new ArrayList<>()).add(id);
            }
            colorCensus = census;
        }
        return colorCensus;
    }
}
