package com.temog.notminelegacy.buildingbridges.effectswirl;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.particleeffects.ParticleEffectsBridge;
import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.locating.IModFile;
import net.minecraftforge.registries.ForgeRegistries;

import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Defines the two registry-frozen effect sets used by the generated-swirl pipeline.
 *
 * <p><b>This entire feature is inert unless the Particle Effects mod
 * ({@value ParticleEffectsBridge#PARTICLE_EFFECTS_MODID}) is loaded.</b> Generating our own art for
 * effects Particle Effects doesn't otherwise touch only makes sense as an extension of what that
 * mod is already doing to the player's vanilla effect particles; without it installed, every effect
 * renders with vanilla's plain tinted swirl and this class answers {@code false}/empty everywhere.
 *
 * <p><b>Eligibility is a real classpath scan, not a namespace guess.</b> An effect is "unimplemented"
 * exactly when Particle Effects' own jar does not ship the {@code particles/<path>.json} it would
 * need to texture that effect (see {@link #hasParticleEffectsTexture(ResourceLocation)} for the
 * exact path and why it — not the texture PNGs themselves — is the authoritative signal). In
 * practice this is every non-{@code minecraft} effect (Particle Effects only ever ships jsons for
 * vanilla effect paths), but it also naturally covers a vanilla effect Particle Effects hasn't
 * shipped art for yet, without hardcoding a namespace rule to get there.
 *
 * <p>The server behavior set additionally honors the master switch and user denylist; the client
 * generation set ignores both so a client can prepare art independently of any server's
 * configuration. Both always exclude the four effects with bespoke ambient emitters already owned
 * by this repository (Blight/Immobilized/Vertigo/Masquerade) — those are unrelated to Particle
 * Effects coverage and must never receive a second, competing swirl. That same exclusion, plus the
 * user's own denylist, is also exposed standalone as {@link #hasBespokeParticles} for callers that
 * need to keep a generic swirl off these effects even where Particle Effects coverage is
 * irrelevant — see its javadoc for why it does not go through {@link #snapshot()}.
 *
 * <p><b>Dedicated-server caveat.</b> Particle Effects is a client-side-only mod (see
 * {@link ParticleEffectsBridge}'s own class javadoc), so {@link ModList#isLoaded} for it is only
 * meaningful where the checking JVM's mod list matches the observing player's — true in
 * singleplayer/the integrated server, but a real dedicated server will never itself have Particle
 * Effects loaded even when every connected player does. This mirrors an already-documented
 * limitation of this exact cross-model gap elsewhere in this module (see
 * {@code MultiEffectSyncTracker}'s class javadoc); the effect is that on a dedicated server this
 * feature stays off, matching the safe/conservative default rather than a per-player guess.
 *
 * <p>The immutable snapshot is built lazily because every caller runs after registry freeze.
 * Registry-less effect objects are never inserted into or answered from that snapshot: coverage
 * requires registration by contract, so a null key is computed as ineligible and returned
 * immediately without poisoning later registry-backed lookups.
 */
public final class CoveredEffects {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Set<ResourceLocation> BUILT_IN_DENYLIST = Set.of(
            new ResourceLocation("remnantstars", "blight"),
            new ResourceLocation("mixedblessings", "immobilized"),
            new ResourceLocation("mixedblessings", "vertigo"),
            new ResourceLocation("mixedblessings", "masquerade")
    );

    private static volatile Snapshot snapshot;

    private CoveredEffects() {}

    /** Returns whether the effect belongs to the enabled, server-authoritative behavior set. */
    public static boolean isCovered(MobEffect effect) {
        ResourceLocation id = effect == null ? null : ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (id == null) {
            return false;
        }
        return snapshot().covered().contains(id);
    }

    /**
     * Returns whether this effect already draws its own bespoke particles somewhere else in this
     * repository (or has been told to by the user's config) and must therefore never receive a
     * second, competing swirl from anything generic — the built-in ambient emitters
     * ({@code remnantstars:blight}, {@code mixedblessings:immobilized}/{@code vertigo}/
     * {@code masquerade}) plus every id or {@code namespace:*} wildcard in
     * {@link GeneratedSwirlConfig#denylist()}.
     *
     * <p>This generalizes the config denylist's meaning from "don't generate art for this" (which
     * is all {@link #isBaseEligible} ever used it for) to "leave this effect entirely alone" —
     * exactly the lever a pack author needs for a fifth, sixth, etc. effect with its own particle
     * system that this repository doesn't know about yet, without waiting on a code change to
     * {@link #BUILT_IN_DENYLIST}.
     *
     * <p><b>Deliberately independent of {@link #snapshot()}</b> (unlike {@link #isCovered} /
     * {@link #isGenerationEligible}): those two answer "should the generated-swirl feature do
     * something for this effect," which only makes sense once Particle Effects is confirmed loaded
     * and the master switch is on. This answers a different, unconditional question — "does this
     * effect already have its own particles" — that has nothing to do with Particle Effects or the
     * generated-swirl master switch being enabled at all. A denylisted effect must stay left alone
     * even with {@code enabled = false} in config, since that setting only ever meant "don't
     * generate/emit swirls," never "it's fine to double up on bespoke ones."
     *
     * <p>Same null-key-safety convention as {@link #isCovered}: an effect with no registry key
     * (never registered, or looked up before registries freeze) answers {@code false} rather than
     * risking a spurious match.
     */
    public static boolean hasBespokeParticles(MobEffect effect) {
        ResourceLocation id = effect == null ? null : ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (id == null) {
            return false;
        }
        return BUILT_IN_DENYLIST.contains(id)
                || isConfigDenylisted(id, GeneratedSwirlConfig.get().denylist());
    }

    /** Returns whether client generation should prepare art for the registered effect. */
    public static boolean isGenerationEligible(MobEffect effect) {
        ResourceLocation id = effect == null ? null : ForgeRegistries.MOB_EFFECTS.getKey(effect);
        if (id == null) {
            return false;
        }
        return snapshot().eligible().contains(id);
    }

    /** Stable registry-id ordering used by deterministic generation and master-json creation. */
    public static List<ResourceLocation> sortedEligibleIds() {
        return snapshot().sortedEligibleIds();
    }

    /**
     * Computes the filesystem-safe, collision-resistant key shared by generation and rendering.
     * The readable prefix is ASCII-sanitized and capped at 44 characters; the suffix is the first
     * 64 bits of SHA-256 over the complete effect id and is always present.
     */
    public static String safeKey(ResourceLocation effectId) {
        String fullId = effectId.toString();
        String input = (effectId.getNamespace() + "_" + effectId.getPath())
                .toLowerCase(Locale.ROOT);
        StringBuilder sanitized = new StringBuilder(Math.min(44, input.length()));
        for (int index = 0; index < input.length() && sanitized.length() < 44; index++) {
            char character = input.charAt(index);
            sanitized.append(character >= 'a' && character <= 'z'
                    || character >= '0' && character <= '9'
                    || character == '_' ? character : '_');
        }
        return sanitized + "_" + sha256Hex(fullId).substring(0, 16);
    }

    private static Snapshot snapshot() {
        Snapshot result = snapshot;
        if (result == null) {
            synchronized (CoveredEffects.class) {
                result = snapshot;
                if (result == null) {
                    result = buildSnapshot();
                    snapshot = result;
                }
            }
        }
        return result;
    }

    private static Snapshot buildSnapshot() {
        if (!ParticleEffectsBridge.isParticleEffectsLoaded()) {
            // The whole feature is an extension of Particle Effects' own coverage; without it
            // present there is nothing to extend, so every set stays empty (see class javadoc).
            return new Snapshot(Set.of(), Set.of(), List.of());
        }

        GeneratedSwirlConfig config = GeneratedSwirlConfig.get();
        // This snapshot is built once per JVM, so the master is latched here: the settings screen can then
        // show "active until restart" after the switch is turned off.
        BridgeLatches.record("generated-effect-swirls", config.enabled());
        Set<ResourceLocation> eligible = new HashSet<>();
        Set<ResourceLocation> covered = new HashSet<>();

        for (MobEffect effect : ForgeRegistries.MOB_EFFECTS.getValues()) {
            ResourceLocation id = ForgeRegistries.MOB_EFFECTS.getKey(effect);
            if (id == null || !isBaseEligible(id)) {
                continue;
            }
            eligible.add(id);
            if (config.enabled() && !isConfigDenylisted(id, config.denylist())) {
                covered.add(id);
            }
        }

        List<ResourceLocation> sortedEligible = new ArrayList<>(eligible);
        sortedEligible.sort(Comparator.comparing(ResourceLocation::toString));
        return new Snapshot(Set.copyOf(covered), Set.copyOf(eligible),
                List.copyOf(sortedEligible));
    }

    private static boolean isBaseEligible(ResourceLocation id) {
        return !BUILT_IN_DENYLIST.contains(id) && !hasParticleEffectsTexture(id);
    }

    /**
     * True when Particle Effects' own jar already ships the resource its particle engine would
     * load for this effect — {@code assets/particle_effects/particles/<path>.json} (no namespace
     * component: Particle Effects keys purely off {@link ResourceLocation#getPath()}, confirmed
     * against its decompiled {@code ParticleEffectsManager}/{@code getModEffectId} in
     * {@code reference/Particle-Effects-master}, and against this version's 1.20.1 branch never
     * appending a {@code _new} suffix). That json — not the texture PNGs it lists — is the
     * authoritative signal: it is exactly the file whose absence leaves Particle Effects' own
     * registered sprite set null and its particle unrenderable, so its presence is precisely "does
     * Particle Effects already implement this effect."
     *
     * <p>Looked up directly in Particle Effects' own mod file (available the instant mods finish
     * loading, long before Minecraft's resource manager has read any pack — unlike a
     * {@code ResourceManager} lookup, this works at the early lifecycle point the generated-swirl
     * pipeline actually runs at). Only Particle Effects' own jar is checked, not every loaded mod
     * or active resource pack: the common, load-bearing case is "did Particle Effects ship this,"
     * and by the time this method is called {@link #buildSnapshot()} has already confirmed the mod
     * is loaded, so {@link ModList#getModFileById} is expected to resolve.
     */
    private static boolean hasParticleEffectsTexture(ResourceLocation id) {
        try {
            var modFileInfo = ModList.get().getModFileById(ParticleEffectsBridge.PARTICLE_EFFECTS_MODID);
            if (modFileInfo == null) {
                // Loaded a moment ago per isParticleEffectsLoaded(), yet unresolvable now — fail
                // open (treat as unimplemented) rather than silently excluding every effect.
                return false;
            }
            IModFile modFile = modFileInfo.getFile();
            Path resource = modFile.findResource(
                    "assets", "particle_effects", "particles", id.getPath() + ".json");
            return Files.exists(resource);
        } catch (Exception exception) {
            LOGGER.warn("[BuildingBridges] Could not check Particle Effects' own jar for a {} "
                    + "texture; treating it as unimplemented", id, exception);
            return false;
        }
    }

    private static boolean isConfigDenylisted(ResourceLocation id, Set<String> denylist) {
        return denylist.contains(id.toString())
                || denylist.contains(id.getNamespace() + ":*");
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Every supported Java runtime must provide SHA-256",
                    exception);
        }
    }

    private record Snapshot(Set<ResourceLocation> covered, Set<ResourceLocation> eligible,
                            List<ResourceLocation> sortedEligibleIds) {}
}
