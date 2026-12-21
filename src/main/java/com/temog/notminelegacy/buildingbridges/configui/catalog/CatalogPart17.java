package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.CapybaraSnoutPerchToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.ChestVariantsToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.CrossFieldRule;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;
import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 17: the DNL Great Bottle (external What Remains SERVER spec, no Building Bridges flag), variant
 * mounted chests and the capybara snout perch (both with a new master-only toggle spec in config.toggle).
 * Nothing here references What Remains or Dungeon Now Loading classes; the Great Bottle is reached by file name only.
 */
public final class CatalogPart17 implements BridgeCatalogPart {

    /** What Remains' Great Bottle spec file (SERVER type, registered by that mod). */
    private static final String GREAT_BOTTLE_FILE = "whatremains/dungeonnowloading-&-whatremains-great-bottle.toml";

    public CatalogPart17() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(
                new NewSpec(ModConfig.Type.COMMON, ChestVariantsToggle.SPEC, ChestVariantsToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, CapybaraSnoutPerchToggle.SPEC, CapybaraSnoutPerchToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        // ---- dnl-great-bottle: external spec, master is What Remains' own greatBottle.enabled ----
        String gb = ForgeSpecStore.idFor(GREAT_BOTTLE_FILE);
        sink.store(ForgeSpecStore.foreign("whatremains", GREAT_BOTTLE_FILE));
        KeyRef rollMin = KeyRef.of(gb, "greatBottle.stats.unresolvedThrowRollMin");
        KeyRef rollMax = KeyRef.of(gb, "greatBottle.stats.unresolvedThrowRollMax");
        sink.bridge(BridgeDef.builder("dnl-great-bottle")
                .name("Dungeon Now Loading: Great Bottle")
                .summary("Turns the Dungeon Now Loading Great Bottle into a refillable XP vessel you can fill from your own "
                        + "experience or from nearby orbs and cash out by throwing. Off, it behaves exactly as that mod ships it.")
                .group(BridgeGroup.ITEMS)
                .requires("dungeonnowloading", "whatremains")
                .scope(gb)
                .master(MasterSpec.single(KeyRef.of(gb, "greatBottle.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect straight away. Stacks of bottles that already hold XP keep their data."))
                .timing(ApplyTiming.LIVE)
                .override(KeyOverride.at(gb, "greatBottle.gates.fixDnlReloadBug")
                        .note("A bug repair that always applies, even when the whole bridge is off."))
                .override(KeyOverride.at(gb, "greatBottle.stats.emptyStackSize")
                        .note("Bottles already sitting in an open container may show their old stack limit until it is reopened."))
                .override(KeyOverride.at(gb, "greatBottle.stats.fullStackSize")
                        .note("Bottles already sitting in an open container may show their old stack limit until it is reopened."))
                .rule(CrossFieldRule.warn("The minimum throw roll is above the maximum; the two will be swapped when the config loads.",
                        v -> {
                            Object lo = v.get(rollMin), hi = v.get(rollMax);
                            return !(lo instanceof Number a) || !(hi instanceof Number b) || a.intValue() <= b.intValue();
                        }, rollMin, rollMax))
                .note("These settings belong to What Remains and are saved in its own server config file, so on a server only an operator can change them.")
                .note("Every setting below is ignored while the bridge is off, except the reload bug repair.")
                .note("Turning the bridge off does not strip stored XP from bottles; they simply stack to 64 and throw as stock bottles.")
                .lasting("XP already stored on a bottle stays on it and returns when the bridge is switched back on", true, null)
                .icon("minecraft:experience_bottle")
                .build());

        // ---- chest-variants ----
        String cv = ForgeSpecStore.idFor(ChestVariantsToggle.FILE);
        sink.store(ForgeSpecStore.of(ChestVariantsToggle.FILE, () -> ChestVariantsToggle.SPEC));
        sink.bridge(BridgeDef.builder("chest-variants")
                .name("Variant Mounted Chests")
                .summary("Shows the right chest look (Quark, Ascended Quark or Twilight Forest chests) on donkeys, mules and "
                        + "capybaras. Off, they show plain chests and capybaras ignore variant chest items.")
                .group(BridgeGroup.CREATURES)
                .optional("quark", "ascended_quark", "twilightforest", "capybara_uam")
                .scope(cv)
                .master(MasterSpec.single(KeyRef.of(cv, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect straight away; looks already drawn are hidden immediately."))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .note("Needs at least one of Quark, Ascended Quark or Twilight Forest installed. Capybaras also need Capybara UAM.")
                .note("Which chests are supported comes from the installed mods and is not editable here.")
                .note("A variant chest already stored on a capybara is kept while off and still drops as that item; its look returns when the bridge is on again.")
                .icon("minecraft:chest")
                .build());

        // ---- capybara-snout-perch ----
        String sp = ForgeSpecStore.idFor(CapybaraSnoutPerchToggle.FILE);
        sink.store(ForgeSpecStore.of(CapybaraSnoutPerchToggle.FILE, () -> CapybaraSnoutPerchToggle.SPEC));
        sink.bridge(BridgeDef.builder("capybara-snout-perch")
                .name("Capybara Snout Perch")
                .summary("Lets small ducklings from Naturalist hop onto a capybara's snout and perch there. "
                        + "Off, newly loaded ducks no longer get that behaviour.")
                .group(BridgeGroup.CREATURES)
                .requires("capybara_uam", "naturalist")
                .scope(sp)
                .master(MasterSpec.single(KeyRef.of(sp, "master.enabled"), ApplyTiming.NEXT_SPAWN)
                        .withNote("Applies to ducks that join the world after the change; ducks already loaded keep the behaviour until they unload."))
                .timing(ApplyTiming.NEXT_SPAWN)
                .note("Which animals may perch and the size limit are decided by Capybara UAM, not here.")
                .note("The perch priority and chance are fixed and cannot be changed here.")
                .note("Needs a Capybara UAM build that includes the snout perch goal; older builds leave the bridge inactive.")
                .icon("minecraft:feather")
                .build());
    }
}
