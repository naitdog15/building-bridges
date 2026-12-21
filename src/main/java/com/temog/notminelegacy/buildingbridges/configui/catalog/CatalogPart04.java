package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.BearConfig;
import com.temog.notminelegacy.buildingbridges.config.EndDragonFightConfig;
import com.temog.notminelegacy.buildingbridges.config.HeartPreviewConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.CrossFieldRule;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import java.util.Map;

/**
 * Catalog batch 04: Naturalist Bears, the End dragon fight, and the Mediumcore heart preview.
 * Only references BB config classes inside {@link #contribute}; never a gate or handler class.
 */
public final class CatalogPart04 implements BridgeCatalogPart {

    private static final String BEARS_FILE = "buildingbridges/alex-mobs-&-naturalist-bears.toml";
    private static final String END_FILE = "buildingbridges/endergetic-&-true-ending-dragon-fight.toml";
    private static final String HEART_FILE = "buildingbridges/heart-preview-client.toml";

    public CatalogPart04() {}

    @Override
    public void contribute(CatalogSink sink) {
        bears(sink);
        endDragonFight(sink);
        heartPreview(sink);
    }

    // ---------------------------------------------------------------- bears

    private static int num(Map<KeyRef, Object> m, KeyRef k) {
        return ((Number) m.get(k)).intValue();
    }

