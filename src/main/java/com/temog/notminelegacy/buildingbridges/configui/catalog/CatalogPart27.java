package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartIconConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/** Catalog batch 27: Mediumcore-faced heart icons, one row per mod that changes the hearts. */
public final class CatalogPart27 implements BridgeCatalogPart {

    private static final String FILE = "buildingbridges/mediumcore-heart-icons-client.toml";

    public CatalogPart27() {}

    @Override
    public void contribute(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(FILE);
        sink.store(ForgeSpecStore.of(FILE, () -> MediumcoreHeartIconConfig.SPEC));
        row(sink, store, "vanilla", "Vanilla heart states", "mediumcore");
        row(sink, store, "mantle", "Mantle stacked hearts", "mediumcore", "mantle");
        row(sink, store, "bleeding", "Mixed Blessings bleeding hearts", "mediumcore", "mixedblessings");
        row(sink, store, "desiccated", "The Dunes desiccated hearts", "mediumcore", "thedunes");
        row(sink, store, "lifeShard", "Aether life shard hearts", "mediumcore", "aether");
        row(sink, store, "broken", "Legendary Survival broken hearts", "mediumcore", "legendarysurvivaloverhaul");
        row(sink, store, "temporary", "Temporary heart icons", "mediumcore", "bhc");
    }

    private static void row(CatalogSink sink, String store, String key, String name, String... mods) {
        sink.bridge(BridgeDef.builder("mediumcore-heart-icons-" + key.toLowerCase(java.util.Locale.ROOT))
                .name("Mediumcore: " + name)
                .summary(name + " carry Mediumcore's heart face while Mediumcore mode is on. Per player, never synced.")
                .group(BridgeGroup.VISUALS)
                .requires(mods)
                .scope(store, "icons." + key)
                .master(MasterSpec.single(KeyRef.of(store, "icons." + key), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:golden_apple")
                .build());
    }
}
