package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.CreateNuclearHooks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Meteoric shelter: a mob that carries a running dose and stands among Meteoric blocks loses it faster. Every 10 ticks
 * (staggered by entity id) the 5x5x5 cube around the mob is read; the Meteoric weight {@code S_t} (rock 1, alloy 3, the
 * dense tag wins, kernel 1 within one block and 0.5 at two) asks for {@code min(4, round(4 S_t / 24))} extra ticks of
 * drain from the mob's {@link DrainBudget}, the same budget the depleted irradium draws on, so all extra drain together
 * never passes the natural decay. It does nothing against a source that keeps refreshing the dose.
 */
public final class MeteoricShelter {
    public static final int INTERVAL = 10;
    public static final int RADIUS = 2;
    public static final int COST = 5 * 5 * 5 - 1;
    private static final TagKey<Block> ABSORBER = TagKey.create(Registries.BLOCK, new ResourceLocation("buildingbridges", "radiation_absorber"));
    private static final TagKey<Block> DENSE = TagKey.create(Registries.BLOCK, new ResourceLocation("buildingbridges", "radiation_absorber_dense"));

    private MeteoricShelter() {}

    /** Extra ticks asked for by a shelter weight. */
    public static int request(double weight) {
        return (int) Math.min(4L, Math.round(4.0D * weight / 24.0D));
    }

    /** Called for every living tick on the server; does its work once per interval, and only for a mob with a dose. */
    public static void tick(LivingEntity entity) {
        if ((entity.tickCount + entity.getId()) % INTERVAL != 0 || !(entity.level() instanceof ServerLevel level)
                || CreateNuclearHooks.contagionTicks(entity) <= 0 || !WeaveDose.canReceive(entity)) {
            return;
        }
        // A shelter read may wait for a quieter tick; the next interval asks again.
        if (!ScanBudget.tryReserveLow(COST)) {
            return;
        }
        int ticks = request(weight(level, entity.blockPosition()));
        if (ticks > 0) {
            DrainBudget.request(entity, ticks);
        }
    }

    private static double weight(ServerLevel level, BlockPos centre) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        double sum = 0.0D;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dy = -RADIUS; dy <= RADIUS; dy++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) {
                        continue;
                    }
                    cursor.set(centre.getX() + dx, centre.getY() + dy, centre.getZ() + dz);
                    if (!level.isLoaded(cursor)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(cursor);
                    double w = state.is(DENSE) ? 3.0D : state.is(ABSORBER) ? 1.0D : 0.0D;
                    if (w > 0.0D) {
                        int d = Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz)));
                        sum += w * (d <= 1 ? 1.0D : 0.5D);
                    }
                }
            }
        }
        return sum;
    }
}