    private static void bears(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(BEARS_FILE);
        sink.store(ForgeSpecStore.of(BEARS_FILE, () -> BearConfig.SPEC));

        KeyRef tributeMin = KeyRef.of(store, "bear.temper.tributeMin");
        KeyRef tributeMax = KeyRef.of(store, "bear.temper.tributeMax");
        KeyRef coopMin = KeyRef.of(store, "bear.riding.steerCoopMin");
        KeyRef coopMax = KeyRef.of(store, "bear.riding.steerCoopMax");
        KeyRef stubMin = KeyRef.of(store, "bear.riding.steerStubMin");
        KeyRef stubMax = KeyRef.of(store, "bear.riding.steerStubMax");

        sink.bridge(BridgeDef.builder("alex-mobs-naturalist-bears")
                .name("Naturalist Bears")
                .summary("Bears live in dens with resident families, can be tamed and ridden, forage, hunt in water and "
                        + "tear through cobwebs. Adds Alex's Mobs Grizzly drops to Naturalist's Brown Bears.")
                .group(BridgeGroup.CREATURES)
                .requires("naturalist")
                .optional("alexsmobs", "regions_unexplored", "remnantstars")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "master.enabled"), ApplyTiming.NEXT_SPAWN)
                        .withNote("Applies to bears created or loaded after the change. Bears already in loaded chunks "
                                + "keep their current behaviour until they unload."))
                .timing(ApplyTiming.NEXT_SPAWN)
                .icon("minecraft:honey_bottle")
                .note("While the bridge is off, tamed bears act as plain Naturalist bears. Their taming, temper, den and "
                        + "home data is kept and returns when a bear loads again after the bridge is switched back on.")
                .note("Den placement settings only affect chunks and bears generated afterwards. Existing dens never change.")
                .note("Goal, temper and combat numbers are read each time they are used, but only by bears that took part "
                        + "in the bridge when they were created.")
                .lasting("Bear dens already generated stay in the world", true, null)
                // Timing hints: worldgen keys apply to new chunks, spawn-time keys to new bears.
                .override(KeyOverride.at(store, "master.enabled").timing(ApplyTiming.NEXT_SPAWN))
                .override(KeyOverride.at(store, "bear.denRarity").timing(ApplyTiming.NEW_CHUNKS)
                        .note("0.0 to 1.0, a probability per eligible chunk. 0.25 is about one chunk in four."))
                .override(KeyOverride.at(store, "bear.placement.searchChunks").timing(ApplyTiming.NEXT_SPAWN))
                .override(KeyOverride.at(store, "bear.placement.noCaveSpawnPercent").timing(ApplyTiming.NEXT_SPAWN))
                .override(KeyOverride.at(store, "bear.placement.denSpawnBiomes").timing(ApplyTiming.NEW_CHUNKS)
                        .label("Den biomes")
                        .note("One entry per line: a biome id (namespace:path) or a biome tag starting with #. "
                                + "Worldgen only tries inside the buildingbridges:has_bear_den tag; extra biomes need a data pack to join it. "
                                + "The default depends on which mods are installed."))
                .override(KeyOverride.at(store, "bear.den.maxHorizontalSpan").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.den.maxVerticalSpan").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.den.minAirVolume").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.den.mossPercent").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.den.cobwebPercent").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.den.hollowLogPercent").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.residents.spawnDenResidents").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.residents.maxAdults").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.residents.secondAdultChance").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.residents.maxCubs").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.residents.cubChancePercent").timing(ApplyTiming.NEW_CHUNKS))
                .override(KeyOverride.at(store, "bear.temper.tributeMin")
                        .note("Must not be higher than the maximum tribute. Whole number of items."))
                .override(KeyOverride.at(store, "bear.temper.tributeMax")
                        .note("Must not be lower than the minimum tribute. Whole number of items."))
                .override(KeyOverride.at(store, "bear.riding.steerCoopMin")
                        .note("Ticks. Must not be higher than the cooperative maximum."))
                .override(KeyOverride.at(store, "bear.riding.steerCoopMax")
                        .note("Ticks. Must not be lower than the cooperative minimum."))
                .override(KeyOverride.at(store, "bear.riding.steerStubMin")
                        .note("Ticks. Must not be higher than the stubborn maximum."))
                .override(KeyOverride.at(store, "bear.riding.steerStubMax")
                        .note("Ticks. Must not be lower than the stubborn minimum."))
                .override(KeyOverride.at(store, "bear.grizzlyOverride.overrideGrizzlyWithBrown")
                        .note("Needs Alex's Mobs. When off, the drops and Bear Dust ritual below do nothing."))
                .override(KeyOverride.at(store, "bear.grizzlyOverride.enableOverriddenDrops")
                        .note("Only applies while the Grizzly override above is on."))
                .override(KeyOverride.at(store, "bear.grizzlyOverride.bearDustDropChance")
                        .note("A chance from 0.0 to 1.0, not a percent. 0.01 is one in a hundred. Only applies while the Grizzly override is on."))
                .override(KeyOverride.at(store, "bear.grizzlyOverride.enableBearDustRitual")
                        .note("Only applies while the Grizzly override above is on."))
                .rule(CrossFieldRule.block("Tribute minimum cannot be higher than the maximum.",
                        m -> num(m, tributeMin) <= num(m, tributeMax), tributeMin, tributeMax))
                .rule(CrossFieldRule.block("Cooperative steering minimum cannot be higher than the maximum.",
                        m -> num(m, coopMin) <= num(m, coopMax), coopMin, coopMax))
                .rule(CrossFieldRule.block("Stubborn steering minimum cannot be higher than the maximum.",
                        m -> num(m, stubMin) <= num(m, stubMax), stubMin, stubMax))
                .build());
    }

    // ------------------------------------------------- End dragon fight

    private static void endDragonFight(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(END_FILE);
        sink.store(ForgeSpecStore.of(END_FILE, () -> EndDragonFightConfig.SPEC));

        sink.bridge(BridgeDef.builder("endergetic-true-ending-dragon-fight")
                .name("End Dragon Fight")
                .summary("Choose how the main End island looks (Endergetic or vanilla) and whether True Ending or the "
                        + "ordinary dragon fight runs.")
                .group(BridgeGroup.WORLD)
                .optional("endergetic", "mr_limesplatus_ending")
                .scope(store)
                .master(MasterSpec.none("Mode bridge: pick the arena look and fight in settings; there is no off"))
                .timing(ApplyTiming.RESTART)
                .icon("minecraft:dragon_egg")
                .note("The arena look only applies before the End is first visited. A world whose End is already built keeps its look.")
                .note("The fight choice needs a restart or /reload. True Ending can also be a data pack, which this screen cannot detect.")
                .note("Boss and victory music is applied once per world when True Ending first becomes active; later changes need "
                        + "/function true_ending:settings/3.")
                .note("Defaults (Endergetic arena, True Ending fight) leave both mods exactly as they ship.")
                .lasting("End arenas already built keep their look", true, null)
                .lasting("End repair assets are always shipped", true, null)
                .mirror(KeyRef.of(store, "dragon_fight.arena"))
                .override(KeyOverride.at(store, "dragon_fight.arena").timing(ApplyTiming.RESTART).label("Arena look")
                        .note("Needs Endergetic Expansion. Set it before the End is first visited."))
                .override(KeyOverride.at(store, "dragon_fight.fight").timing(ApplyTiming.RESTART).label("Boss fight")
                        .note("TRUE_ENDING needs True Ending (mod or data pack). Changing it needs a restart or /reload."))
                .override(KeyOverride.at(store, "dragon_fight.trueEndingMusic").timing(ApplyTiming.RESTART)
                        .note("Only matters while the boss fight is TRUE_ENDING. Applied once per world."))
                .build());
    }

    // ------------------------------------------------------ heart preview

    private static void heartPreview(CatalogSink sink) {
        String store = ForgeSpecStore.idFor(HEART_FILE);
        sink.store(ForgeSpecStore.of(HEART_FILE, () -> HeartPreviewConfig.SPEC));

        sink.bridge(BridgeDef.builder("heart-preview")
                .name("Mediumcore Heart Preview")
                .summary("Shows what a held yellow, green or blue heart would give: the max health it would restore as "
                        + "flashing containers, and the temporary overflow hearts it would grant as flashing gold, on the "
                        + "health bar. Per player, never synced.")
                .group(BridgeGroup.VISUALS)
                .optional("mediumcore")
                .scope(store)
                .master(MasterSpec.single(KeyRef.of(store, "heartPreview.enabled"), ApplyTiming.LIVE))
                .timing(ApplyTiming.LIVE)
                .icon("minecraft:golden_apple")
                .note("Turning this off also hides the gold temporary hearts row, not only the preview.")
                .note("Has no visible effect without Mediumcore.")
                .build());
    }
}
