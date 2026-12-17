package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.ArrayDeque;
import java.util.Iterator;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Hard limit on the block reads all weave scans may use together in one server tick. A scan reserves its worst case
 * first (its cube plus a capped number of shield rays of bounded length), then {@link #settle settles} to the reads it
 * really made, which {@code NuclearBridge.rayReads()} counts. When the tick's budget cannot hold the worst case the scan
 * is queued for a later tick (oldest first). The queue is bounded, its jobs expire, and a level's jobs are dropped when
 * the level unloads. Server thread only.
 */
public final class ScanBudget {
    /**
     * Smallest budget the config allows: twice the largest reservation of a low-half (target) scan, so every scan fits
     * an empty tick and nothing is ever admitted over the limit.
     */
    public static final int MIN_BUDGET = 2304;
    /** Most scans that may wait at once; beyond it a scan is skipped this round (its caller asks again later). */
    public static final int QUEUE_CAP = 512;
    /** Ticks a queued scan may wait before it is dropped as stale. */
    public static final int EXPIRE_TICKS = 100;

    /** A scan that can wait: its worst-case cost, the level it belongs to, when it was queued, its work and its clean-up. */
    private record Deferred(int cost, ResourceKey<Level> dimension, long queuedAt, Runnable task, Runnable onDrop) {}

    private static final ArrayDeque<Deferred> QUEUE = new ArrayDeque<>();
    private static int used;
    private static long total;
    private static int peak;
    private static int peakQueue;
    private static long ticks;
    private static long dropped;
    private static long maxWait;

    private ScanBudget() {}

    /** Reserves {@code reads} block reads for this tick. False (nothing reserved) when the budget would be passed. */
    public static boolean tryReserve(int reads) {
        if (used + reads > WeaveGate.scanBudget()) {
            return false;
        }
        used += reads;
        total += reads;
        return true;
    }

    /**
     * Like {@link #tryReserve} for work that may wait or be skipped (target scans): it only takes reads while the tick is
     * under half the budget, so the source scans always have the other half.
     */
    public static boolean tryReserveLow(int reads) {
        if (used + reads > WeaveGate.scanBudget() / 2) {
            return false;
        }
        used += reads;
        total += reads;
        return true;
    }

    /** After a reserved scan: gives back what the worst case held over the reads really made (never more than reserved). */
    public static void settle(int reserved, int actual) {
        int diff = reserved - Math.min(actual, reserved);
        used = Math.max(0, used - diff);
        total = Math.max(0L, total - diff);
    }

    /**
     * Queues a scan for a later tick. Runs from {@link #startTick()} once its cost fits in a tick's budget. The task
     * settles its own reads. False (nothing queued) when the queue is full; {@code onDrop} runs if it later expires or
     * its level unloads.
     */
    public static boolean defer(int cost, ResourceKey<Level> dimension, Runnable task, Runnable onDrop) {
        if (QUEUE.size() >= QUEUE_CAP) {
            dropped++;
            return false;
        }
        QUEUE.add(new Deferred(cost, dimension, ticks, task, onDrop));
        peakQueue = Math.max(peakQueue, QUEUE.size());
        return true;
    }

    /** Server tick start: resets the counter, drops stale jobs and runs queued scans, oldest first, while they fit. */
    public static void startTick() {
        peak = Math.max(peak, used);
        used = 0;
        ticks++;
        while (!QUEUE.isEmpty() && ticks - QUEUE.peek().queuedAt() > EXPIRE_TICKS) {
            QUEUE.poll().onDrop().run();
            dropped++;
        }
        while (!QUEUE.isEmpty() && used + QUEUE.peek().cost() <= WeaveGate.scanBudget()) {
            Deferred next = QUEUE.poll();
            maxWait = Math.max(maxWait, ticks - next.queuedAt());
            used += next.cost();
            total += next.cost();
            next.task().run();
        }
    }

    /** Drops every queued scan of a level that is unloading. */
    public static void dropLevel(ResourceKey<Level> dimension) {
        for (Iterator<Deferred> it = QUEUE.iterator(); it.hasNext();) {
            Deferred next = it.next();
            if (next.dimension().equals(dimension)) {
                it.remove();
                next.onDrop().run();
                dropped++;
            }
        }
    }

    /** Counts reads made by work that cannot wait (a bomb's one snapshot), so the numbers stay honest. */
    public static void note(int reads) {
        used += reads;
        total += reads;
    }

    /** Most reads any finished tick used since the server started (the tick in progress is not included). */
    public static int peak() {
        return peak;
    }

    public static int usedThisTick() {
        return used;
    }

    /** Reads made since the server started, for the performance test's log. */
    public static long total() {
        return total;
    }

    public static int queued() {
        return QUEUE.size();
    }

    public static int peakQueued() {
        return peakQueue;
    }

    /** Longest a queued scan waited before it ran (ticks), the refresh latency the overload adds. */
    public static long maxWait() {
        return maxWait;
    }

    public static long dropped() {
        return dropped;
    }

    public static void clear() {
        for (Deferred next : QUEUE) {
            next.onDrop().run();
        }
        QUEUE.clear();
        used = 0;
        peak = 0;
        peakQueue = 0;
        dropped = 0;
        maxWait = 0;
        total = 0;
    }

    /** Worst-case reads of one shield ray of length up to {@code length} (it steps half a block at a time). */
    public static int rayCost(double length) {
        return (int) Math.ceil(length * 2.0D) + 1;
    }
}
