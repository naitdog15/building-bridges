package com.temog.notminelegacy.buildingbridges.compat.dunes.lso;

import com.temog.notminelegacy.buildingbridges.config.toggle.LsoTemperatureModifiersToggle;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;
import sfiomn.legendarysurvivaloverhaul.api.temperature.ModifierBase;
import sfiomn.legendarysurvivaloverhaul.util.WorldUtil;

/**
 * LSO temperature modifier {@code buildingbridges:dunes_heatwave}: adds
 * {@code 8 * strength * biomeWeight * (sky exposed ? 1 : 0)} LSO degrees while a Dunes heatwave runs.
 * Imports LSO (so it is reachable only from {@code LsoIntegration.registerModifiers}, behind the
 * LSO AND thedunes gate) but no thedunes type: the Dunes value comes through {@link DunesHeatAccess}.
 *
 * <p>Exposure uses LSO's own undercover test (roof, canopy, umbrella, parasol) so shade/rain/this term agree.
 * With a null player (thermometer, /temperature) it uses the same sky/MOTION_BLOCKING test without the
 * item checks. Client side returns 0 (heat state is server-owned): the thermometer will not show it.
 * Heat/thermal resistance, wetness and immunities apply automatically through LSO's sum.
 *
 * <p>No double application: NML's {@code thedunes:ambient} provider feeds NML's own temperature, never LSO's.
 */
public final class DunesHeatwaveModifier extends ModifierBase {

    /** LSO degrees at full strength, full biome weight, open sky. */
    public static final float MAX_DEGREES = 8.0F;

    @Override
    public float getWorldInfluence(@Nullable Player player, Level level, BlockPos pos) {
        if (!LsoTemperatureModifiersToggle.on()) return 0.0F;
        if (!(level instanceof ServerLevel sl) || !"thedunes".equals(sl.dimension().location().getNamespace())) {
            return 0.0F;
        }
        BlockPos above = pos.above();
        boolean covered = player != null
                ? WorldUtil.isPlayerOrPosUndercover(level, player, above)
                : (!level.canSeeSky(above) || level.getHeight(Heightmap.Types.MOTION_BLOCKING, above.getX(), above.getZ()) > above.getY());
        if (covered) return 0.0F;
        return MAX_DEGREES * DunesHeatAccess.heatAt(sl, pos);
    }
}
