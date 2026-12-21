package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.BottleJarSuppressionToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.RetiredItemHiderToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.SoapCompatToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 18 (inventory rows 54-56): soap washing compat, bottle and jar suppression, retired item hider.
 * None of these had a config file, so each gets a vanilla-only toggle class with one master key
 * {@code master.enabled}. The toggle classes are referenced only inside method bodies.
 */
public final class CatalogPart18 implements BridgeCatalogPart {

    public CatalogPart18() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(
                new NewSpec(ModConfig.Type.COMMON, SoapCompatToggle.SPEC, SoapCompatToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, BottleJarSuppressionToggle.SPEC, BottleJarSuppressionToggle.FILE),
                new NewSpec(ModConfig.Type.CLIENT, RetiredItemHiderToggle.SPEC, RetiredItemHiderToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        // Soap washing compat (ITEMS)
        String soap = ForgeSpecStore.idFor(SoapCompatToggle.FILE);
        sink.store(ForgeSpecStore.of(SoapCompatToggle.FILE, () -> SoapCompatToggle.SPEC));
        sink.bridge(BridgeDef.builder("soap-compat")
                .name("Soap washing compat")
                .summary("Lets Supplementaries soap wash Alex's Mobs rainbow jelly, rhino horn potion and rainbow "
                        + "glass, and clean Naturalist bears of honey and berry stains.")
                .group(BridgeGroup.ITEMS)
                .requires("supplementaries")
                .optional("alexsmobs", "naturalist")
                .master(MasterSpec.single(KeyRef.of(soap, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .note("Needs Supplementaries plus Alex's Mobs or Naturalist; each half is only used when its mod is installed.")
                .note("Turning it off leaves soap with its normal Supplementaries uses and no soap is spent on these mobs.")
                .icon("minecraft:water_bucket")
                .build());

        // Bottle and jar suppression (ITEMS)
        String bottle = ForgeSpecStore.idFor(BottleJarSuppressionToggle.FILE);
        sink.store(ForgeSpecStore.of(BottleJarSuppressionToggle.FILE, () -> BottleJarSuppressionToggle.SPEC));
        sink.bridge(BridgeDef.builder("bottle-jar-suppression")
                .name("Bottle and jar suppression")
                .summary("Swaps Buzzier Bees' silverfish, bee and endermite bottles for Supplementaries jars, hides "
                        + "the bottles in creative and JEI, and lets Naturalist fireflies be caught in jars.")
                .group(BridgeGroup.ITEMS)
                .requires("supplementaries")
                .optional("buzzier_bees", "naturalist", "twilightforest", "jei")
                .master(MasterSpec.single(KeyRef.of(bottle, "master.enabled"), ApplyTiming.RESOURCE_RELOAD)
                        .withNote("Bottle and jar interactions change at once. Creative tabs and JEI update on their next "
                                + "reload, and the firefly jar recipe and model overrides are not switched by this toggle."))
                .timing(ApplyTiming.RESOURCE_RELOAD)
                .mirrorToClients()
                .lasting("The firefly jar recipe and model overrides stay loaded while the bridge's mods are present, whatever this toggle says", false, ApplyTiming.RESTART)
                .note("The silverfish bottle needs Supplementaries; bee and endermite bottles also need Buzzier Bees; firefly jars need Naturalist and Twilight Forest.")
                .note("Creative tabs refresh when you rejoin the world or the creative inventory is rebuilt; JEI refreshes on a JEI reload.")
                .icon("minecraft:glass_bottle")
                .build());

        // Retired item hider (FIXES, client only)
        String retired = ForgeSpecStore.idFor(RetiredItemHiderToggle.FILE);
        sink.store(ForgeSpecStore.of(RetiredItemHiderToggle.FILE, () -> RetiredItemHiderToggle.SPEC));
        sink.bridge(BridgeDef.builder("retired-item-hider")
                .name("Retired item hider")
                .summary("Hides retired duplicate items from creative tabs and JEI. Nothing is removed from the game, "
                        + "so existing items, recipes and /give keep working.")
                .group(BridgeGroup.FIXES)
                .optional("jei")
                .master(MasterSpec.single(KeyRef.of(retired, "master.enabled"), ApplyTiming.RESOURCE_RELOAD)
                        .withNote("Takes effect the next time the creative inventory or JEI reloads."))
                .timing(ApplyTiming.RESOURCE_RELOAD)
                .note("This setting is per player: it only changes what your own client shows.")
                .note("The list of hidden items is the text file config/buildingbridges/retired-items.txt, one item id per line. Edit it by hand and restart.")
                .icon("minecraft:barrier")
                .build());
    }
}
