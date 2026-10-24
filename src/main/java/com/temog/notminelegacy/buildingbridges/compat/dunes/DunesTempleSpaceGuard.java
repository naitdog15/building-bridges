package com.temog.notminelegacy.buildingbridges.compat.dunes;

import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;

/**
 * Keeps DNL's Temple of Duality clear of every other structure in the Dunes.
 *
 * <p>A vanilla {@code exclusion_zone} cannot do this: it allows one set per placement and tests the
 * other set's placement grid only, so naming a spacing-8 Dunes set would block nearly every start.
 * Instead, while {@code ChunkGenerator#createStructures} runs, any non-temple start within
 * {@link #RADIUS_CHUNKS} of a temple grid chunk is skipped (the temple wins; others yield).
 *
 * <p>Only armed when the {@code dnl} Dunes pack is mounted; that pack restricts the temple to Dunes
 * biomes, so the temple set only appears in the Dunes generator's state and the guard is inert elsewhere.
 */
public final class DunesTempleSpaceGuard {
    private static final ResourceLocation TEMPLE_SET =
            new ResourceLocation("dungeonnowloading", "temple_of_duality");
    private static final ResourceLocation TEMPLE_STRUCTURE = TEMPLE_SET;
    /** Temple pieces reach ~117 blocks from the start (max_distance_from_center), about 8 chunks. */
    public static final int RADIUS_CHUNKS = 8;

    private static volatile boolean armed;
    private record Scope(ChunkGeneratorStructureState state, Holder<StructureSet> temple) {}
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private DunesTempleSpaceGuard() {}

    static void arm() { armed = true; }

    public static void begin(ChunkGeneratorStructureState state) {
        if (!armed) return;
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            if (set.is(TEMPLE_SET)) {
                CURRENT.set(new Scope(state, set));
                return;
            }
        }
    }

    public static void end() {
        CURRENT.remove();
    }

    /** True when this start must be skipped to keep the temple's space clear. */
    public static boolean shouldBlock(StructureSet.StructureSelectionEntry entry, ChunkPos pos) {
        Scope scope = CURRENT.get();
        if (scope == null || entry.structure().is(TEMPLE_STRUCTURE)) return false;
        return scope.state().hasStructureChunkInRange(scope.temple(), pos.x, pos.z, RADIUS_CHUNKS);
    }
}
