package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.ConcordBridgesToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkHollowLogStorageToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 16 (inventory rows 48-50): Quark Pickarang feel, Quark hollow log storage, Concord add-on bridges.
 * None of these had a config file, so each gets a vanilla-only toggle class with a single master key
 * {@code master.enabled}. The toggle classes are referenced only inside method bodies.
 */
public final class CatalogPart16 implements BridgeCatalogPart {

    public CatalogPart16() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(
                new NewSpec(ModConfig.Type.COMMON, QuarkPickarangFeelToggle.SPEC, QuarkPickarangFeelToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, QuarkHollowLogStorageToggle.SPEC, QuarkHollowLogStorageToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, ConcordBridgesToggle.SPEC, ConcordBridgesToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        // Quark Pickarang x Magic Boomerang feel (ITEMS)
        String pickarang = ForgeSpecStore.idFor(QuarkPickarangFeelToggle.FILE);
        sink.store(ForgeSpecStore.of(QuarkPickarangFeelToggle.FILE, () -> QuarkPickarangFeelToggle.SPEC));
        sink.bridge(BridgeDef.builder("quark-pickarang-feel")
                .name("Quark Pickarang x Magic Boomerang feel")
                .summary("Gives Quark's Pickarang the Magic Boomerang's charge-throw, charge bar, in-flight whoosh "
                        + "and floaty flight. Turn it off to get Quark's own instant throw back.")
                .group(BridgeGroup.ITEMS)
                .requires("quark", "remnantstars")
                .master(MasterSpec.single(KeyRef.of(pickarang, "master.enabled"), ApplyTiming.RESTART)
                        .withNote("The charge, whoosh and flight stop immediately. The shared throw and pickup "
                                + "sounds are set up at startup, so they change after a restart."))
                .timing(ApplyTiming.RESTART)
                .mirrorToClients()
                .latch("quark-pickarang-feel")
                .lasting("The Magic Boomerang keeps using Quark's throw and pickup sounds", false, ApplyTiming.RESTART)
                .note("On a multiplayer server the charge-throw follows the server's setting, so clients and server stay in step.")
                .note("Turning it off mid-charge simply drops the charge; the pickarang is never lost.")
                .icon("minecraft:iron_pickaxe")
                .build());

        // Quark hollow log storage (WORLD)
        String hollow = ForgeSpecStore.idFor(QuarkHollowLogStorageToggle.FILE);
        sink.store(ForgeSpecStore.of(QuarkHollowLogStorageToggle.FILE, () -> QuarkHollowLogStorageToggle.SPEC));
        sink.bridge(BridgeDef.builder("quark-hollow-log-storage")
                .name("Quark hollow log storage")
                .summary("Lets you place blocks inside Quark hollow logs and shows them in the opening. "
                        + "Turning it off stops new placements; shears still take out anything already stored.")
                .group(BridgeGroup.WORLD)
                .requires("quark", "nekomasfixed")
                .master(MasterSpec.single(KeyRef.of(hollow, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .lasting("Blocks already stored in hollow logs stay and are still shown", true, null)
                .note("New placements also need the Nekomas Quark master, the hollow log unify switch and the Quark hollow log design switch to be on; if any is off, placements are rejected even while this shows enabled.")
                .icon("minecraft:oak_log")
                .build());

        // Concord add-on bridges (CREATURES)
        String concord = ForgeSpecStore.idFor(ConcordBridgesToggle.FILE);
        sink.store(ForgeSpecStore.of(ConcordBridgesToggle.FILE, () -> ConcordBridgesToggle.SPEC));
        sink.bridge(BridgeDef.builder("concord-bridges")
                .name("Concord faction classification")
                .summary("Teaches Concord about the illagers of Illager Invasion, It Takes a Pillage and the "
                        + "Twilight Forest goblins so villagers and piglins chat and react to them as factions.")
                .group(BridgeGroup.CREATURES)
                .requires("nml_concord")
                .optional("illagerinvasion", "takesapillage", "twilightforest")
                .master(MasterSpec.single(KeyRef.of(concord, "master.enabled"), ApplyTiming.RESTART)
                        .withNote("Reputation recording stops at once; the faction registrations are removed after a restart."))
                .timing(ApplyTiming.RESTART)
                .latch("concord-bridges")
                .lasting("Illagers and goblins stay classified in Concord", false, ApplyTiming.RESTART)
                .lasting("This is a classification and reputation switch, not a whole-bridge master: the chat profiles ship in the data pack and stay active", true, null)
                .note("Each add-on mod is only used when it is installed.")
                .icon("minecraft:crossbow")
                .build());
    }
}
