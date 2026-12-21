package com.temog.notminelegacy.buildingbridges.compat.quark;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.remnantstars.core.registry.RemnantStarsSounds;
import com.temog.notminelegacy.buildingbridges.configui.BridgeLatches;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;

import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.fml.ModList;

import org.slf4j.Logger;
import org.violetmoon.quark.base.handler.QuarkSounds;

/**
 * Populates RemnantStars' generic sound-override map (see {@link RemnantStarsSounds#resolve})
 * so the Magic Boomerang plays Quark's own Pickarang event sounds when Quark is loaded, making
 * the two projectiles feel identical. This is the only place BuildingBridges reaches into both
 * {@code remnantstars} and Quark for this feature — RemnantStars itself never references Quark
 * (the dependency is strictly one-way: BuildingBridges -> RemnantStars / Quark, never back).
 *
 * <p>Mapping (derived from Quark's own {@code AbstractPickarang} source):
 * <ul>
 *   <li>{@code BOOMERANG} (in-flight whoosh) — deliberately NOT overridden. The two mods now
 *       literally share this one sound: {@code assets/remnantstars/sounds.json}'s
 *       {@code boomerang} entry points at a real {@code remnantstars:whoosh} file, and
 *       {@link QuarkPickarangWhooshEvents} plays that same {@code RemnantStarsSounds.BOOMERANG}
 *       for pickarangs too (Quark itself never gives its Pickarang a flight sound).</li>
 *   <li>{@code BOOMERANG_THROW} -> {@code QuarkSounds.ENTITY_PICKARANG_THROW}</li>
 *   <li>{@code BOOMERANG_REBOUND} and {@code BOOMERANG_HIT} -> {@code QuarkSounds.ENTITY_PICKARANG_CLANK}
 *       (Quark's {@code clank(HitResult)} covers both the wall-bounce and stick-in-block cases
 *       with a single sound; RemnantStars keeps two distinct SoundEvents for those, so both map
 *       onto the one Quark sound.)</li>
 *   <li>vanilla {@code SoundEvents.ITEM_PICKUP} (the boomerang's own catch/retrieval sound) ->
 *       {@code QuarkSounds.ENTITY_PICKARANG_PICKUP}</li>
 * </ul>
 *
 * <p>{@code QuarkSounds.ENTITY_PICKARANG_SPARK} (Quark's "glanced off something it couldn't
 * mine" sound, played by {@code spark()} with no hit result) has no RemnantStars analogue — the
 * boomerang has no equivalent failed-to-mine event — so it is intentionally left unused here.
 */
public final class QuarkPickarangSoundBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    private QuarkPickarangSoundBridge() {}

    /**
     * Populates the override map. Safe to call unconditionally from mod setup (after registries
     * are frozen, so {@code RegistryObject<SoundEvent>.get()} is safe) — no-ops internally
     * unless BOTH Quark and remnantstars are loaded. remnantstars is required in addition to
     * Quark because this class references {@link RemnantStarsSounds} directly; without that
     * second check a Quark-only install (remnantstars absent) would still reach this class and
     * fail to load it.
     */
    public static void init() {
        if (!ModList.get().isLoaded("quark")) {
            return;
        }
        if (!ModList.get().isLoaded("remnantstars")) {
            LOGGER.debug("[BuildingBridges] Quark present but remnantstars absent — Pickarang sound bridge skipped");
            return;
        }

        // Boot-time, put-only override map: the switch is sampled once here, so a change needs a restart.
        boolean active = QuarkPickarangFeelToggle.on();
        BridgeLatches.record("quark-pickarang-feel", active);
        if (!active) {
            LOGGER.debug("[BuildingBridges] Quark Pickarang feel switched off - sound override not registered");
            return;
        }

        RemnantStarsSounds.registerOverride(RemnantStarsSounds.BOOMERANG_THROW.get(), QuarkSounds.ENTITY_PICKARANG_THROW);
        RemnantStarsSounds.registerOverride(SoundEvents.ITEM_PICKUP, QuarkSounds.ENTITY_PICKARANG_PICKUP);

        // Impact sounds are deliberately NOT overridden to Quark's ENTITY_PICKARANG_CLANK.
        // That clank is vanilla anvil_land pitched up 2.0x, and the user rejected it as
        // "an Anvil and very abrupt". Both rebound and hit now use our own damped
        // remnantstars:rang_impact instead, whether or not Quark is installed.

        LOGGER.debug("[BuildingBridges] Quark Pickarang sound bridge active — Magic Boomerang throw/pickup mirror Quark's Pickarang sounds; impacts use remnantstars:rang_impact");
    }
}
