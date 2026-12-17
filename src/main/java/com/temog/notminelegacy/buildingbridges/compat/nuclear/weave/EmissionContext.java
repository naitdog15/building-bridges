package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import com.temog.notminelegacy.buildingbridges.config.NuclearWeaveConfig;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * What the blocks around one Enlightend block source do to its dose, built once per emission before the receiver loop
 * (never again per receiver). Order: Cindrite amplifies, Rimerite damps, Meteoric blocks absorb; all multiplicative.
 * The ray shielding and the receiver's resistance come after, in the bridge. Bombs do not use this: they take their
 * numbers from a snapshot before the blast.
 */
public record EmissionContext(double base, double amplify, double damp, double absorb) {
    /** The context of the source at {@code pos}, or null when the field's scan has to wait for a later tick. */
    public static EmissionContext of(ServerLevel level, BlockPos pos, double base) {
        boolean absorb = NuclearWeaveConfig.METEORIC_ABSORB.get();
        boolean damp = NuclearWeaveConfig.RIMERITE_DAMPER.get();
        boolean amp = NuclearWeaveConfig.CINDRITE_AMP.get();
        if (!absorb && !damp && !amp) {
            return new EmissionContext(base, 1.0D, 1.0D, 0.0D);
        }
        double[] field = WeaveScan.field(level, pos);
        if (field == null) {
            return null;
        }
        return new EmissionContext(base,
                amp ? WeaveScan.cindriteAmp(field[WeaveScan.W]) : 1.0D,
                damp ? WeaveScan.rimeriteDamp(field[WeaveScan.F]) : 1.0D,
                absorb ? WeaveScan.meteoricAbsorb(field[WeaveScan.S]) : 0.0D);
    }

    /** The dose before shielding: {@code base x amplify x damp x (1 - absorb)}. */
    public double dose() {
        return base * amplify * damp * (1.0D - absorb);
    }
}
