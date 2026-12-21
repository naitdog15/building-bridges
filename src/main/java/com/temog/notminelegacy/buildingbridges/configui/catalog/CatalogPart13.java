package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.toggle.LsoFreezeNitrogenToggle;
import com.temog.notminelegacy.buildingbridges.config.toggle.LsoSereneSeasonsBreakerToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.FileStoreSchema;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;
import com.temog.notminelegacy.buildingbridges.configui.store.PropertiesFileStore;

import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog part 13: End bridge Blueprint slice order, LSO freezing and nitrogen chill, and the LSO
 * Serene Seasons breaker. Bridge-side config classes are referenced only inside {@link #contribute}
 * and {@link #newSpecs}; nothing here reads a value at construction.
 */
public final class CatalogPart13 implements BridgeCatalogPart {
    private static final String END_FILE = "buildingbridges/the-end-mixins.properties";

    public CatalogPart13() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(
                new NewSpec(ModConfig.Type.COMMON, LsoFreezeNitrogenToggle.SPEC, LsoFreezeNitrogenToggle.FILE),
                new NewSpec(ModConfig.Type.COMMON, LsoSereneSeasonsBreakerToggle.SPEC, LsoSereneSeasonsBreakerToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        endBlueprint(sink);
        freezeNitrogen(sink);
        sereneSeasons(sink);
    }

    // ------------------------------------------------------------------ end-bridge-blueprint

    private void endBlueprint(CatalogSink sink) {
        FileStoreSchema schema = FileStoreSchema.builder()
                .bool("blueprintEndSliceOrderFix", true,
                        "Sort Blueprint's End biome slices by id so the End layout does not change between launches. "
                                + "Changing it moves where modded End biomes generate in NEW chunks.")
                .timing("blueprintEndSliceOrderFix", ApplyTiming.RESTART)
                .build();
        sink.store(PropertiesFileStore.of(END_FILE, schema));
        String store = "props:" + END_FILE;
        sink.bridge(BridgeDef.builder("end-bridge-blueprint")
                .name("End bridge: Blueprint End slice-order fix")
                .summary("Sorts Blueprint's End biome slices by id so modded End biomes keep the same layout every launch. "
                        + "Needs a restart, and only affects End chunks that have not generated yet.")
                .group(BridgeGroup.WORLD)
                .requires("blueprint")
                .optional("endergetic")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "blueprintEndSliceOrderFix"), ApplyTiming.RESTART))
                .timing(ApplyTiming.RESTART)
                .icon("minecraft:end_stone")
                .note("Read once at game start by a mixin plugin, so a change needs a full restart and cannot apply live.")
                .note("Only the host or dedicated server file matters; the setting is per instance, not per world.")
                .note("The file also accepts 1/0, yes/no and on/off. Any other value is treated as on. This screen "
                        + "always writes true or false.")
                .note("The Endergetic part of the End bridge has no switch and is not affected by this setting.")
                .lasting("End chunks already generated keep their biomes", true, null)
                .build());
    }

    // ------------------------------------------------------------------ lso-freeze-nitrogen

    private void freezeNitrogen(CatalogSink sink) {
        sink.store(ForgeSpecStore.of(LsoFreezeNitrogenToggle.FILE, () -> LsoFreezeNitrogenToggle.SPEC));
        String store = ForgeSpecStore.idFor(LsoFreezeNitrogenToggle.FILE);
        sink.bridge(BridgeDef.builder("lso-freeze-nitrogen")
                .name("LSO: Freezing and nitrogen chill")
                .summary("Feeds the Mixed Blessings Freezing effect and Create Nuclear liquid nitrogen into Legendary "
                        + "Survival Overhaul's freeze timer, so they chill players through LSO's temperature rules.")
                .group(BridgeGroup.SURVIVAL)
                .requires("legendarysurvivaloverhaul")
                .optional("mixedblessings", "createnuclear")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:powder_snow_bucket")
                .note("Takes effect on the next player tick. Freezing needs Mixed Blessings; nitrogen needs Create Nuclear.")
                .note("Only does anything while LSO temperature is enabled. Chilling and damage also need LSO's Vanilla Freeze Enabled to be false. Off also stops the warm-reading thaw, so Freezing then runs its normal course.")
                .note("Damage pacing and the warm grace period are fixed in code and cannot be changed here.")
                .build());
    }

    // ------------------------------------------------------------------ lso-serene-seasons-breaker

    private void sereneSeasons(CatalogSink sink) {
        sink.store(ForgeSpecStore.of(LsoSereneSeasonsBreakerToggle.FILE, () -> LsoSereneSeasonsBreakerToggle.SPEC));
        String store = ForgeSpecStore.idFor(LsoSereneSeasonsBreakerToggle.FILE);
        sink.bridge(BridgeDef.builder("lso-serene-seasons-breaker")
                .name("LSO: Serene Seasons breaker and memo")
                .summary("Keeps a failed Serene Seasons lookup from permanently switching off LSO's seasonal features: "
                        + "it pauses and retries instead, and reuses same-tick results.")
                .group(BridgeGroup.FIXES)
                .requires("legendarysurvivaloverhaul", "sereneseasons")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:oak_sapling")
                .note("Off restores LSO's own behaviour, where one error disables its seasonal temperature, calendar, "
                        + "season cards, tooltips and bonemeal until restart. Keep this on.")
                .note("The fix itself is applied when the game starts. Turning it off applies to new lookups at once; a restart is recommended.")
                .note("Retry delay (1200 ticks) and the three retry windows are fixed in code.")
                .lasting("If LSO already switched its Serene Seasons features off, turning this back on does not restore them until restart", false, ApplyTiming.RESTART)
                .build());
    }
}
