package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Overdue Overhauls entity-scale crossovers. Stored in
 * {@code config/buildingbridges/capybara-uam-&-nekomas-fixed-&-overdue-overhauls-scale.toml}.
 *
 * <p>Each section needs Overdue Overhauls PLUS the mod it crosses into; with either absent the key is
 * inert and that feature behaves exactly as it ships. Read fresh at each decision, never cached.
 */
public final class OverdueScaleConfig {

    private OverdueScaleConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /**
     * Nautilus Shell judges a mob by how big it LOOKS (hitbox times render/hitbox ratio) instead of by
     * its raw hitbox: a render-shrunk animal fits, a render-enlarged one is refused. Needs Nekoma's
     * Fixed and Overdue Overhauls.
     */
    public static final ForgeConfigSpec.BooleanValue SHELL_USE_SCALE;

    /**
     * Capybara refuses to carry a mob that LOOKS too big for it, judged the way its own size gate is
     * but on visual size. Needs capybara_uam and Overdue Overhauls.
     */
    public static final ForgeConfigSpec.BooleanValue CAPYBARA_USE_SCALE;

    static {
        BUILDER.comment("Overdue Overhauls entity-scale crossovers (the /scale command).",
                        "Each key needs Overdue Overhauls AND the mod it names; inert otherwise.",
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
}
