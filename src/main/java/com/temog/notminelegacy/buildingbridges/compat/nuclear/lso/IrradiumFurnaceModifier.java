package com.temog.notminelegacy.buildingbridges.compat.nuclear.lso;

import com.temog.notminelegacy.buildingbridges.config.toggle.LsoTemperatureModifiersToggle;
import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.ActiveRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;

/**
 * LSO temperature modifier {@code buildingbridges:irradium_furnace}: an Irradium Furnace that is burning
 * (its {@code fuelTime} above 0, the same test BB's furnace registry uses) warms the body by
 * {@link #MAX_DEGREES} LSO degrees at the furnace, falling off linearly to nothing at {@link #RANGE} blocks.
 * The furnace has only a {@code facing} block state (no lit state), so LSO's block data cannot express this.
 *
 * <p>Reachable only from {@code LsoIntegration.registerModifiers}, behind the LSO AND enlightened_end gate.
 * Imports LSO but no Enlightend or Create Nuclear type (the furnace is found by registry id). The burning
 * furnaces come from {@link ActiveRegistries}, which the radiation bridge fills; without Create Nuclear it is
 * empty and this adds nothing. Several furnaces do not stack: the strongest one counts.
 */
public final class IrradiumFurnaceModifier extends ModifierBase {

    public static final float MAX_DEGREES = 6.0F;
    public static final double RANGE = 8.0D;

    private static final ResourceLocation NUCLEAR_FURNACE = new ResourceLocation("enlightened_end", "nuclear_furnace");

    @Override
    public float getWorldInfluence(@Nullable Player player, Level level, BlockPos pos) {
        if (!LsoTemperatureModifiersToggle.on()) return 0.0F;
        if (!(level instanceof ServerLevel server)) {
            return 0.0F;
        }
        float best = 0.0F;
        for (BlockPos furnace : ActiveRegistries.furnaces(server)) {
            double dist = Math.sqrt(furnace.distSqr(pos));
            if (dist >= RANGE || !server.isLoaded(furnace)) {
                continue;
            }
            if (!burning(server, furnace)) {
                ActiveRegistries.unregisterFurnace(server, furnace);
                continue;
            }
            float value = (float) (MAX_DEGREES * (1.0D - dist / RANGE));
            if (value > best) {
                best = value;
            }
        }
        return best;
    }

    private static boolean burning(ServerLevel level, BlockPos pos) {
        if (!NUCLEAR_FURNACE.equals(ForgeRegistries.BLOCKS.getKey(level.getBlockState(pos).getBlock()))) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(pos);
        return be != null && be.getPersistentData().getDouble("fuelTime") > 0.0D;
    }
}
