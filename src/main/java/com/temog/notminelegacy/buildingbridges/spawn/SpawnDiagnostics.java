package com.temog.notminelegacy.buildingbridges.spawn;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.SpawnFrameworkConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * The spawn framework's own server-side startup diagnostic — SPEC.md section 3.6. There is no
 * server-side equivalent of the firefly bridge's {@code FireflyOverrideDiagnostic} for spawn data,
 * so this ships one scoped to the framework itself: a one-time INFO report on
 * {@link ServerStartedEvent}, i.e. AFTER {@code runModifiers} has already applied every biome
 * modifier (SPEC.md section 0.2 step 4), so the read-back probe below sees final biome data.
 *
 * <p><b>The probe is the direct answer to "did my rule actually win against the other mod's
 * modifier."</b> For every loaded spec carrying an {@code add} or {@code remove} operation, it
 * samples up to {@value #MAX_PROBE_BIOMES} biomes matching that spec's selector and reads back
 * {@code Biome.getMobSettings().getMobs(category)} to confirm the expected entry is present (for
 * {@code add}) or gone (for {@code remove}) — across every {@link MobCategory} bucket for
 * {@code remove}, exactly like the declarative layer's own removal (SPEC.md section 2.6).
 *
 * <p><b>Entirely gated on {@code startupReport}.</b> The acceptance check this class exists to
 * satisfy is simple and absolute: with the toggle off, this class logs NOTHING — no summary line,
 * no per-spec line, no probe line. That check (and {@code LOGGER.isInfoEnabled()}) is therefore
 * the first thing {@link #report} does, before any other work.
 *
 * <p><b>What this diagnostic can and cannot see.</b> It reads only {@link SpawnLoader}'s published
 * static API ({@link SpawnLoader#all()}, {@link SpawnLoader#declarativeSpecs()},
 * {@link SpawnLoader#runtimeIndex()}) — the same views the biome modifier and the runtime guard
 * read. That API does not expose *why* a candidate file never became a loaded {@link SpawnSpec}
 * (missing {@code require_mods}, a disabled feature, zero resolved entities, ...) — {@link
 * SpawnLoader#apply} already logs each of those individually at DEBUG/ERROR as they happen — so
 * this report covers every spec that DID load, not an audit of what did not. Re-deriving the
 * discard reasons here would mean re-scanning and re-parsing the same datapack files
 * {@code SpawnLoader} already owns, duplicating logic across two packages that must never write
 * the same file (build-plan section 2).
 */
public final class SpawnDiagnostics {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Mirrors SPEC.md section 3.6's "up to 3 biomes matching the selector". */
    private static final int MAX_PROBE_BIOMES = 3;

    private SpawnDiagnostics() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(SpawnDiagnostics.class);
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        report(event.getServer());
    }

    public static void report(MinecraftServer server) {
        // Absolute gate, checked before any other statement: the acceptance check for this class
        // is "logs nothing when startupReport is false" — not "logs less".
        if (!SpawnFrameworkConfig.STARTUP_REPORT.get()) return;
        if (!LOGGER.isInfoEnabled()) return;

        Collection<SpawnSpec> specs = SpawnLoader.all();
        SpawnRuntimeIndex.RuntimeIndex index = SpawnLoader.runtimeIndex();

        LOGGER.info("[BuildingBridges/Spawn] Startup report — {} spec(s) loaded, {} declarative, "
                        + "{} runtime rule(s), guard {}",
                specs.size(), SpawnLoader.declarativeSpecs().size(), index.ruleCount(),
                index.armed() ? "ARMED" : "idle");

        for (SpawnSpec spec : specs) {
            LOGGER.info("[BuildingBridges/Spawn]   {} — {} entity type(s){}, reload_scope={}, "
                            + "runtime={}",
                    spec.feature(), spec.resolvedEntities().size(),
                    spec.entityTag() != null ? " +tag" : "", spec.reloadScope(),
                    spec.hasRuntimeWork() ? "armed" : "none");
        }

        for (SpawnSpec spec : SpawnLoader.declarativeSpecs()) {
            probeAddRemove(spec, server);
        }
    }

    /**
     * Runs only for a spec carrying at least one {@code add}/{@code remove} operation — the two
     * ops a read-back can meaningfully confirm. {@code lock}'s declarative half is a conditional
     * {@code remove} evaluated per-biome against an inverted selector rather than a fixed target
     * list, so it is intentionally not probed the same way here; its correctness is instead the
     * runtime guard's own job at every spawn attempt.
     */
    private static void probeAddRemove(SpawnSpec spec, MinecraftServer server) {
        boolean hasAdd = false;
        boolean hasRemove = false;
        for (SpawnOperation op : spec.operations()) {
            if (op instanceof SpawnOperation.Add) hasAdd = true;
            else if (op instanceof SpawnOperation.Remove) hasRemove = true;
        }
        if (!hasAdd && !hasRemove) return;

        List<Holder.Reference<Biome>> sample = sampleMatchingBiomes(spec, server);
        if (sample.isEmpty()) {
            LOGGER.info("[BuildingBridges/Spawn]   {} — verification probe: no matching biome "
                    + "found in this server's biome registry", spec.feature());
            return;
        }

        for (SpawnOperation op : spec.operations()) {
            if (op instanceof SpawnOperation.Add add) {
                for (Holder.Reference<Biome> biome : sample) {
                    boolean present = containsSelectedEntity(
                            biome.value().getMobSettings().getMobs(add.category()), spec);
                    LOGGER.info("[BuildingBridges/Spawn]   {} — add({}): {} in {}: {}",
                            spec.feature(), add.category(), entityDescription(spec),
                            biome.key().location(), present ? "present" : "ABSENT (rule did not win)");
                }
            } else if (op instanceof SpawnOperation.Remove) {
                for (Holder.Reference<Biome> biome : sample) {
                    boolean stillPresent = false;
                    for (MobCategory category : MobCategory.values()) {
                        if (containsSelectedEntity(biome.value().getMobSettings().getMobs(category), spec)) {
                            stillPresent = true;
                            break;
                        }
                    }
                    LOGGER.info("[BuildingBridges/Spawn]   {} — remove: {} in {}: {}",
                            spec.feature(), entityDescription(spec), biome.key().location(),
                            stillPresent ? "STILL PRESENT (rule did not win)" : "absent (removed)");
                }
            }
        }
    }

    /** Up to {@link #MAX_PROBE_BIOMES} biomes matching the spec's selector; all biomes when the
     *  selector is omitted (SPEC.md section 2.4 — an omitted selector means "every biome"). */
    private static List<Holder.Reference<Biome>> sampleMatchingBiomes(SpawnSpec spec, MinecraftServer server) {
        Registry<Biome> biomes = server.registryAccess().registryOrThrow(Registries.BIOME);
        List<Holder.Reference<Biome>> matched = new ArrayList<>(MAX_PROBE_BIOMES);
        for (Holder.Reference<Biome> holder : biomes.holders().toList()) {
            if (matched.size() >= MAX_PROBE_BIOMES) break;
            if (spec.biomes() == null || spec.biomes().matches(holder)) matched.add(holder);
        }
        return matched;
    }

    private static boolean containsSelectedEntity(
            WeightedRandomList<MobSpawnSettings.SpawnerData> list, SpawnSpec spec) {
        for (MobSpawnSettings.SpawnerData data : list.unwrap()) {
            EntityType<?> type = data.type;
            if (spec.selectsEntity(type)) return true;
        }
        return false;
    }

    private static String entityDescription(SpawnSpec spec) {
        int ids = spec.resolvedEntities().size();
        return ids + " entity type(s)" + (spec.entityTag() != null ? " +tag" : "");
    }
}
