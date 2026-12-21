package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Not Mine Legacy entity-scale crossovers. Stored in
 * {@code config/buildingbridges/capybara-uam-&-nekomas-fixed-&-not-mine-legacy-scale.toml}.
 *
 * <p>Each section needs Not Mine Legacy PLUS the mod it crosses into; with either absent the key is
 * inert and that feature behaves exactly as it ships. Read fresh at each decision, never cached.
 */
public final class NmlScaleConfig {

    private NmlScaleConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /** Master switch for the whole bridge (both crossovers). Default true. */
    public static final ForgeConfigSpec.BooleanValue MASTER;

    /**
     * Nautilus Shell judges a mob by how big it LOOKS (hitbox times render/hitbox ratio) instead of by
     * its raw hitbox: a render-shrunk animal fits, a render-enlarged one is refused. Needs Nekoma's
     * Fixed and Not Mine Legacy.
     */
    public static final ForgeConfigSpec.BooleanValue SHELL_USE_SCALE;

    /**
     * Capybara refuses to carry a mob that LOOKS too big for it, judged the way its own size gate is
     * but on visual size. Needs capybara_uam and Not Mine Legacy.
     */
    public static final ForgeConfigSpec.BooleanValue CAPYBARA_USE_SCALE;

    static {
        BUILDER.comment("Master switch for the whole scale-crossover bridge.").push("master");
        MASTER = BUILDER
                .comment("Master switch for the whole bridge. When off, Nautilus Shell and Capybara go back to",
                        "judging mobs by raw hitbox, exactly as Nekoma's Fixed and capybara_uam ship.",
                        "Applies immediately; the two switches below keep their values.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Not Mine Legacy entity-scale crossovers (the /scale command).",
                        "Each key needs Not Mine Legacy AND the mod it names; inert otherwise.",
                        "A hitbox-scaled mob needs no help (its real hitbox moved); these only add",
                        "awareness of a RENDER-ONLY scale.")
                .push("scale_crossover");

        SHELL_USE_SCALE = BUILDER
                .comment("Nautilus Shell (Nekoma's Fixed): judge a mob by its visual size, so a",
                        "render-shrunk animal fits and a render-enlarged one is refused.",
                        "true = default.")
                .define("nautilusShellUsesScale", true);

        CAPYBARA_USE_SCALE = BUILDER
                .comment("Capybara (capybara_uam): refuse to carry a mob that looks too big for the",
                        "capybara, using visual size on both sides. true = default.")
                .define("capybaraCarryUsesScale", true);

        BUILDER.pop();

        SPEC = BUILDER.build();
    }

    /** True when the bridge master is on (fail-open until the spec has loaded). */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, MASTER);
    }

    /** Shell crossover effective value: master AND its own switch. Read at use time only. */
    public static boolean shellUsesScale() {
        return bridgeEnabled() && SHELL_USE_SCALE.get();
    }

    /** Capybara crossover effective value: master AND its own switch. Read at use time only. */
    public static boolean capybaraUsesScale() {
        return bridgeEnabled() && CAPYBARA_USE_SCALE.get();
    }
}
