package com.temog.notminelegacy.buildingbridges.spawn;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Named boolean gates that a spawn spec may reference by string, letting a per-bridge config
 * toggle switch a spec (or one of its two layers) off without the framework itself knowing
 * anything about that bridge.
 *
 * <p><b>Why this exists.</b> The framework is deliberately mod-agnostic: {@link SpawnLoader} reads
 * {@code data/buildingbridges/spawn/*.json} and knows nothing about skreechers, fireflies or
 * rattlesnakes. But a shipped bridge still wants its own TOML toggles (SPEC.md section 3.8.2),
 * and wiring {@code SkreecherBridgeConfig} directly into the loader would put one consumer's
 * knowledge inside the generic engine. So specs name a gate as a plain string and the wiring in
 * {@link com.temog.notminelegacy.buildingbridges.BuildingBridges} registers what that string
 * means — the same division of labour the rest of this module already uses, where cross-mod
 * knowledge lives at the wiring layer and never in the shared machinery.
 *
 * <p><b>Registration is a lambda, never a read.</b> Gates are registered during mod construction,
 * where {@code ForgeConfigSpec} values are declared but NOT yet readable — calling {@code .get()}
 * there throws {@code IllegalStateException: Cannot get config value before config is loaded} and
 * fails mod loading outright (the trap {@code VultureConfig} and {@code FlyConfig} both document).
 * Passing {@code SomeConfig.SOME_VALUE::get} is safe precisely because it defers the read: the
 * supplier is only ever invoked from {@link SpawnLoader#apply}, which runs at datapack load, long
 * after configs are populated.
 *
 * <p><b>An unknown gate name is open, not closed.</b> A spec naming a gate nobody registered still
 * applies, with one DEBUG line. Failing open is the right default here: the alternative silently
 * disables a working bridge because of a typo, which is the harder failure to diagnose of the two
 * — and a spec that must not apply already has {@code require_mods} and {@code enabled} to say so.
 */
public final class SpawnConfigGates {

    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Written only during mod construction, read on every datapack reload from a different
     * thread — concurrent, not merely synchronized, so a late registration can never publish a
     * partially-visible map to a reload already in flight.
     */
    private static final Map<String, BooleanSupplier> GATES = new ConcurrentHashMap<>();

    private SpawnConfigGates() {}

    /**
     * Registers (or replaces) the gate {@code name}. Call from mod construction with a method
     * reference to a config value's getter — never with an already-read boolean, which would
     * freeze the toggle at its load-time value and make runtime config edits silently inert.
     */
    public static void register(String name, BooleanSupplier gate) {
        GATES.put(name, gate);
    }

    /**
     * Evaluates a gate by name. A {@code null} name (the key was absent from the spec) is open,
     * so the overwhelmingly common ungated spec costs one null check and no map lookup.
     */
    public static boolean isOpen(String name) {
        if (name == null) return true;
        BooleanSupplier gate = GATES.get(name);
        if (gate == null) {
            LOGGER.debug("[BuildingBridges/Spawn] unknown config gate '{}' — treating as open", name);
            return true;
        }
        return gate.getAsBoolean();
    }
}
