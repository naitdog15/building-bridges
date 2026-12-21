package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.NekomasBundleDyesToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 20 (inventory rows 60-61): Nekoma dyes in VB bundle dyeing (toggle class with one master key) and
 * the internal soft bridges (information-only row, no master switch).
 */
public final class CatalogPart20 implements BridgeCatalogPart {

    public CatalogPart20() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(new NewSpec(ModConfig.Type.COMMON, NekomasBundleDyesToggle.SPEC, NekomasBundleDyesToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        String bundles = ForgeSpecStore.idFor(NekomasBundleDyesToggle.FILE);
        sink.store(ForgeSpecStore.of(NekomasBundleDyesToggle.FILE, () -> NekomasBundleDyesToggle.SPEC));
        sink.bridge(BridgeDef.builder("nekomas-bundle-dyes")
                .name("Nekoma dyes in bundle dyeing")
                .summary("Lets Nekoma's amber, aqua, indigo and maroon dyes colour bundles in Vanilla Backport's "
                        + "bundle recipe, and lists the Nekoma bundles in its bundle creative tab.")
                .group(BridgeGroup.ITEMS)
                .requires("nekomasfixed", "vanillabackport")
                .master(MasterSpec.single(KeyRef.of(bundles, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Crafting changes straight away; the creative tab updates when you rejoin the world."))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .note("When off, Vanilla Backport's own bundle dyeing is used unchanged; Nekoma dyes then give the nearest vanilla colour.")
                .icon("minecraft:bundle")
                .build());

        // Internal helpers: not user features, so no master switch.
        sink.bridge(BridgeDef.builder("internal-soft-bridges")
                .name("Internal soft bridges")
                .summary("Behind-the-scenes helpers that detect optional mods and look up their registry entries. "
                        + "They add no features of their own and have nothing to configure.")
                .group(BridgeGroup.FRAMEWORKS)
                .optional("noaddedsugar", "mixedblessings", "particle_effects", "untagged_mobs", "whatremains")
                .master(MasterSpec.none("Internal helpers, not a feature: nothing to switch"))
                .timing(ApplyTiming.LIVE)
                .note("Presence checks for No Added Sugar, Mixed Blessings, Particle Effects, Untagged Mobs and What Remains.")
                .note("The features that use them are listed as their own bridges.")
                .icon("minecraft:comparator")
                .infoOnly()
                .build());
    }
}
