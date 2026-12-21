package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepConfig;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.config.toggle.ForestDasherToggle;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;

import net.minecraftforge.fml.config.ModConfig;

import java.util.List;

/**
 * Catalog batch 23 (bridges missing from the inventory): Critters and Companions x Naturalist snails and dragonflies,
 * Alex's Mobs and Naturalist native sleep (the COMMON half; the CLIENT animation rows are batches 02 and 06), and the
 * Naturalist Forest Dasher x Mixed Blessings potion swap (new toggle).
 */
public final class CatalogPart23 implements BridgeCatalogPart {

    private static final String CRITTERS_FILE = CrittersBridgeConfig.FILE;
    private static final String SLEEP_FILE = "buildingbridges/alex-mobs-&-naturalist-sleep.toml";

    public CatalogPart23() {}

    @Override
    public List<NewSpec> newSpecs() {
        return List.of(new NewSpec(ModConfig.Type.COMMON, ForestDasherToggle.SPEC, ForestDasherToggle.FILE));
    }

    @Override
    public void contribute(CatalogSink sink) {
        String critters = ForgeSpecStore.idFor(CRITTERS_FILE);
        sink.store(ForgeSpecStore.of(CRITTERS_FILE, () -> CrittersBridgeConfig.SPEC));
        KeyRef crittersOn = KeyRef.of(critters, "master.enabled");
        sink.bridge(BridgeDef.builder("critters-naturalist-snails-dragonflies")
                .name("Snails and dragonflies: Critters and Companions x Naturalist")
                .summary("Merges the two mods' snails and dragonflies: one spawn set, colours, buckets, snail eggs, "
                        + "sounds and sleep for the shared critters.")
                .group(BridgeGroup.CREATURES)
                .requires("crittersandcompanions", "naturalist")
                .scope(critters)
                .master(MasterSpec.single(crittersOn, ApplyTiming.WORLD_RELOAD)
                        .withNote("Conversion, bucket, colours, eggs, sleep and sounds stop at once. The natural spawn lists are read when the world loads, so Naturalist's snail and dragonfly spawns come back after a world reload."))
                .timing(ApplyTiming.LIVE)
                .mirrorToClients()
                .override(KeyOverride.at(critters, "spawns.supersedeSnailSpawns").timing(ApplyTiming.WORLD_RELOAD))
                .override(KeyOverride.at(critters, "spawns.supersedeDragonflySpawns").timing(ApplyTiming.WORLD_RELOAD))
                .note("Each part still has its own on/off setting; the master switches all of them off together and keeps their values.")
                .note("Off also stops the Naturalist-style audio and the Gary name rule, shows Naturalist's snail and dragonfly spawn eggs again in creative and JEI, and restores Critters and Companions' own ambient sounds while mobs sleep (the other mods' own behaviour comes back).")
                .note("The Mob Collision Registry is a separate bridge: while it is on it still suppresses Naturalist's snail and dragonfly natural spawns.")
                .lasting("Critters and Companions snails and dragonflies already converted stay converted (the conversion cannot be undone by the switch; /buildingbridges convert_legacy reverse still works)", true, null)
                .lasting("Snail colours, dragonfly variants and egg pregnancies already stored on mobs are kept and still shown", true, null)
                .lasting("The command /buildingbridges convert_legacy works whatever this switch says", true, null)
                .icon("minecraft:slime_ball")
                .build());

        String sleep = ForgeSpecStore.idFor(SLEEP_FILE);
        sink.store(ForgeSpecStore.of(SLEEP_FILE, () -> AmNatSleepConfig.SPEC));
        sink.bridge(BridgeDef.builder("alex-mobs-naturalist-sleep")
                .name("Alex's Mobs and Naturalist sleep")
                .summary("Native sleep cycles, sleep sounds and an ambient-sound mute for sleeping Alex's Mobs and "
                        + "Naturalist animals, plus a fix for Naturalist's sleep windows.")
                .group(BridgeGroup.CREATURES)
                .optional("alexsmobs", "naturalist")
                .scope(sleep)
                .master(MasterSpec.single(KeyRef.of(sleep, "master.enabled"), ApplyTiming.LIVE)
                        .withNote("Sleep cycles end and mobs wake, sleep sounds stop, and the Naturalist sleep-window fix and "
                                + "cachalot and orca float-in-place go back to the other mods' own behaviour. Mobs that sleep on "
                                + "their own keep sleeping."))
                // The body-helper prime, the cachalot and orca float and the Naturalist sleep-window fix run on clients.
                .mirrorToClients()
                .timing(ApplyTiming.LIVE)
                .note("The sleep look on this client is a separate row (sleep animations).")
                .icon("minecraft:red_bed")
                .build());

        String dasher = ForgeSpecStore.idFor(ForestDasherToggle.FILE);
        sink.store(ForgeSpecStore.of(ForestDasherToggle.FILE, () -> ForestDasherToggle.SPEC));
        KeyRef dasherOn = KeyRef.of(dasher, "master.enabled");
        sink.bridge(BridgeDef.builder("naturalist-forest-dasher-mixed-blessings")
                .name("Forest Dasher gives Heightened Senses")
                .summary("Naturalist's Forest Dasher potions, splashes, lingering clouds and tipped arrows give "
                        + "Mixed Blessings' Heightened Senses instead of Speed and Weakness.")
                .group(BridgeGroup.ITEMS)
                .requires("naturalist", "mixedblessings")
                .master(MasterSpec.single(dasherOn, ApplyTiming.LIVE)
                        .withNote("Potions used after the change follow it; effects already applied run out normally."))
                .timing(ApplyTiming.LIVE)
                .mirror(dasherOn)
                .icon("minecraft:potion")
                .build());
    }
}
