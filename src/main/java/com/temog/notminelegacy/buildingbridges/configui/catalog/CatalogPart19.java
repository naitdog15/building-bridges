package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.AerbunnyOverhaulToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 19 (inventory rows 57-59): MidnightLib options fix, Jade tooltips, Aerbunny overhaul.
 * The first two are information-only rows with no master switch; the Aerbunny overhaul gets a vanilla-only
 * toggle class with a single master key {@code master.enabled}.
 */
public final class CatalogPart19 implements BridgeCatalogPart {

    public CatalogPart19() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(new NewSpec(ModConfig.Type.COMMON, AerbunnyOverhaulToggle.SPEC, AerbunnyOverhaulToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        // MidnightLib options screen crash workaround (FIXES, info only)
        sink.bridge(BridgeDef.builder("midnightlib-options-fix")
                .name("MidnightLib options screen fix")
                .summary("Hides MidnightLib's extra button on the Options screen, which would otherwise crash the game "
                        + "when Naturalist is installed. This safety fix always stays on.")
                .group(BridgeGroup.FIXES)
                .master(MasterSpec.none("Safety fix: turning it off would bring the Options screen crash back"))
                .timing(ApplyTiming.RESTART)
                .note("Applied once at game start, so it needs no setting. It skips itself when the Shuturmod fix is installed.")
                .icon("minecraft:barrier")
                .infoOnly()
                .build());

        // Jade tooltips (VISUALS, info only)
        sink.bridge(BridgeDef.builder("jade-integration")
                .name("Jade tooltips")
                .summary("Adds Building Bridges info to Jade tooltips, such as cockroach containers, ootheca and "
                        + "turtle egg hatch timers, and bear temper.")
                .group(BridgeGroup.VISUALS)
                .requires("jade")
                .master(MasterSpec.none("Configure these in Jade's own Plugins screen"))
                .timing(ApplyTiming.LIVE)
                .note("Each tooltip can be switched on or off in Jade > Plugins (entries named buildingbridges:...).")
                .note("Lines that belong to other bridges only appear while those bridges are on.")
                .icon("minecraft:spyglass")
                .infoOnly()
                .build());

        // Aerbunny overhaul (CREATURES)
        String aer = ForgeSpecStore.idFor(AerbunnyOverhaulToggle.FILE);
        sink.store(ForgeSpecStore.of(AerbunnyOverhaulToggle.FILE, () -> AerbunnyOverhaulToggle.SPEC));
        sink.bridge(BridgeDef.builder("aerbunny-overhaul")
                .name("Aerbunny overhaul")
                .summary("Gives Aerbunnies a new model, texture variants, a higher hop, a floaty descent, no fall damage "
                        + "and their own sounds. Turn it off to get the original Aether Aerbunny back.")
                .group(BridgeGroup.CREATURES)
                .requires("aether", "noaddedsugar")
                .master(MasterSpec.single(KeyRef.of(aer, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Takes effect straight away. Baby Aerbunnies get their normal speed back as they tick."))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .note("The baby model and variants also depend on No Added Sugar's own Aerbunny setting.")
                .icon("minecraft:rabbit_foot")
                .build());
    }
}
