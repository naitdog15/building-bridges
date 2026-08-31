package com.temog.notminelegacy.buildingbridges.compat.taxtg;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Replaces unnatural blocks in TaxTreeGiant structures with organic alternatives
 * according to the per-tree replacement map built from {@link TaxTreeNaturalizer}.
 *
 * <p>Added programmatically to {@code StructurePlaceSettings} at placement time;
 * never serialised to JSON, so {@link #getType()} is never called.
 *
 * <p>Compatible block-state properties (facing, half, type, waterlogged, etc.) are
 * migrated from the original state to the replacement state wherever both blocks
 * share the property.
 */
public final class TaxTreeNaturalizerProcessor extends StructureProcessor {

    /** from block → target default state (with migrated properties applied at runtime) */
    private final Map<net.minecraft.world.level.block.Block, BlockState> replacements;

    TaxTreeNaturalizerProcessor(Map<net.minecraft.world.level.block.Block, BlockState> replacements) {
        this.replacements = replacements;
    }

    @Override
    @Nullable
    public StructureBlockInfo processBlock(
            LevelReader level,
            BlockPos offsetPos,
            BlockPos structurePos,
            StructureBlockInfo originalInfo,
            StructureBlockInfo processedInfo,
            StructurePlaceSettings settings) {

        BlockState state = processedInfo.state();
        BlockState target = replacements.get(state.getBlock());
        if (target == null) return processedInfo;

        BlockState migrated = migrateProperties(state, target);

        // Leaf blocks default to persistent=false + distance=7, causing immediate decay and leaving
        // visible gaps where unnatural blocks were. Force persistent=true so replaced leaves behave
        // like player-placed ones and never decay regardless of log proximity.
        if (migrated.hasProperty(BlockStateProperties.PERSISTENT)) {
            migrated = migrated.setValue(BlockStateProperties.PERSISTENT, true);
        }

        // null NBT: replacements are pure geometry; original NBT (chest contents, etc.) is discarded.
        return new StructureBlockInfo(processedInfo.pos(), migrated, null);
    }

    /** Copies all properties that both {@code from} and {@code to} share. */
    private static BlockState migrateProperties(BlockState from, BlockState to) {
        for (Property<?> prop : from.getProperties()) {
            if (to.hasProperty(prop)) {
                to = copyProp(from, to, prop);
            }
        }
        return to;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> BlockState copyProp(
            BlockState from, BlockState to, Property<T> prop) {
        return to.setValue(prop, from.getValue(prop));
    }

    /**
     * Not used — this processor is added programmatically and is never serialised.
     * Returns {@code null} safely because {@code getType()} is only called during
     * codec-based serialisation, which never happens for runtime-injected processors.
     */
    @Override
    protected StructureProcessorType<?> getType() {
        return null;
    }
}
