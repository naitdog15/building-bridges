package com.temog.notminelegacy.buildingbridges.config;

import com.temog.notminelegacy.buildingbridges.configui.BridgeFlags;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Forge COMMON config for every Nekoma's Fixed hollow-log bridge feature.
 * Stored in {@code config/buildingbridges/nekomas-fixed-&-quark-hollow-logs.toml}.
 * Registered in {@link com.temog.notminelegacy.buildingbridges.BuildingBridges}.
 *
 * <p>Three sections, and they do NOT all need the same mods:
 * <ul>
 *   <li>{@code [hollow_logs]} and {@code [hollow_log_unify]} need <b>both</b> Nekoma's Fixed and
 *       Quark -- with either absent, every key in them is inert and Quark's own hollow logs behave
 *       exactly as shipped.</li>
 *   <li>{@code [hollow_log_fixes]} needs <b>Nekoma's Fixed only</b>. A correct termite wood table,
 *       contents that survive a pickaxe, and a climbable vertical log are NF-side value on their
 *       own, so they apply on any load order that has NF, Quark or no Quark. The one key in here
 *       whose effect needs another mod ({@code termiteQuarkWoods}) still belongs to that same
 *       NF-only mixin, which resolves each wood by id and skips what it cannot find.</li>
 * </ul>
 *
 * <p><b>{@code unifyHollowLogs} does not reach the recipe layer, by design.</b> The recipe half of
 * the unification -- the built-in datapack that switches off ten of Quark's hollow-log recipes --
 * follows mod presence only, never a config value; see {@code NekomasQuarkHollowLogOverridesPack}.
 * BB ships no custom recipe-condition type, so a recipe file is either loaded or it is not, decided
 * once when the datapack is read and never re-decided from a config key. The keys below therefore
 * govern the creative/JEI listing, world generation and block behaviour, never what a recipe
 * produces.
 *
 * <p><b>{@code hideQuarkHollowLogsFromCreative} takes effect on the next resource reload.</b> The
 * creative tab's contents are rebuilt on a reload (F3+T, a resource-pack change, or a rejoin), not
 * on every frame -- so flipping this key mid-game shows up the next time the tabs are built, not
 * instantly. Nothing else needs a restart: the condition supplier itself reads this config live.
 *
 * <p>Sections, not separate TOMLs: every feature here bridges the same mod pair (or a subset of
 * it), so they share one file per the naming convention {@code BuildingBridges.java}'s own
 * config-registration comment documents. (One further Nekoma's Fixed x Quark feature was
 * considered and dropped: injecting a Leeching book into {@code quark:misc/monster_box} would have
 * duplicated Nekoma's Fixed's own {@code LootTableAdditions}, which already appends a Leeching-book
 * pool to {@code minecraft:chests/stronghold_library} unconditionally -- so Leeching is already
 * findable and a second source adds nothing.)
 */
public final class NekomasQuarkConfig {

    private NekomasQuarkConfig() {}

    private static final ForgeConfigSpec.Builder BUILDER = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec SPEC;

    /**
     * Master switch for the whole bridge. ANDed into every gate in this class and its callers, read fresh at
     * each use (never at mod construction). Sub-settings are never written by it, so switching back on restores them.
     */
    public static final ForgeConfigSpec.BooleanValue MASTER_ENABLED;

    /**
     * Master toggle for {@code NekomasHollowLogCrawlMixin}'s {@code canCrawl} implementation.
     * Read fresh at each crawl check -- never cached. When false, Nekoma's Fixed hollow logs
     * report {@code canCrawl() == false} unconditionally, so Quark's Hollow Logs module treats
     * them as solid for crawl purposes (the mixin's interface implementation itself still applies
     * whenever both mods are loaded; this only controls the answer it gives). true = default.
     */
    public static final ForgeConfigSpec.BooleanValue ENABLE_CRAWL;

