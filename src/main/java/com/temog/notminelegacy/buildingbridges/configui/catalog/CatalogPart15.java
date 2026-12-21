package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.AmMegafaunaToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.AmNatPredationToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.NaturalistAlligatorToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;
import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 15: Alex's Mobs megafauna behaviours, Alex's Mobs and Naturalist predation links, and the Naturalist
 * alligator bridge. None of the three had a config class, so each gets a master-only toggle spec (config.toggle
 * package). Their radii, timings and goal priorities are fixed in code and are shown as notes, not as settings.
 */
public final class CatalogPart15 implements BridgeCatalogPart {

    public CatalogPart15() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(
                new NewSpec(ModConfig.Type.COMMON, AmMegafaunaToggle.SPEC, AmMegafaunaToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, AmNatPredationToggle.SPEC, AmNatPredationToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, NaturalistAlligatorToggle.SPEC, NaturalistAlligatorToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        megafauna(sink);
        predation(sink);
        alligator(sink);
    }

    private static void megafauna(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(AmMegafaunaToggle.FILE);
        sink.store(ForgeSpecStore.of(AmMegafaunaToggle.FILE, () -> AmMegafaunaToggle.SPEC));
        sink.bridge(BridgeDef.builder("am-megafauna-behaviours")
                .name("Alex's Mobs Megafauna Behaviours")
                .summary("Gives Alex's Mobs rhinos, elephants, kangaroos, bison, crocodiles, caimans and blue jays "
                        + "extra instincts: charging, herd and calf defense, sleeping, wallowing and nest guarding.")
                .group(BridgeGroup.CREATURES)
                .requires("alexsmobs")
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect immediately, for animals that already exist as well. Sleeping and "
                                + "stunned animals are woken when it is switched off."))
                .timing(ApplyTiming.LIVE)
                .note("Off returns rhinos, caimans and crocodiles to Alex's Mobs' own melee and grab, and elephants "
                        + "and jays to their own interaction.")
                .note("Radii, timers and chances (herd alert range, home leash, wake locks) are fixed in code and "
                        + "cannot be changed here.")
                .note("The kangaroo and caiman fear reactions come from the shared ecosystem engine, not from this bridge.")
                .note("Rhino and elephant sleeping follows this switch only, not the Alex's Mobs and Naturalist sleep bridge.")
                .lasting("The elephant tusk health fix stays active (it repairs an Alex's Mobs bug)", true, null)
                .icon("minecraft:hay_block")
                .build());
    }

    private static void predation(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(AmNatPredationToggle.FILE);
        sink.store(ForgeSpecStore.of(AmNatPredationToggle.FILE, () -> AmNatPredationToggle.SPEC));
        sink.bridge(BridgeDef.builder("am-nat-predation")
                .name("Alex's Mobs and Naturalist Predation")
                .summary("Teaches Alex's Mobs and Naturalist predators to hunt each other's animals, and birds, "
                        + "dragonflies and frogs to catch insects.")
                .group(BridgeGroup.CREATURES)
                .optional("alexsmobs", "naturalist")
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect immediately for mobs that already exist."))
                .timing(ApplyTiming.LIVE)
                .note("Off only removes the extra targets; each mob keeps its own native hunting. A mob already "
                        + "chasing an extra target drops it when the switch is turned off.")
                .note("Which animal hunts which is fixed in code and in the ecosystem data files, so there are no "
                        + "per-species settings here.")
                .note("Each mod is optional: Naturalist insect hunting needs only Naturalist, frog hunting needs only Alex's Mobs, "
                        + "and cross-mod hunting needs both.")
                .note("Cockroach hunting and sleep-time hunting rules belong to their own bridges.")
                .icon("minecraft:beef")
                .build());
    }

    private static void alligator(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(NaturalistAlligatorToggle.FILE);
        sink.store(ForgeSpecStore.of(NaturalistAlligatorToggle.FILE, () -> NaturalistAlligatorToggle.SPEC));
        sink.bridge(BridgeDef.builder("naturalist-alligator-bridge")
                .name("Naturalist Alligator Overhaul")
                .summary("Makes Naturalist alligators swim, bask, grab and death-roll prey, guard their nests and "
                        + "be tamed from the egg.")
                .group(BridgeGroup.CREATURES)
                .requires("naturalist")
                .optional("alexsmobs")
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.NEXT_SPAWN)
                        .withNote("Combat, taming, goals and swimming switch on the next tick. The water pathfinder is "
                                + "always the bridge's and cannot be switched back while the bridge is installed."))
                .timing(ApplyTiming.NEXT_SPAWN)
                // State and swim mixins run on clients too and read the master through BridgeFlags.mirrored.
                .mirrorToClients()
                .note("Off returns alligators to Naturalist's own bite, hunting and floating, releases anyone being "
                        + "gripped, and lets taming data rest (taming no longer affects behaviour, and it comes back when switched on again).")
                .note("Nest guard radii, grip and flee timers and the death-roll damage are fixed in code and "
                        + "cannot be changed here.")
                .lasting("Alligators always use the bridge's water pathfinding, even when this switch is off",
                        true, null)
                .lasting("A movement speed the bridge already set on an alligator is not reverted", true, null)
                .icon("minecraft:scute")
                .build());
    }
}
