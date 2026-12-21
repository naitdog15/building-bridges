package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.NekomasTrialsConfig;
import com.temog.notminelegacy.buildingbridges.config.QuietStartConfig;
import com.temog.notminelegacy.buildingbridges.config.SleepAnimationClientConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/**
 * Catalog part 02: Wildfire arena and drops, Quiet Start, CAC sleep animations (client).
 * Only compile-time constants are static; BB config classes are touched only inside {@link #contribute}.
 */
public final class CatalogPart02 implements BridgeCatalogPart {

    public CatalogPart02() {}

    @Override
    public void contribute(CatalogSink sink) {
        wildfire(sink);
        quietStart(sink);
        cacSleepClient(sink);
    }

    private static void wildfire(CatalogSink sink) {
        final String file = "buildingbridges/nekomas-fixed-&-new-trials-wildfire.toml";
        String store = ForgeSpecStore.idFor(file);
        sink.store(ForgeSpecStore.of(file, () -> NekomasTrialsConfig.SPEC));
        sink.bridge(BridgeDef.builder("nekomas-fixed-new-trials-wildfire")
                .name("Wildfire Arena and Drops")
                .summary("Adds New Trials keys to the Nether fortress Wildfire arena and gives the Wildfire a chance to drop a breeze rod.")
                .group(BridgeGroup.ITEMS)
                .requires("nekomasfixed", "ntrials")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.DATAPACK_RELOAD))
                .timing(ApplyTiming.DATAPACK_RELOAD)
                .override(KeyOverride.at(store, "wildfire_arena.enableTrialKeyRewards")
                        .label("Arena trial key rewards")
                        .note("Section switch. The trial key counts below only matter while this is on."))
                .override(KeyOverride.at(store, "wildfire_drops.enableBreezeRod")
                        .label("Wildfire breeze rod drop")
                        .note("Second independent switch. The chance and looting values below only matter while this is on."))
                .override(KeyOverride.at(store, "wildfire_arena.trialKeyCount").step(1))
                .override(KeyOverride.at(store, "wildfire_arena.ominousTrialKeyCount").step(1))
                .override(KeyOverride.at(store, "wildfire_drops.breezeRodChance").step(0.05))
                .override(KeyOverride.at(store, "wildfire_drops.breezeRodLootingBoost").step(0.05))
                .note("Loot tables are only rebuilt on world load or /reload, so changes show up after one of those.")
                .note("Nothing is changed in place: turning this off leaves the Nekoma's Fixed loot exactly as it ships.")
                .icon("minecraft:blaze_rod")
                .build());
    }

    private static void quietStart(CatalogSink sink) {
        final String file = "buildingbridges/aether-&-alex-mobs-&-tinkers-construct-&-untagged-mobs-quiet-start.toml";
        String store = ForgeSpecStore.idFor(file);
        sink.store(ForgeSpecStore.of(file, () -> QuietStartConfig.SPEC));
        sink.bridge(BridgeDef.builder("quiet-start")
                .name("Quiet Start")
                .summary("Hides the Untagged Mobs startup menus and takes back the starter books that Tinkers' Construct, Alex's Mobs and the Aether hand out.")
                .group(BridgeGroup.FIXES)
                .optional("untagged_mobs", "tconstruct", "alexsmobs", "aether")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.NEXT_LOGIN))
                .timing(ApplyTiming.NEXT_LOGIN)
                .override(KeyOverride.at(store, "untagged_mobs.suppressStartupScreen")
                        .timing(ApplyTiming.NEXT_LOGIN)
                        .note("A menu that is already open stays open; this applies from the next login."))
                .override(KeyOverride.at(store, "starting_books.removeStartingBooks")
                        .timing(ApplyTiming.NEXT_LOGIN)
                        .note("Books that were already taken back are not returned."))
                .override(KeyOverride.at(store, "starting_books.items")
                        .timing(ApplyTiming.NEXT_LOGIN)
                        .note("Item ids such as modid:book. Unknown ids are ignored, so ids of mods that are not installed are fine."))
                .override(KeyOverride.at(store, "starting_books.loginWindowTicks")
                        .timing(ApplyTiming.NEXT_LOGIN).step(20)
                        .note("20 ticks = 1 second."))
                .override(KeyOverride.at(store, "starting_books.dimensionWindowTicks")
                        .timing(ApplyTiming.NEXT_LOGIN).step(20)
                        .note("20 ticks = 1 second."))
                .note("The mods' own settings are the cleaner fix and stop the gift entirely; see the comments in the config file.")
                .lasting("Starter books that were already removed are not given back", true, null)
                .icon("minecraft:writable_book")
                .build());
    }

    private static void cacSleepClient(CatalogSink sink) {
        final String file = "buildingbridges/critters-and-companions-sleep-animations-client.toml";
        String store = ForgeSpecStore.idFor(file);
        sink.store(ForgeSpecStore.of(file, () -> SleepAnimationClientConfig.SPEC));
        // Option lists mirror the private VARIANTS map in SleepAnimationClientConfig (kept private there).
        sink.bridge(BridgeDef.builder("critters-and-companions-sleep-animations-client")
                .name("CAC Sleep Animations (client)")
                .summary("Sleep poses, breathing and closed eyes for Critters and Companions mobs. A personal preference stored on this client only.")
                .group(BridgeGroup.VISUALS)
                .requires("crittersandcompanions", "geckolib")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "sleep.animation.animEnabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .override(variant(store, "ferret", "curl", "sprawl"))
                .override(variant(store, "red_panda", "curl", "loaf"))
                .override(variant(store, "otter", "float", "curl", "belly_up"))
                .override(variant(store, "shima_enaga", "tuck", "puff"))
                .override(variant(store, "snail", "retract"))
                .override(KeyOverride.at(store, "sleep.animation.speedMultiplier").step(0.05))
                .override(KeyOverride.at(store, "sleep.animation.breathingIntensity").step(0.05))
                .override(KeyOverride.at(store, "sleep.animation.closedEyes")
                        .note("Also needs the master switch on."))
                .override(KeyOverride.at(store, "sleep.animation.babyClips")
                        .note("Baby clips and baby eyelids only act while Added Sugar's Tiny Takeover baby pack is active."))
                .override(KeyOverride.at(store, "sleep.animation.useNativeClips")
                        .note("Only affects ferret, red panda and snail for variants set to auto."))
                .note("Client preference, not synced. Explicit variants apply immediately on each resolve; only auto keeps the variant already playing.")
                .icon("minecraft:white_bed")
                .build());
    }

    private static KeyOverride variant(String store, String mob, String... extra) {
        String[] all = new String[extra.length + 2];
        all[0] = "auto";
        all[1] = "native";
        System.arraycopy(extra, 0, all, 2, extra.length);
        return KeyOverride.at(store, "sleep.animation." + mob + "Variant").choices(all);
    }
}
