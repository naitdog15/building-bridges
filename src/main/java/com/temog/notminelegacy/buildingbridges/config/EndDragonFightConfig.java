package com.temog.notminelegacy.buildingbridges.config;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModList;

/**
 * Forge COMMON config for the End bridge's dragon fight.
 * Stored in {@code config/buildingbridges/endergetic-&-true-ending-dragon-fight.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>Two independent choices: how the main island looks, and which boss fight runs on it.
 * Read at runtime by {@code events/EndArenaSetup}, {@code events/TrueEndingEndergeticArena} and the
 * mixins under {@code mixin/endbridge}. All of those run after COMMON configs load.
 */
public final class EndDragonFightConfig {
    private EndDragonFightConfig() {}

    /** Config file name, exactly as registered by the mod (used by the config UI mirror key). */
    public static final String FILE = "buildingbridges/endergetic-&-true-ending-dragon-fight.toml";

    public enum ArenaLook {
        /** The Endergetic Expansion's fountain, spike caps, crystals, gateways and fight manager. */
        ENDERGETIC,
        /** The vanilla arena, with Endergetic's changes to it undone. */
        VANILLA
    }

    public enum BossFight {
        /** True Ending's boss mechanics, when True Ending is installed. */
        TRUE_ENDING,
        /** The ordinary dragon; True Ending's functions are not run. */
        STANDARD
    }

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.EnumValue<ArenaLook> ARENA;
    public static final ForgeConfigSpec.EnumValue<BossFight> FIGHT;
    public static final ForgeConfigSpec.BooleanValue TRUE_ENDING_MUSIC;

    /** True while the running world keeps Endergetic's arena because its End was already built that way. */
    private static volatile boolean keptEndergeticArena;

    /** True while the running world keeps the vanilla arena because its End was already built that way. */
    private static volatile boolean keptVanillaArena;

    static {
        BUILDER.comment("The Ender Dragon fight.").push("dragon_fight");
        ARENA = BUILDER
                .comment("How the main End island looks.",
                        "ENDERGETIC: The Endergetic Expansion's fountain, spikes, crystals and gateways.",
                        "VANILLA: the vanilla arena (bedrock fountain, spike caps and gateways).",
                        "Set this before the End is first visited: blocks already generated are not rebuilt.",
                        "A world whose End was already built keeps its look whatever this says (checked when the world starts).")
                .defineEnum("arena", ArenaLook.ENDERGETIC);
        FIGHT = BUILDER
                .comment("Which boss fight runs.",
                        "TRUE_ENDING: True Ending's attacks and phases, when it is installed.",
                        "STANDARD: the ordinary dragon, even if True Ending is installed.",
                        "Changing this needs a restart or /reload.")
                .defineEnum("fight", BossFight.TRUE_ENDING);
        TRUE_ENDING_MUSIC = BUILDER
                .comment("Play True Ending's own boss and victory music (its two tracks only).",
                        "Applied the first time True Ending becomes active in a world (fight=TRUE_ENDING), including after /reload;",
                        "later changes need /function true_ending:settings/3.",
                        "While True Ending is installed, its sound resources also play the vanilla dragon boss music",
                        "at half volume (almost always) and the dragon death sound at half volume (about half of plays),",
                        "whatever fight or this option is set to.")
                .define("trueEndingMusic", false);
        BUILDER.pop();
        SPEC = BUILDER.build();
    }

    public static boolean vanillaArena() {
        return keptVanillaArena || (!keptEndergeticArena && ARENA.get() == ArenaLook.VANILLA);
    }

    public static boolean endergeticArena() {
        return !vanillaArena() && ModList.get().isLoaded("endergetic");
    }

    public static boolean trueEnding() {
        return FIGHT.get() == BossFight.TRUE_ENDING;
    }

    /**
     * True when True Ending is installed, either as a mod jar or as a datapack (its load function exists).
     * Pass any server-side level; a client level can only see the mod list.
     */
    public static boolean trueEndingPresent(net.minecraft.world.level.Level level) {
        if (ModList.get().isLoaded("mr_limesplatus_ending")) {
            return true;
        }
        net.minecraft.server.MinecraftServer server = level.getServer();
        return server != null && server.getFunctions()
                .get(new net.minecraft.resources.ResourceLocation("true_ending", "load")).isPresent();
    }

    public static void setKeptEndergeticArena(boolean kept) {
        keptEndergeticArena = kept;
    }

    public static void setKeptVanillaArena(boolean kept) {
        keptVanillaArena = kept;
    }
}
