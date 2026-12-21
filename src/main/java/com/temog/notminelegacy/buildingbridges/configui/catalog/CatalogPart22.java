package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.NekomasShellPetsConfig;
import com.temog.notminelegacy.buildingbridges.config.SkreecherBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.ThermalIndexConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

/**
 * Catalog batch 22 (bridges missing from the inventory): LSL x NML thermal index, Nekoma's Nautilus Shell pets and
 * the Alex's Mobs x Deeper and Darker skreecher limiter.
 */
public final class CatalogPart22 implements BridgeCatalogPart {

    private static final String THERMAL_FILE = "buildingbridges/legendary-survival-lite-&-not-mine-legacy-thermal-index.toml";
    private static final String SHELL_FILE = "buildingbridges/nekomas-fixed-&-nautilus-shell-pets.toml";
    private static final String SKREECHER_FILE = "buildingbridges/alex-mobs-&-deeper-and-darker-skreecher.toml";

    public CatalogPart22() {}

    @Override
    public void contribute(CatalogSink sink) {
        // Registered only with Legendary Survival Lite and Not Mine Legacy both loaded; otherwise unavailable.
        String thermal = ForgeSpecStore.idFor(THERMAL_FILE);
        sink.store(ForgeSpecStore.of(THERMAL_FILE, () -> ThermalIndexConfig.SPEC));
        sink.bridge(BridgeDef.builder("lso-lite-nml-thermal-index")
                .name("Shared thermal index")
                .summary("Lets Not Mine Legacy's temperature scan ask Legendary Survival Lite's per-chunk index where "
                        + "heat sources are, instead of reading every block. Same results, less work.")
                .group(BridgeGroup.SURVIVAL)
                .requires("legendarysurvivallite", "notminelegacy")
                .scope(thermal)
                .master(MasterSpec.single(KeyRef.of(thermal, "compat.thermalindex.nml"), ApplyTiming.RESTART)
                        .withNote("Read once at server start."))
                .timing(ApplyTiming.RESTART)
                .note("The index itself is switched in Legendary Survival Lite's own [index] settings (off by default).")
                .icon("minecraft:magma_block")
                .build());

        String shell = ForgeSpecStore.idFor(SHELL_FILE);
        sink.store(ForgeSpecStore.of(SHELL_FILE, () -> NekomasShellPetsConfig.SPEC));
        sink.bridge(BridgeDef.builder("nekomas-fixed-nautilus-shell-pets")
                .name("Nautilus Shell pets")
                .summary("Nekoma's Fixed's Nautilus Shell can also pick up small pets from other mods, chosen by the "
                        + "#buildingbridges:nautilus_shell_pets entity tag.")
                .group(BridgeGroup.CREATURES)
                .requires("nekomasfixed")
                .scope(shell)
                .master(MasterSpec.single(KeyRef.of(shell, "nautilus_shell_pets.enableShellPets"), ApplyTiming.LIVE)
                        .withNote("Off: the shell behaves exactly as Nekoma's Fixed ships it."))
                .timing(ApplyTiming.LIVE)
                .note("Mobs already stored in a shell stay stored and can still be released.")
                .icon("minecraft:nautilus_shell")
                .build());

        String skreecher = ForgeSpecStore.idFor(SKREECHER_FILE);
        sink.store(ForgeSpecStore.of(SKREECHER_FILE, () -> SkreecherBridgeConfig.SPEC));
        sink.bridge(BridgeDef.builder("alex-mobs-deeper-darker-skreecher")
                .name("Skreechers only in the Otherside")
                .summary("Alex's Mobs skreechers spawn naturally only in the Deeper and Darker Otherside, not in the "
                        + "overworld deep dark. Eggs, spawners and commands still work everywhere.")
                .group(BridgeGroup.CREATURES)
                .requires("alexsmobs", "deeperdarker")
                .scope(skreecher)
                .master(MasterSpec.single(KeyRef.of(skreecher, "skreecher.enabled"), ApplyTiming.WORLD_RELOAD)
                        .withNote("The runtime spawn lock follows a /reload; the biome spawn-list part needs a world reload."))
                .timing(ApplyTiming.WORLD_RELOAD)
                .note("Skreechers already in a world are never removed by this bridge.")
                .icon("minecraft:sculk_shrieker")
                .build());
    }
}