    /**
     * Master toggle for the unification cluster. Every sub-toggle below is ANDed with this one
     * through {@link #hideQuarkHollowLogs()} / {@link #swapQuarkHollowWorldgen()} /
     * {@link #nfDesignForQuarkHollowLogs()}, so turning this off hands every listed Quark behaviour
     * straight back to Quark with no other key needing to change. Needs Quark as well as Nekoma's
     * Fixed.
     */
    public static final ForgeConfigSpec.BooleanValue UNIFY_HOLLOW_LOGS;

    /** Sub-toggle: hide Quark's ten vanilla-wood hollow logs from the creative tabs and JEI. */
    public static final ForgeConfigSpec.BooleanValue HIDE_QUARK_HOLLOW_LOGS_FROM_CREATIVE;

    /**
     * Sub-toggle: when Quark's fallen-log generator decides a log should be hollow, place Nekoma's
     * Fixed's hollow log for that wood instead of Quark's. Quark's own "Hollow Chance" still decides
     * HOW OFTEN that happens -- this only decides WHICH block comes out.
     */
    public static final ForgeConfigSpec.BooleanValue SWAP_QUARK_HOLLOW_WORLDGEN;

    /**
     * Sub-toggle: whether a Quark hollow log accepts a block put into it, the way a Nekoma's Fixed
     * one does. Storing only -- retrieval and everything the stored block already does keep working
     * regardless of this key.
     */
    public static final ForgeConfigSpec.BooleanValue NF_DESIGN_FOR_QUARK_HOLLOW_LOGS;

    /**
     * Fixes Nekoma's Fixed's mangrove hollow-log mapping (its {@code HollowLogType.MANGROVE} entry
     * names the cherry log as its base, so mangrove never enters the map and termites can't hollow
     * one). Read fresh by {@code NekomasHollowLogTypeMappingMixin} on every lookup.
     */
    public static final ForgeConfigSpec.BooleanValue FIX_MANGROVE_TERMITE_MAPPING;

    /**
     * Makes a hollow log hand back whatever is stored inside it when it is broken, not only when
     * it is sheared. Read fresh by {@code NekomasHollowLogContentsDrop} on every break.
     */
    public static final ForgeConfigSpec.BooleanValue DROP_STORED_CONTENTS_ON_BREAK;

    /**
     * Lets a vertical Nekoma's Fixed hollow log be climbed from the inside, matching Quark's own
     * hollow pillars. Read fresh by {@code NekomasHollowLogSupport.canClimb} on every check.
     */
    public static final ForgeConfigSpec.BooleanValue ENABLE_VERTICAL_LADDER_CLIMB;

    /**
     * Whether termites can hollow a pale oak log. Read fresh by {@code
     * NekomasHollowLogTypeMappingMixin} on every lookup; falls through harmlessly when the pale oak
     * log or {@code nekomasfixed:hollow_pale_oak_log} cannot be resolved.
     */
    public static final ForgeConfigSpec.BooleanValue TERMITE_PALE_OAK;

    /**
     * Whether termites can hollow Quark's own three woods (blossom, azalea, ancient) into Quark's
     * own hollow logs. Read fresh by {@code NekomasHollowLogTypeMappingMixin} on every lookup.
     */
    public static final ForgeConfigSpec.BooleanValue TERMITE_QUARK_WOODS;

    /**
     * Whether a termite can hollow a whole crimson or warped stem into Nekoma's Fixed's hollow stem
     * for that wood. Nekoma's Fixed's own table maps only the HYPHAE for these two woods, never the
     * stem, so without this key a termite standing on a crimson or warped stem -- which is already
     * inside {@code #minecraft:logs} -- does nothing. Does NOT put termites in the Nether: mounds
     * still generate only in savanna and desert, so this row only pays off when a player brings
     * termites to a stem or a stem to a mound. The organic in-Nether source for both blocks is the
     * worldgen this bridge adds on top, not this key. Both ids resolve at lookup time, so the row is
     * simply inert if either side is missing. Read fresh by {@code NekomasHollowLogTypeMappingMixin}
     * on every lookup. true = default.
     */
    public static final ForgeConfigSpec.BooleanValue TERMITE_NETHER_STEMS;

    /** Registered file name; also the mirror key prefix. */
    public static final String FILE = "buildingbridges/nekomas-fixed-&-quark-hollow-logs.toml";

