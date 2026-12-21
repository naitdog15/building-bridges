package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.EnderWatcherStardustToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 24 (bridge missing from the inventory): Quark Ender Watcher x Remnant Stars Stardust network
 * (new toggle).
 */
public final class CatalogPart24 implements BridgeCatalogPart {

    public CatalogPart24() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(new NewSpec(ModConfig.Type.COMMON, EnderWatcherStardustToggle.SPEC, EnderWatcherStardustToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(EnderWatcherStardustToggle.FILE);
        sink.store(ForgeSpecStore.of(EnderWatcherStardustToggle.FILE, () -> EnderWatcherStardustToggle.SPEC));
        sink.bridge(BridgeDef.builder("quark-ender-watcher-stardust")
                .name("Ender Watcher feeds the Stardust network")
                .summary("A watched Quark Ender Watcher sends the watching player's position into an adjacent "
                        + "Remnant Stars Stardust Current wire, like a sculk vibration source.")
                .group(BridgeGroup.ITEMS)
                .requires("quark", "remnantstars")
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:ender_eye")
                .build());
    }
}
