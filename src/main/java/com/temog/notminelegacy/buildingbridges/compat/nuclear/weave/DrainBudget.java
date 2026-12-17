package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.CreateNuclearHooks;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.LivingEntity;

/**
 * One per-mob budget for every extra drain on a running contagion (depleted irradium, the Meteoric shelter), so the
 * extra drain together never exceeds the natural decay: the dose then runs out at most twice as fast. Each tick that
 * passes earns one tick of credit (kept at most {@value #CAP}, so waiting does not bank a burst); a request takes what
 * it asks for, limited by the credit and by what the dose still has, and returns what was actually removed. Two
 * blocks asking in the same tick share one credit. State lives in the mob's persistent data.
 */
public final class DrainBudget {
    static final String KEY_TICK = "bb_weave_budget_tick";
    static final String KEY_CREDIT = "bb_weave_budget_credit";
    static final int CAP = 40;
    /** A mob seen for the first time is credited one depleted-block interval, so its first request is as before. */
    private static final int FIRST_CREDIT = 5;

    private DrainBudget() {}

    /** Removes up to {@code ticks} ticks from the mob's running contagion within its budget. Returns the ticks removed. */
    public static int request(LivingEntity entity, int ticks) {
        if (ticks <= 0) {
            return 0;
        }
        CompoundTag data = entity.getPersistentData();
        long now = entity.level().getGameTime();
        int credit;
        if (data.contains(KEY_TICK)) {
            long elapsed = Math.max(0L, now - data.getLong(KEY_TICK));
            credit = (int) Math.min(CAP, data.getInt(KEY_CREDIT) + elapsed);
        } else {
            credit = FIRST_CREDIT;
        }
        int removed = 0;
        int ask = Math.min(ticks, credit);
        if (ask > 0) {
            removed = CreateNuclearHooks.drainContagion(entity, ask);
        }
        data.putLong(KEY_TICK, now);
        data.putInt(KEY_CREDIT, Math.max(0, credit - removed));
        return removed;
    }
}
