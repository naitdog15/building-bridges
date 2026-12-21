package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import java.util.List;

/**
 * Catalog part 25: LSO Armour Temperature. The spec is registered by the bridge itself from
 * ArmourLsoWiring (only when Legendary Survival Overhaul is loaded), so this part declares no
 * {@link #newSpecs()}; the store reports unavailable, and the row greys out, when the file was
 * never registered. Config values are read only inside {@link #contribute}'s suppliers, never at
 * construction.
 */
public final class CatalogPart25 implements BridgeCatalogPart {

    public CatalogPart25() {}

    @Override
    public void contribute(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(LsoArmourTemperatureConfig.FILE);
        sink.store(ForgeSpecStore.of(LsoArmourTemperatureConfig.FILE, () -> LsoArmourTemperatureConfig.SPEC));
        sink.bridge(BridgeDef.builder("lso-armour-temperature")
                .name("Armour Temperature")
                .summary("Gives armour from the pack's mods a warm or cool lean in Legendary Survival Overhaul. "
                        + "Warm armour (phoenix, cindrite) holds off frostbite but brings heat stroke on faster; "
                        + "cool armour does the reverse.")
                .group(BridgeGroup.SURVIVAL)
                .requires("legendarysurvivaloverhaul")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:iron_chestplate")
                .note("Off gives Legendary Survival Overhaul's own armour values.")
                .note("Protection applies the next time armour is equipped. The temperature shift and speed changes apply at "
                        + "the next temperature recalculation. No restart is needed.")
                .note("The mod switches turn off a mod's armour protection and lean together. The two groups, vanilla metals "
                        + "and LSO's own armour, are off by default.")
                .build());
    }
}
