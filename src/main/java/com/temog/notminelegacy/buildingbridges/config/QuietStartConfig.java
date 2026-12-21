package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Forge COMMON config for the quiet start: no startup menu from Untagged Mobs and no starter books or guides from
 * Aether, Alex's Mobs or Tinkers' Construct. Stored in
 * {@code config/buildingbridges/aether-&-alex-mobs-&-tinkers-construct-&-untagged-mobs-quiet-start.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>Read at use time (login, tick), never during construction.
 */
public final class QuietStartConfig {
    private QuietStartConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.BooleanValue SUPPRESS_UNTAGGED_MOBS_SCREEN;
    public static final ForgeConfigSpec.BooleanValue REMOVE_STARTING_BOOKS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> STARTING_BOOK_ITEMS;
    public static final ForgeConfigSpec.IntValue LOGIN_WINDOW_TICKS;
    public static final ForgeConfigSpec.IntValue DIMENSION_WINDOW_TICKS;

    static {
        BUILDER.comment("Whole-bridge switch for the quiet start.").push("master");
        ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, the Untagged Mobs menus open as the mod intends and",
                        "starter books are no longer taken back, whatever the sections below say. Your other settings are kept.",
                        "Takes effect from the next login.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Untagged Mobs opens two menus whenever a player joins a world: a startup warning (until the player",
                "presses its \"close forever\" button) and its Modifiers menu (gore, bleeding).").push("untagged_mobs");
        SUPPRESS_UNTAGGED_MOBS_SCREEN = BUILDER
                .comment("Never open either Untagged Mobs menu on login. The Modifiers menu can still be reached the way the mod",
                        "provides, and nothing else of the mod changes.")
                .define("suppressStartupScreen", true);
        BUILDER.pop();

        BUILDER.comment("Some mods hand every new player a book or guide. This takes those copies back out of the",
                "player's inventory, and only copies that appear in the short windows below: the first login of a",
                "player who has never played, and just after a dimension change (the Aether gives its book on",
                "entry). A book a player already carries, finds or crafts is never touched.",
                "The mods' own switches are the cleaner fix and stop the gift entirely:",
                "  tconstruct-common.toml: shouldSpawnWithTinkersBook = false",
                "  alexsmobs.toml: giveBookOnStartup = false",
                "  aether-common.toml: \"Gives starting loot on entry\" = false (also drops the Golden Parachutes)")
                .push("starting_books");
        REMOVE_STARTING_BOOKS = BUILDER
                .comment("Remove the books listed below when a mod gives them as a starting gift.")
                .define("removeStartingBooks", true);
        STARTING_BOOK_ITEMS = BUILDER
                .comment("Item ids to remove. Add any other mod's starter book or guide here. Unknown ids are ignored.")
                .defineListAllowEmpty("items", List.of(
                        "tconstruct:materials_and_you",
                        "tconstruct:puny_smelting",
                        "tconstruct:mighty_smelting",
                        "tconstruct:tinkers_gadgetry",
                        "tconstruct:fantastic_foundry",
                        "tconstruct:encyclopedia",
                        "alexsmobs:animal_dictionary",
                        "aether:book_of_lore"),
                        o -> o instanceof String);
        LOGIN_WINDOW_TICKS = BUILDER
                .comment("How long after a brand-new player's first login the starter books are watched for (20 ticks = 1 second).")
                .defineInRange("loginWindowTicks", 200, 20, 2400);
        DIMENSION_WINDOW_TICKS = BUILDER
                .comment("How long after any dimension change the starter books are watched for.")
                .defineInRange("dimensionWindowTicks", 100, 20, 2400);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    /** Whole-bridge switch. Fail-open (true) while the config is not loaded. */
    public static boolean bridgeEnabled() {
        return BridgeFlags.isOn(SPEC, ENABLED);
    }

    /** Untagged Mobs menus are suppressed: bridge master AND the feature toggle. */
    public static boolean suppressScreenActive() {
        return bridgeEnabled() && SUPPRESS_UNTAGGED_MOBS_SCREEN.get();
    }

    /** Starter books are removed: bridge master AND the feature toggle. */
    public static boolean removeBooksActive() {
        return bridgeEnabled() && REMOVE_STARTING_BOOKS.get();
    }
}