    /**
     * Value as the server has it: local on the server and in singleplayer, the server's mirror on a remote client.
     * Used for every key that client-side code (movement, interaction, creative tab) reads.
     */
    private static boolean serverSide(ForgeConfigSpec.BooleanValue value) {
        return BridgeFlags.isOnMirrored(FILE, SPEC, value);
    }

    /** True while the bridge master switch is on. Fail-open: true until the config has loaded. */
    public static boolean bridgeEnabled() {
        return serverSide(MASTER_ENABLED);
    }

    /** Master AND {@code hollow_logs.enableCrawl}; read fresh per crawl check. */
    public static boolean crawlEnabled() {
        return bridgeEnabled() && serverSide(ENABLE_CRAWL);
    }

    /** Master AND {@code hollow_log_fixes.enableVerticalLadderClimb}; read fresh per climb check. */
    public static boolean verticalLadderClimbEnabled() {
        return bridgeEnabled() && serverSide(ENABLE_VERTICAL_LADDER_CLIMB);
    }

    /** Master AND {@code hollow_log_fixes.dropStoredContentsOnBreak}; read fresh per break. */
    public static boolean dropStoredContentsOnBreak() {
        return bridgeEnabled() && DROP_STORED_CONTENTS_ON_BREAK.get();
    }

    /** Master AND {@code fixMangroveTermiteMapping}. */
    public static boolean mangroveTermiteMappingEnabled() {
        return bridgeEnabled() && FIX_MANGROVE_TERMITE_MAPPING.get();
    }

    /** Master AND {@code termitePaleOak}. */
    public static boolean termitePaleOakEnabled() {
        return bridgeEnabled() && TERMITE_PALE_OAK.get();
    }

    /** Master AND {@code termiteNetherStems}. */
    public static boolean termiteNetherStemsEnabled() {
        return bridgeEnabled() && TERMITE_NETHER_STEMS.get();
    }

    /** Master AND {@code termiteQuarkWoods}. */
    public static boolean termiteQuarkWoodsEnabled() {
        return bridgeEnabled() && TERMITE_QUARK_WOODS.get();
    }

    /**
     * Whether Quark's ten vanilla-wood hollow logs should be hidden from the creative tabs and JEI,
     * with the master toggle taken into account. Every call site goes through this rather than
     * repeating the AND, and both values are read fresh here -- nothing is cached.
     */
    public static boolean hideQuarkHollowLogs() {
        return bridgeEnabled() && serverSide(UNIFY_HOLLOW_LOGS) && serverSide(HIDE_QUARK_HOLLOW_LOGS_FROM_CREATIVE);
    }

    /**
     * Whether a hollow fallen log generated by Quark should be Nekoma's Fixed's block for that wood
     * rather than Quark's, with the master toggle taken into account. Same fresh-read contract as
     * {@link #hideQuarkHollowLogs()} -- read at the moment a log is placed, so a change applies to
     * the next chunk generated and to nothing already on disk.
     */
    public static boolean swapQuarkHollowWorldgen() {
        return bridgeEnabled() && UNIFY_HOLLOW_LOGS.get() && SWAP_QUARK_HOLLOW_WORLDGEN.get();
    }

    /**
     * Whether a Quark hollow log accepts a block being put into it. Same fresh-read contract as
     * {@link #hideQuarkHollowLogs()}. Storing only: this answer is consulted at the moment a player
     * tries to insert something, and nowhere else, so retrieval with shears, the stored block's
     * rendering and light, and the sealed vertical bore are all unaffected by it.
     */
    public static boolean nfDesignForQuarkHollowLogs() {
        return bridgeEnabled() && serverSide(UNIFY_HOLLOW_LOGS) && serverSide(NF_DESIGN_FOR_QUARK_HOLLOW_LOGS);
    }

