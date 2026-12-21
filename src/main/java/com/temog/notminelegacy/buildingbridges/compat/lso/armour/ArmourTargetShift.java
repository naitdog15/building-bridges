package com.temog.notminelegacy.buildingbridges.compat.lso.armour;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig;

import net.minecraft.world.entity.player.Player;

import org.slf4j.Logger;

/**
 * The target-shift step of the Armour Temperature bridge, applied to LSO's FINAL target temperature of a player (everything LSO sums,
 * its resistance clamp included). LSO-free; called from {@code LsoArmourTargetMixin} at the return of {@code getPlayerTargetTemperature}.
 * Applying it to the finished value makes it independent of the order in which LSO's dynamic modifiers happen to be iterated (an earlier
 * version registered a dynamic modifier, whose effect LSO's resistance clamp erases whenever it does not run last). Server side only,
 * stateless, and nothing inside the comfortable band.
 */
public final class ArmourTargetShift {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Player of the target calculation in progress (set by the mixin's HEAD handler, consumed by its argument handler). */
    public static final ThreadLocal<Player> CURRENT = new ThreadLocal<>();

    private static volatile boolean loggedFirst;
    /** Per player: {last log time, outfit signature}. Small (one entry per player seen while shift_log is on); cleared if it ever grows past 64. */
    private static final java.util.concurrent.ConcurrentHashMap<java.util.UUID, long[]> DIAG = new java.util.concurrent.ConcurrentHashMap<>();

    private ArmourTargetShift() {}

    /** The shifted target, rounded to one decimal like LSO's own; {@code t0} itself when nothing applies. */
    public static float apply(Player player, float t0) {
        float add = shiftFor(player, t0);
        return add == 0.0f ? t0 : Math.round((t0 + add) * 10.0f) / 10.0f;
    }

    /**
     * The degrees to add to LSO's final target {@code t0} for this player's worn armour and (when present) the add-on's gear (0 when nothing applies).
     * Order: the add-on's GOOD side first (clamped to the gap to 20), then the bad side of table and add-on together on that result, like protection
     * then penalty. Not rounded. The Armour Temperature switches gate only the table's part; the add-on has its own switches.
     */
    public static float shiftFor(Player player, float t0) {
        if (player == null || player.level().isClientSide()) {
            return 0.0f;
        }
        TemperatureAddOn addOn = ArmourTemperatureState.addOn;
        TemperatureAddOn.Contribution extra = addOn == null ? TemperatureAddOn.Contribution.NONE : addOn.contribution(player);
        boolean tableOn = LsoArmourTemperatureConfig.on() && LsoArmourTemperatureConfig.targetShiftOn();
        if (!tableOn && extra.isNone()) {
            return 0.0f;
        }
        ArmourOutfit outfit = ArmourOutfit.of(player, extra);
        float good = ArmourTemperatureMath.goodShift(t0, extra.goodCool(), extra.goodWarm());
        float add = good;
        if (outfit.warmPenalty() > 0.0f || outfit.coolPenalty() > 0.0f) {
            add += ArmourTemperatureMath.shift(t0 + good, outfit.warmPenalty(), outfit.coolPenalty(),
                    LsoArmourTemperatureConfig.comfortHalfWidth(), LsoArmourTemperatureConfig.rampDegrees());
        }
        diag(player, t0, outfit, extra, add);
        if (add == 0.0f) {
            return 0.0f;
        }
        if (add != 0.0f && !loggedFirst) {
            loggedFirst = true;
            LOGGER.info("[BuildingBridges] armour temperature: target shift applied for the first time ({} on LSO's final target {})", add, t0);
        }
        return add;
    }

    /**
     * shift_log (off by default): one INFO line per player whenever the worn or held outfit changes (any penalty or good side differs), and otherwise at most once
     * every {@code shift_log_interval_seconds} (default 30; 0 = only on change). Shows what the shift saw and returned, so a playtest window that is shorter than the
     * interval still has a line.
     */
    private static void diag(Player player, float t0, ArmourOutfit outfit, TemperatureAddOn.Contribution extra, float add) {
        if (!LsoArmourTemperatureConfig.shiftLogOn()) {
            return;
        }
        long sig = java.util.Objects.hash(Math.round(outfit.warmPenalty() * 100.0f), Math.round(outfit.coolPenalty() * 100.0f),
                Math.round(extra.goodCool() * 100.0f), Math.round(extra.goodWarm() * 100.0f));
        long now = System.currentTimeMillis();
        if (DIAG.size() > 64) {
            DIAG.clear();
        }
        long[] state = DIAG.computeIfAbsent(player.getUUID(), k -> new long[] {0L, Long.MIN_VALUE});
        long interval = LsoArmourTemperatureConfig.shiftLogIntervalSeconds() * 1000L;
        boolean changed = state[1] != sig;
        boolean active = outfit.warmPenalty() > 0.0f || outfit.coolPenalty() > 0.0f || !extra.isNone();
        // a player whose gear does nothing logs once when that becomes true, never on the interval
        if (changed || (active && interval > 0L && now - state[0] >= interval)) {
            state[0] = now;
            state[1] = sig;
            LOGGER.info("[BuildingBridges] armour temperature diag{}: player={} t0={} warmPenalty={} coolPenalty={} goodCool={} goodWarm={} -> shift {}",
                    changed ? " (outfit changed)" : "", player.getGameProfile().getName(), t0, outfit.warmPenalty(), outfit.coolPenalty(),
                    extra.goodCool(), extra.goodWarm(), add);
        }
    }
}
