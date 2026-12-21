package com.temog.notminelegacy.buildingbridges.configui.catalog;

import com.temog.notminelegacy.buildingbridges.config.AmNatSleepClientConfig;
import com.temog.notminelegacy.buildingbridges.config.SpawnFrameworkConfig;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeDef;
import com.temog.notminelegacy.buildingbridges.configui.model.BridgeGroup;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyOverride;
import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import com.temog.notminelegacy.buildingbridges.configui.model.MasterSpec;
import com.temog.notminelegacy.buildingbridges.configui.store.FileStoreSchema;
import com.temog.notminelegacy.buildingbridges.configui.store.ForgeSpecStore;
import com.temog.notminelegacy.buildingbridges.configui.store.TomlFileStore;
import com.temog.notminelegacy.buildingbridges.effectswirl.GeneratedSwirlConfig;

import java.util.List;

/** Catalog batch 06: spawn framework, generated effect swirls, Alex's Mobs and Naturalist sleep look (client). */
public final class CatalogPart06 implements BridgeCatalogPart {

    private static final String SPAWN_FILE = "buildingbridges/spawn-framework.toml";
    private static final String SWIRL_FILE = "buildingbridges/generated-effect-swirls.toml";
    private static final String SLEEP_FILE = "buildingbridges/alex-mobs-&-naturalist-sleep-animations-client.toml";
    private static final String SWIRL_SECTION = "generated_effect_swirls";

    public CatalogPart06() {}

    @Override
    public void contribute(CatalogSink sink) {
        spawnFramework(sink);
        generatedEffectSwirls(sink);
        sleepAnimationsClient(sink);
    }

    private static void spawnFramework(CatalogSink sink) {
        String spawn = ForgeSpecStore.idFor(SPAWN_FILE);
        sink.store(ForgeSpecStore.of(SPAWN_FILE, () -> SpawnFrameworkConfig.SPEC));
        sink.bridge(BridgeDef.builder("spawn-framework")
                .name("Spawn Framework")
                .summary("Lets data packs add, remove, reweight and veto natural mob spawns. Other bridges use it "
                        + "to change where their mobs appear.")
                .group(BridgeGroup.FRAMEWORKS)
                .scope(spawn)
                .master(MasterSpec.single(KeyRef.of(spawn, "master.enabled"), ApplyTiming.DATAPACK_RELOAD)
                        .withNote("Off loads no spawn rules after the next /reload. Biome spawn edits already "
                                + "applied to the open world need a world reload."))
                .override(KeyOverride.at(spawn, "spawn_framework.runtimeGuardEnabled")
                        .label("Runtime spawn guard")
                        .timing(ApplyTiming.DATAPACK_RELOAD)
                        .note("Arms the lock and deny rules that veto spawns while the game runs. "
                                + "Rebuilt on /reload, not on every spawn."))
                .override(KeyOverride.at(spawn, "spawn_framework.startupReport")
                        .label("Startup report")
                        .timing(ApplyTiming.WORLD_RELOAD)
                        .note("Log-only: one summary line set when a server starts."))
                .override(KeyOverride.at(spawn, "spawn_framework.warnOnDeclarativeDrift")
                        .label("Warn when spawn edits are stale")
                        .timing(ApplyTiming.DATAPACK_RELOAD)
                        .note("Log-only: warns if a /reload changed spawn edits that only apply after a world reload."))
                .override(KeyOverride.at(spawn, "spawn_framework.verboseModifierLogging")
                        .label("Verbose biome logging")
                        .timing(ApplyTiming.WORLD_RELOAD)
                        .note("Log-only and noisy. Only prints when the game log level is DEBUG."))
                .override(KeyOverride.at(spawn, "spawn_framework.disabledFeatures")
                        .label("Disabled features")
                        .timing(ApplyTiming.DATAPACK_RELOAD)
                        .note("Spawn rule ids to switch off, one per row. Applied on /reload; biome edits from "
                                + "those rules also need a world reload."))
                .note("Server setting: changes are made on the server and need an operator.")
                .note("Off restores vanilla and other mods' spawning. Biome spawn lists already edited in the open "
                        + "world stay as they are until the world is reloaded.")
                .lasting("Biome spawn edits already applied to the open world stay until the world is reloaded",
                        false, ApplyTiming.WORLD_RELOAD)
                .icon("minecraft:spawner")
                .build());
    }

