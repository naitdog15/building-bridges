package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.compat.lso.tinkers.TinkersTemperatureConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import java.util.List;

/**
 * Catalog part 26: Tinkers Temperature (Cooling and Warmth traits, Heat, Frost and Temperature Immunity upgrades,
 * acting on Legendary Survival Overhaul). The spec is registered by the bridge itself
 * (TinkersTemperatureWiring.register, only when LSO, Tinkers' Construct and Tinkers Temog Core are all loaded), so
 * this part declares no {@link #newSpecs()}; the store reports unavailable, and the row greys out, when the file was
 * never registered. Config values are read only through the store, never at construction.
 */
public final class CatalogPart26 implements BridgeCatalogPart {

    public CatalogPart26() {}

    @Override
    public void contribute(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(TinkersTemperatureConfig.FILE);
        sink.store(ForgeSpecStore.of(TinkersTemperatureConfig.FILE, () -> TinkersTemperatureConfig.SPEC));
        sink.bridge(BridgeDef.builder("lso-tinkers-temperature")
                .name("Tinkers Temperature")
                .summary("Lets Tinkers' Construct armour, tools and staffs take on warm or cool traits in Legendary "
                        + "Survival Overhaul, and lets three anvil upgrades block heat or cold damage and pull your "
                        + "body temperature back toward comfortable.")
                .group(BridgeGroup.SURVIVAL)
                .requires("legendarysurvivaloverhaul", "tconstruct", "tinkers_temog_core")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:anvil")
                .note("Off leaves the modifiers on the gear but they do nothing. Only gear that is worn or held counts, never the inventory.")
                .note("The Cooling and Warmth traits shift LSO's target temperature toward comfortable on their good side and a little further the wrong way on their bad side. The upgrades block a share of heat or cold damage; the temperature and LSO's effects are still shown.")
                .note("Changes apply at the next temperature recalculation or damage hit. No restart is needed.")
                .build());
    }
}
