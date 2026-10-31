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
    /**
     * Monsoon slot hosts win over the temple's space (user ruling 2026-10-25): their starts are never blocked, and a
     * temple start yields when any Monsoon slot set has a potential start within RADIUS_CHUNKS.
     */
    private static final ResourceLocation SLOT_STRUCTURE = new ResourceLocation("call_of_yucutan", "overgrown_temple");
    private static final ResourceLocation MONSOON_SLOT = new ResourceLocation("thedunes", "monsoon_slot");

    private record Scope(ChunkGeneratorStructureState state, Holder<StructureSet> temple,
                         java.util.List<Holder<StructureSet>> slots) {}
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private DunesTempleSpaceGuard() {}

    static void arm() { armed = true; }

    public static boolean isArmed() { return armed; }

    public static void begin(ChunkGeneratorStructureState state) {
        if (!armed) return;
        Holder<StructureSet> temple = null;
        java.util.List<Holder<StructureSet>> slots = new java.util.ArrayList<>();
        for (Holder<StructureSet> set : state.possibleStructureSets()) {
            if (set.is(TEMPLE_SET)) {
                temple = set;
            } else if (isMonsoonSlot(set)) {
                slots.add(set);
            }
        }
        if (temple != null) CURRENT.set(new Scope(state, temple, slots));
    }

    private static boolean isMonsoonSlot(Holder<StructureSet> set) {
        try {
            return MONSOON_SLOT.equals(net.minecraft.core.registries.BuiltInRegistries.STRUCTURE_PLACEMENT
                    .getKey(set.value().placement().type()));
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static void end() {
        CURRENT.remove();
    }

    /** True when this start must be skipped to keep the temple's space clear. */
    public static boolean shouldBlock(StructureSet.StructureSelectionEntry entry, ChunkPos pos) {
        Scope scope = CURRENT.get();
        if (scope == null || entry.structure().is(SLOT_STRUCTURE)) return false;
        if (entry.structure().is(TEMPLE_STRUCTURE)) {
            for (Holder<StructureSet> slot : scope.slots()) {
                if (scope.state().hasStructureChunkInRange(slot, pos.x, pos.z, RADIUS_CHUNKS)) return true;
            }
            return false;
        }
        return scope.state().hasStructureChunkInRange(scope.temple(), pos.x, pos.z, RADIUS_CHUNKS);
    }
}
