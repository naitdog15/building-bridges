package com.temog.notminelegacy.buildingbridges.compat.thermalindex;

import java.util.concurrent.atomic.AtomicLong;

import com.mojang.logging.LogUtils;
import com.temog.legendarysurvivallite.index.IndexCandidates;
import com.temog.legendarysurvivallite.index.ThermalIndex;
import com.temog.legendarysurvivallite.index.ThermalIndexProvider;
import com.temog.notminelegacy.api.thermal.CandidateResult;
import com.temog.notminelegacy.api.thermal.ThermalCandidateLocator;
import com.temog.notminelegacy.api.thermal.ThermalLocators;
import com.temog.notminelegacy.environment.temperature.ThermalSources;
import com.temog.notminelegacy.environment.temperature.internal.ThermalRegistry;
import com.temog.notminelegacy.environment.temperature.internal.ThermalSnapshot;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import org.slf4j.Logger;

/**
 * Not Mine Legacy's thermal sources as a provider of Legendary Survival Lite's index, and the locator that gives NML's
 * ranged scan the candidate positions out of it. Loaded only from {@link ThermalIndexHub}, behind the presence check of both
 * mods, so neither mod's types appear in any always-loaded class.
 *
 * <p>The provider marks exactly NML's ranged set ({@code ThermalSnapshot.isRangedState}: static sources of range 1 or more
 * and emitter states), which is the set NML's own walk keeps a section for. Its epoch is {@code ThermalSources.generation()},
 * so every NML table build re-marks the index. The locator answers {@link CandidateResult#UNAVAILABLE}, never a partial
 * list, whenever the index cannot vouch for the whole box at the generation NML is scanning with; NML then walks the cube
 * itself, which is the answer it always gave.
 */
public final class NmlThermalAdapter implements ThermalIndexProvider, ThermalCandidateLocator {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Provider id in the shared index. */
    public static final String ID = "notminelegacy";
    /** Owner of the locator slot in NML. */
    public static final Object TOKEN = "buildingbridges:thermalindex";

    private static final NmlThermalAdapter INSTANCE = new NmlThermalAdapter();

    /** Locator calls answered from the index. */
    public static final AtomicLong ANSWERED = new AtomicLong();
    /** Locator calls that said UNAVAILABLE (index off, not ready, wrong generation, a section it could not build). */
    public static final AtomicLong DECLINED = new AtomicLong();

    private NmlThermalAdapter() {}

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean candidate(BlockState state) {
        ThermalSnapshot snap = ThermalRegistry.current();
        return snap != null && snap.isRangedState(state);
    }

    @Override
    public int epoch() {
        return (int) ThermalSources.generation();
    }

    /** Registers the provider in the first free slot of the index. False (and a log line) if the id is taken or all slots are used. */
    public static boolean installProvider() {
        if (!ThermalIndex.registerProvider(INSTANCE)) {
            LOGGER.warn("[buildingbridges] thermal index hub: provider '{}' was refused (id already registered or all {} slots used); "
                    + "NML keeps walking its own scan cube", ID, ThermalIndex.MAX_PROVIDERS);
            return false;
        }
        LOGGER.info("[buildingbridges] thermal index hub: NML registered in the thermal index, slot {}", ThermalIndex.slotOf(ID));
        return true;
    }

    /** The locator object itself (lab and test use). */
    public static ThermalCandidateLocator locator() {
        return INSTANCE;
    }

    public static boolean registerLocator() {
        boolean ok = ThermalLocators.register(TOKEN, ThermalLocators.API_REVISION, INSTANCE);
        if (!ok) {
            LOGGER.warn("[buildingbridges] thermal index hub: NML did not accept the candidate locator; its scan walks the cube");
        }
        return ok;
    }

    public static boolean unregisterLocator() {
        return ThermalLocators.unregister(TOKEN);
    }

    @Override
    public CandidateResult locate(ServerLevel level, BoundingBox box, long sourcesGeneration) {
        if (sourcesGeneration <= 0L || sourcesGeneration != ThermalSources.generation()) {
            DECLINED.incrementAndGet();
            return CandidateResult.UNAVAILABLE;
        }
        long[] found = IndexCandidates.find(level, ID, (int) sourcesGeneration,
                box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ());
        if (found == null) {
            DECLINED.incrementAndGet();
            return CandidateResult.UNAVAILABLE;
        }
        ANSWERED.incrementAndGet();
        return CandidateResult.of(sourcesGeneration, found);
    }
}