    static {
        BUILDER.comment("Master switch for the Nekoma's Fixed hollow-log bridges.").push("master");
        MASTER_ENABLED = BUILDER
                .comment("Master switch for the whole bridge. When off, every behaviour below stops and Nekoma's Fixed and",
                        "Quark behave as they would without it: Nekoma's Fixed logs cannot be crawled or climbed, termites use",
                        "Nekoma's Fixed's own wood table, broken logs void their contents, Quark's own hollow logs come back to",
                        "the creative tabs and worldgen and can no longer take stored blocks. Sub-settings are kept and apply",
                        "again when switched back on. Takes effect immediately; the creative tab listing updates on the next",
                        "resource reload (F3+T) and chunks already generated keep their logs.")
                .define("enabled", true);
        BUILDER.pop();

        BUILDER.comment("Nekoma's Fixed hollow-log bridges.",
                        "[hollow_logs] and [hollow_log_unify] need BOTH Nekoma's Fixed and Quark --",
                        "with either absent every key in them is inert and Quark's hollow logs are",
                        "untouched. [hollow_log_fixes] needs Nekoma's Fixed ONLY and applies with or",
                        "without Quark.")
                .push("hollow_logs");

        ENABLE_CRAWL = BUILDER
                .comment("Whether Nekoma's Fixed's 12 hollow-log blocks can be crawled through by",
                        "Quark's Hollow Logs module, matching Quark's own hollow logs. Also gates",
                        "Quark's 'Crawl in Hollow Log' advancement firing off an NF log. Quark's own",
                        "'Enable Auto Crawl' setting and Hollow Logs module toggle are NOT touched by",
                        "this key and take precedence -- this only controls NF's side of the check.",
                        "true = default.")
                .define("enableCrawl", true);

        BUILDER.pop();

        BUILDER.comment("Hollow-log unification: when Nekoma's Fixed ships a hollow log for a wood,",
                        "Quark's version of that same log stops being a second, separate one.",
                        "REQUIRES BOTH Nekoma's Fixed AND Quark -- inert when either is absent.",
                        "None of these keys touches the recipe layer: the built-in datapack that",
                        "switches off ten of Quark's hollow-log recipes is presence-gated only, never",
                        "config-gated, because a recipe file is either loaded or it is not and that is",
                        "decided once when the datapack is read. Quark's own three Quark-wood hollow",
                        "logs (blossom, azalea, ancient) are never hidden or replaced by anything here.")
                .push("hollow_log_unify");

        UNIFY_HOLLOW_LOGS = BUILDER
                .comment("Master switch for this section. When false, every key below is ignored",
                        "and every behaviour listed here goes back to Quark's own defaults.",
                        "true = default.")
                .define("unifyHollowLogs", true);

        HIDE_QUARK_HOLLOW_LOGS_FROM_CREATIVE = BUILDER
                .comment("Whether Quark's ten vanilla-wood hollow logs are hidden from the creative",
                        "tabs (and from JEI, via Quark's own 'Hide Disabled Content' setting), so the",
                        "Nekoma's Fixed set is the only one shown. Existing blocks already placed in a",
                        "world keep working -- this only affects what is listed. TAKES EFFECT ON THE",
                        "NEXT RESOURCE RELOAD (F3+T, a resource-pack change, or a rejoin), since that",
                        "is when the creative tabs are rebuilt. true = default.")
                .define("hideQuarkHollowLogsFromCreative", true);

        SWAP_QUARK_HOLLOW_WORLDGEN = BUILDER
                .comment("Whether a hollow fallen log placed by Quark's world generator is the",
                        "Nekoma's Fixed hollow log for that wood instead of Quark's, so the hollow",
                        "logs found in the world match the ones the creative tabs offer. HOW OFTEN a",
                        "fallen log is hollow at all is still entirely Quark's own 'Hollow Chance'",
                        "setting; Quark's Fallen Logs module is not touched, and neither is any other",
                        "setting of it -- this only decides which block a hollow one is. Woods",
                        "Nekoma's Fixed has no hollow log for are left as Quark's. TAKES EFFECT ON THE",
                        "NEXT CHUNK GENERATED: chunks already generated keep whatever they were given.",
                        "true = default.")
                .define("swapQuarkHollowWorldgen", true);

        NF_DESIGN_FOR_QUARK_HOLLOW_LOGS = BUILDER
                .comment("Whether a Quark hollow log can have a block put inside it, the way a",
                        "Nekoma's Fixed one can. STORING ONLY. Turning this off stops NEW blocks going",
                        "in and nothing else: anything already stored still renders, still emits its",
                        "light, still comes back out with shears, and still seals the vertical bore",
                        "against climbing. Nothing stored can be hidden or trapped by this key.",
                        "true = default.")
                .define("nfDesignForQuarkHollowLogs", true);

        BUILDER.pop();

        BUILDER.comment("Nekoma's Fixed hollow-log fixes. REQUIRES NEKOMA'S FIXED ONLY -- these apply",
                        "with or without Quark, since each is worth having on its own.")
                .push("hollow_log_fixes");

        FIX_MANGROVE_TERMITE_MAPPING = BUILDER
                .comment("Whether minecraft:mangrove_log maps to nekomasfixed:hollow_mangrove_log.",
                        "Nekoma's Fixed's own table names the CHERRY log as mangrove's base block, so",
                        "cherry's entry overwrites it and mangrove is left out of the map entirely --",
                        "termites can't hollow a mangrove log and hollow_mangrove_log has no survival",
                        "source at all. Cherry is unaffected either way. true = default.")
                .define("fixMangroveTermiteMapping", true);

        DROP_STORED_CONTENTS_ON_BREAK = BUILDER
                .comment("Whether breaking a hollow log drops the item stored inside it. Without this,",
                        "only shearing gives it back and a pickaxe or axe voids it. Creative breaks",
                        "drop nothing, matching vanilla. Explosions and fire still void the contents.",
                        "true = default.")
                .define("dropStoredContentsOnBreak", true);

        ENABLE_VERTICAL_LADDER_CLIMB = BUILDER
                .comment("Whether a vertical Nekoma's Fixed hollow log can be climbed from inside its",
                        "bore, matching Quark's own hollow pillars. A log with a block stored in it is",
                        "sealed and is not climbable. Quark's own hollow logs are climbable regardless",
                        "of this key. true = default.")
                .define("enableVerticalLadderClimb", true);

        TERMITE_PALE_OAK = BUILDER
                .comment("Whether termites can hollow a pale oak log into",
                        "nekomasfixed:hollow_pale_oak_log. Nekoma's Fixed ships that block but never",
                        "puts pale oak in the termite's wood table, so without this the only survival",
                        "source for it is worldgen. Needs whichever mod adds pale oak itself (Vanilla",
                        "Backport) -- with it absent the row simply never resolves and nothing else",
                        "changes. true = default.")
                .define("termitePaleOak", true);

        TERMITE_QUARK_WOODS = BUILDER
                .comment("Whether termites can hollow Quark's own three woods -- blossom, azalea and",
                        "ancient -- into QUARK's own hollow logs for those woods. Nekoma's Fixed has no",
                        "hollow log for any of the three, so nothing is replaced here; this only lets",
                        "the termite work on a wood its table never listed. This key sits in the",
                        "Nekoma's Fixed-only section because the mixin it feeds is a Nekoma's Fixed-only",
                        "mixin: it resolves every wood by id at lookup time and skips a wood it cannot",
                        "find, so with Quark absent these three rows are inert and Quark needs no gate",
                        "of its own. true = default.")
                .define("termiteQuarkWoods", true);

        TERMITE_NETHER_STEMS = BUILDER
                .comment("Whether a termite can hollow a whole crimson or warped stem into",
                        "nekomasfixed:hollow_{crimson,warped}_stem, closing the gap left by Nekoma's",
                        "Fixed mapping only the hyphae for those two woods and never the stem. Does",
                        "NOT put termites in the Nether -- termite mounds still generate only in",
                        "savanna and desert, so this only fires when a player brings termites to a",
                        "stem or a stem to a mound. The organic source for these two blocks in the",
                        "Nether itself is worldgen, not this key. Both ids resolve at lookup time, so",
                        "this row is simply inert if either side is missing. true = default.")
                .define("termiteNetherStems", true);

        BUILDER.pop();

        SPEC = BUILDER.build();
    }
}