    private static void generatedEffectSwirls(CatalogSink sink) {
        TomlFileStore commonStore = TomlFileStore.of(SWIRL_FILE, swirlSchema(true));
        TomlFileStore clientStore = TomlFileStore.client(SWIRL_FILE, swirlSchema(false));
        String common = commonStore.id();
        String client = clientStore.id();
        sink.store(commonStore);
        sink.store(clientStore);
        sink.bridge(BridgeDef.builder("generated-effect-swirls")
                .name("Generated Effect Swirls")
                .summary("Makes potion effects from other mods swirl and glow like vanilla ones when Particle "
                        + "Effects is installed, by generating their swirl textures.")
                .group(BridgeGroup.VISUALS)
                .requires("particle_effects")
                .scope(common)
                .scope(client)
                .master(MasterSpec.single(KeyRef.of(common, SWIRL_SECTION + ".enabled"), ApplyTiming.RESTART)
                        .withNote("Read once at startup. Changes apply after a restart. Each side reads its own "
                                + "file and this menu edits only the server's copy: on a server, each player who "
                                + "wants swirls off must also set enabled = false in their own copy of the file by "
                                + "hand. In singleplayer both are the same file."))
                .latch("generated-effect-swirls")
                .override(KeyOverride.at(common, SWIRL_SECTION + ".enabled")
                        .label("Swirls and glow")
                        .timing(ApplyTiming.RESTART))
                .override(KeyOverride.at(common, SWIRL_SECTION + ".denylist")
                        .label("Excluded effects")
                        .timing(ApplyTiming.RESTART)
                        .note("Effect ids such as examplemod:bloom, or a whole mod with examplemod:*. "
                                + "Lower case; remove blank rows."))
                .override(KeyOverride.at(client, SWIRL_SECTION + ".generate_textures")
                        .label("Generate swirl textures")
                        .timing(ApplyTiming.RESTART)
                        .note("This client only. Off skips generating new textures; an existing valid pack still loads."))
                .note("Does nothing unless Particle Effects is installed.")
                .note("Edits the config file directly; the file is read once at startup, so every change needs "
                        + "a restart.")
                .note("Effects with their own hand-made particles keep their behaviour whether this is on or off.")
                .lasting("Effects with their own hand-made particles keep their existing handling", true, null)
                .lasting("Already generated swirl textures stay in the resource pack list", true, null)
                .icon("minecraft:potion")
                .build());
    }

    private static FileStoreSchema swirlSchema(boolean commonSide) {
        FileStoreSchema.Builder b = FileStoreSchema.builder()
                .section(SWIRL_SECTION, "Generated effect swirls");
        if (commonSide) {
            b.bool(SWIRL_SECTION + ".enabled", true,
                    "Master switch for server behavior: ambient emission and vanilla-swirl suppression.")
                    .list(SWIRL_SECTION + ".denylist", List.of(),
                            "Extra exclusions: exact effect ids or namespace wildcards such as somemod:*.",
                            e -> !e.isBlank())
                    .timing(SWIRL_SECTION + ".enabled", ApplyTiming.RESTART)
                    .timing(SWIRL_SECTION + ".denylist", ApplyTiming.RESTART);
        } else {
            b.bool(SWIRL_SECTION + ".generate_textures", true,
                    "CLIENT: set false to skip texture generation (an existing valid pack still mounts).")
                    .timing(SWIRL_SECTION + ".generate_textures", ApplyTiming.RESTART);
        }
        // No invalidate hook: consumers cache derived state at startup, so the runtime snapshot must stay
        // fixed until restart to avoid a half-applied denylist.
        return b.build();
    }

    private static void sleepAnimationsClient(CatalogSink sink) {
        String sleep = ForgeSpecStore.idFor(SLEEP_FILE);
        sink.store(ForgeSpecStore.of(SLEEP_FILE, () -> AmNatSleepClientConfig.SPEC));
        sink.bridge(BridgeDef.builder("alex-mobs-naturalist-sleep-animations-client")
                .name("Alex's Mobs and Naturalist Sleep Animations (client)")
                .summary("Chooses how sleeping Naturalist and Alex's Mobs animals look on your screen: pose clips, "
                        + "closed eyes and how fast they lie down. Only affects you.")
                .group(BridgeGroup.VISUALS)
                .optional("alexsmobs", "naturalist")
                .scope(sleep)
                .master(MasterSpec.single(KeyRef.of(sleep, "sleep.animation.animEnabled"), ApplyTiming.LIVE))
                .override(KeyOverride.at(sleep, "sleep.animation.animEnabled")
                        .label("Sleep poses and closed eyes"))
                .override(KeyOverride.at(sleep, "sleep.animation.lieDownTicks")
                        .label("Lie-down blend time (ticks)")
                        .note("20 ticks is one second."))
                .override(KeyOverride.at(sleep, "sleep.animation.amPoseTicks")
                        .label("Alex's Mobs pose blend time (ticks)")
                        .note("At least 1; 20 ticks is one second."))
                .note("Client setting: never synced, each player picks their own.")
                .note("Per-animal pose switches only matter when their mod is installed and the switch they depend "
                        + "on (shown in each tooltip) is on.")
                .note("Off shows sleeping animals awake. Sleep itself and its sounds are not changed.")
                .icon("minecraft:white_bed")
                .build());
    }
}
