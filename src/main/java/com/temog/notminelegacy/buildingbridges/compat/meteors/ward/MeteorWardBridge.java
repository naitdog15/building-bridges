package com.temog.notminelegacy.buildingbridges.compat.meteors.ward;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Wires the Sky Ward meteor hooks: the Forge event handlers (needs Remnant Stars + Oh My Meteors) and the Star Lens
 * IMC registration for the AE2 sky stone materials (needs Remnant Stars + AE2). Only JDK, Minecraft and Forge types
 * cross to Remnant Stars. An older Remnant Stars never reads the lens messages, which is harmless.
 */
public final class MeteorWardBridge {
    private static final Logger LOGGER = LoggerFactory.getLogger("BuildingBridges/MeteorWard");

    public static final String IMC_LENS_HIGHLIGHT = "register_star_lens_highlight";
    public static final String IMC_LENS_COLOUR = "register_star_lens_colour";
    /** Registry key of the highlight set, in BB's own namespace as Remnant Stars requires. */
    public static final String LENS_KEY = "buildingbridges:sky_stone";
    /** Cool cyan-white, ARGB. */
    public static final int LENS_COLOUR = 0xFFB8F2FF;

    private static volatile Set<Block> lensBlocks;

    private MeteorWardBridge() {}

    public static void register(IEventBus modBus) {
        if (MeteorWardGate.hooksOpen()) {
            MinecraftForge.EVENT_BUS.register(MeteorWardEvents.class);
        }
        if (MeteorWardGate.lensOpen()) {
            modBus.addListener(MeteorWardBridge::onInterModEnqueue);
        }
    }

    private static void onInterModEnqueue(InterModEnqueueEvent event) {
        try {
            if (!MeteorWardGate.lensOpen()) {
                return;
            }
            Predicate<BlockState> test = MeteorWardBridge::isLensBlock;
            InterModComms.sendTo(MeteorWardGate.RS_MODID, IMC_LENS_HIGHLIGHT, () -> Map.entry(LENS_KEY, test));
            InterModComms.sendTo(MeteorWardGate.RS_MODID, IMC_LENS_COLOUR, () -> Map.entry(LENS_KEY, Integer.valueOf(LENS_COLOUR)));
            LOGGER.info("[BuildingBridges] Star Lens sky stone highlight sent to Remnant Stars");
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("[BuildingBridges] Could not send the Star Lens sky stone highlight to Remnant Stars", e);
        }
    }

    /** True for the AE2 sky stone materials. The block set is resolved on first use (registries are final by then). */
    static boolean isLensBlock(BlockState state) {
        Set<Block> set = lensBlocks;
        if (set == null) {
            List<Block> blocks = MeteorWardBlocks.lensBlocks();
            set = new HashSet<>(blocks);
            if (!blocks.isEmpty()) {
                lensBlocks = set;
            }
        }
        return set.contains(state.getBlock());
    }
}
