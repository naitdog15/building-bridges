package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for the Nekoma's Fixed Nautilus Shell pet bridge
 * ({@code NekomasNautilusShellPets}). Stored in
 * {@code config/buildingbridges/nekomas-fixed-&-nautilus-shell-pets.toml}.
 *
 * <p>Named for the one mod it needs (Nekoma's Fixed) plus the feature, because the mods whose
 * mobs it carries are not fixed: which entity types are accepted is decided by the data-driven
 * {@code #buildingbridges:nautilus_shell_pets} entity-type tag (optional entries, so an absent mod
 * just never matches), not by this file. The keys below are the guard rails around that tag.
 *
 * <p>Every value is read fresh at the moment a player clicks the shell -- nothing is cached.
 */
public final class NekomasShellPetsConfig {

    private NekomasShellPetsConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /** Master switch. When false the shell behaves exactly as Nekoma's Fixed ships it. */
    public static final ForgeConfigSpec.BooleanValue ENABLE;

    /**
     * A pet (vanilla {@code OwnableEntity}) owned by somebody else is refused for this bridge's extra
     * captures only; Nekoma's Fixed's own captures are not checked.
     */
    public static final ForgeConfigSpec.BooleanValue OWNER_ONLY;

    /** Calms a neutral mob (anger target and timer) before it is stored, so it is not released angry. */
    public static final ForgeConfigSpec.BooleanValue CALM_ON_CAPTURE;

    /**
     * Sanity ceiling on the mob's CURRENT bounding box for the tag-listed types. Nekoma's Fixed
     * demands width < 1 and height < 1.5; the tag exists to let slightly larger pets through
     * (a gorilla is 1.15 wide), not to let a datapack stuff an elephant into a shell, so these
     * stay bounded.
     */
    public static final ForgeConfigSpec.DoubleValue MAX_WIDTH;
    public static final ForgeConfigSpec.DoubleValue MAX_HEIGHT;

    static {
        BUILDER.comment("Nekoma's Fixed Nautilus Shell: pick up small pets from other mods.",
                        "REQUIRES Nekoma's Fixed -- inert without it. Which mobs are accepted is set by the",
                        "entity-type tag #buildingbridges:nautilus_shell_pets (datapack-editable; entries",
                        "for mods that are not installed are ignored). Mobs Nekoma's Fixed already accepts",
                        "(a leashed Animal under 1 x 1.5) are left entirely to Nekoma's Fixed.")
                .push("nautilus_shell_pets");

        ENABLE = BUILDER
                .comment("Master switch. false = the shell behaves exactly as Nekoma's Fixed ships it.",
                        "true = default.")
                .define("enableShellPets", true);

        OWNER_ONLY = BUILDER
                .comment("Refuse a pet owned by another player (vanilla OwnableEntity). Applies ONLY to the",
                        "extra captures this bridge adds; unowned mobs are allowed, and mobs Nekoma's",
                        "Fixed takes itself are unchanged. true = default.")
                .define("ownerOnly", true);

        CALM_ON_CAPTURE = BUILDER
                .comment("Calm a neutral mob (clear its anger target and timer) as it goes into the",
                        "shell, so it does not come back out angry. true = default.")
                .define("calmOnCapture", true);

        MAX_WIDTH = BUILDER
                .comment("Widest a mob from the tag may be, in blocks, measured on its current size",
                        "(a baby is smaller). Exclusive upper bound is Nekoma's Fixed's own 1.0; this",
                        "only governs tag-listed mobs. 1.3 = default.")
                .defineInRange("maxWidth", 1.3D, 0.1D, 3.0D);

        MAX_HEIGHT = BUILDER
                .comment("Tallest a mob from the tag may be, in blocks, measured on its current size.",
                        "1.7 = default.")
                .defineInRange("maxHeight", 1.7D, 0.1D, 4.0D);

        BUILDER.pop();

        SPEC = BUILDER.build();
    }
}
