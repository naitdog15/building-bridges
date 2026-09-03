package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Nekoma's Fixed x Vanilla Backport content audit (BR-05).
 * Stored in {@code config/buildingbridges/nekomas-fixed-&-vanilla-backport-content-audit.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>One toggle, one section, for {@link
 * com.temog.notminelegacy.buildingbridges.compat.nekomasfixed.NekomasBackportAudit} — a log-only
 * startup advisory, same shape as {@link LsoBridgeConfig}'s {@code advisories} section. Nekoma's
 * Fixed reads a handful of {@code minecraft:}-namespaced ids expecting Vanilla Backport to have
 * registered them; on some Vanilla Backport builds a few of those ids don't exist, which leaves
 * the matching Nekoma's Fixed feature silently doing nothing even though both mods report loaded.
 * The audit just says so out loud. Turning this off only silences the log lines — it never changes
 * what either mod actually does.
 */
public final class NekomasBackportConfig {
    private NekomasBackportConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLE_STARTUP_AUDIT;

    static {
        BUILDER.comment("Nekoma's Fixed x Vanilla Backport content audit (BR-05).",
                "Log-only — never changes gameplay, never touches either mod's registries or config.")
                .push("audit");

        ENABLE_STARTUP_AUDIT = BUILDER
                .comment("On common setup, with Nekoma's Fixed and Vanilla Backport both loaded, log which",
                        "minecraft:-namespaced ids Nekoma's Fixed expects Vanilla Backport to have registered",
                        "(copper armour, copper-nugget slingshot ammo, the iron spear, plus the handful VB is",
                        "confirmed to ship) are actually present on this Vanilla Backport build, and warn once",
                        "per missing group naming the Nekoma's Fixed feature that goes quiet as a result.",
                        "Disabling this only silences the report — the underlying gap, if there is one, is",
                        "unaffected either way.")
                .define("enableStartupAudit", true);

        BUILDER.pop();
        SPEC = BUILDER.build();
    }
}
