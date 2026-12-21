package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.CockroachConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.Direction;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CockroachSpiderEventHandler {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation BUG_PHEROMONES = new ResourceLocation("alexsmobs", "bug_pheromones");

    // Chunk-load fix round 4 (2026-08-03 second cross-model recheck, "new problems" 1 + open
    // findings 2/3 — supersedes round 3's removeIf-over-everything design). A container BE can
    // still be PENDING (not yet deserialized from its saved NBT) when ChunkEvent.Load fires — the
    // same live jstack that proved the Starwell deadlock also proves this via
    // LevelChunk.getBlockEntity force-promoting mid-promotion. onChunkLoad's immediate scan below
    // deliberately only reads already-instantiated block entities (never force-promotes), so a
    // still-pending reserve container is invisible to it and, being tracked only in the in-memory
    // CockroachContainerReserveTracker set, would otherwise never get registered — its queued
    // releases and maintenance would simply never resume after a restart.
    //
    // Round 2's mistake: ChunkEvent.Load fires at FULL promotion, but vanilla's own pending-BE
    // promotion (LevelChunk#postProcessGeneration) doesn't run until the chunk reaches
    // FullChunkStatus.BLOCK_TICKING, in a task ChunkMap#prepareTickingChunk queues separately from
    // — and with no fixed delay relative to — protoChunkToFullChunk/ChunkEvent.Load. A single
    // scan exactly one tick later can still run before that promotion, and a chunk stuck at
    // FULL/"border" for a while (a normal, documented Minecraft chunk-loading state — see
    // isPositionTicking below) might not reach BLOCK_TICKING until many ticks later, e.g. once a
    // player approaches. Discarding the entry after exactly one tick regardless of outcome (round
    // 2's behaviour) silently abandoned exactly that case.
    //
    // Round 3's mistake: it kept retrying every queued entry on every single server tick
    // (Set#removeIf over the whole pending set). Every loaded-but-not-yet-block-ticking chunk stays
    // queued for as long as it takes to reach BLOCK_TICKING, and with a high view distance and a
    // low simulation distance — or several widely separated players — that "border" ring can be
    // thousands of chunks, retried in full every tick, forever. That made the fix itself a tick-lag
    // source, in a change set whose whole purpose is fixing tick lag. Round 3 also dropped an entry
    // whenever getChunkNow() returned null, treating that as proof of a genuine unload; it isn't
    // (see tryScanIfTicking's javadoc) — a demoted-then-rescued chunk could be silently abandoned
    // with no guaranteed future ChunkEvent.Load to re-enqueue it.
    //
    // Round 4 fix (this revision): bounded, round-robin scanning — see MAX_CHUNK_SCANS_PER_TICK and
    // processPendingChunkScans — plus precise, event-driven removal on genuine unload only — see
    // onChunkUnload. Never our own getBlockEntity(pos) force-promotion at any point, satisfying
    // "never request a chunk".
    //
    // RESIDUAL LIMITATION, not a bug: a chunk that never reaches BLOCK_TICKING never has its block
    // entities ticked by vanilla itself either — vanilla's own BlockEntityTicker calls only run for
    // chunks vanilla is already ticking. A queued reserve container sitting in a chunk that stays
    // FULL/"border" forever (extreme view-distance-without-simulation-distance setups, or a forced
    // chunk vanilla itself never promotes further) genuinely has nothing to do yet — there is no
    // vanilla tick activity for it to participate in until BLOCK_TICKING is reached, at which point
    // this queue picks it up on its next round-robin turn. That is a property of vanilla's own chunk
    // lifecycle, not something this scan could "fix" by scanning harder or more often; the round-
    // robin bound above only controls how promptly we notice once vanilla itself makes it visible.
    //
    // Per-dimension Set<ChunkPos>, mirroring CockroachContainerReserveTracker's own ACTIVE_RESERVES
    // shape, now a LinkedHashSet specifically so iteration order == insertion order (required for
    // the round-robin rotation described on processPendingChunkScans) while keeping O(1)
    // contains/add/remove for the precise onChunkUnload removal. Bounded two ways: (1) each entry
    // is removed the moment it resolves (scanned or unloaded), and a dimension's Set is removed
    // entirely once empty, so this never accumulates stale entries during normal play; (2)
    // MAX_PENDING_CHUNK_SCANS below is a hard ceiling on the combined total across every dimension,
    // a safety valve for a pathological scenario rather than an expected limit — and, unlike round
    // 3, no longer a per-tick performance concern (see MAX_CHUNK_SCANS_PER_TICK). A dimension that
    // is dynamically removed at runtime (or the server shutting down) is drained explicitly by
    // onLevelUnload below, since it would otherwise stop appearing in onServerTick's
    // getAllLevels() sweep and strand its entry in this static map.
    private static final Map<ResourceKey<Level>, Set<ChunkPos>> PENDING_CHUNK_SCANS = new HashMap<>();

    // Per-tick processing budget for processPendingChunkScans (round 4 fix — see the class-level
    // comment above). Each server tick, at most this many queued entries are attempted, taken from
    // the front of each dimension's LinkedHashSet in insertion order; an entry that doesn't resolve
    // is re-added at the tail (see processPendingChunkScans), which rotates it behind every other
    // still-pending entry — a classic bounded round-robin queue. Per-tick cost is therefore
    // O(MAX_CHUNK_SCANS_PER_TICK) — a fixed constant, independent of how many chunks are queued —
    // never the whole-queue O(n) sweep round 3 did. 32 is a deliberately small, cheap-per-tick
    // number (each attempt is at most one getChunkNow + one isPositionTicking call, both non-
    // blocking pure state reads — see tryScanIfTicking): a queue of even a few thousand entries
    // still fully cycles within a couple of minutes of ticks, which is more than fast enough for a
    // "chunk hasn't started block-ticking yet" condition that is itself measured in seconds.
    private static final int MAX_CHUNK_SCANS_PER_TICK = 32;

    // See PENDING_CHUNK_SCANS' javadoc above. In ordinary play the steady-state total is bounded by
    // the perimeter of each loaded dimension's region — the ring of chunks that are FULL but not
    // yet BLOCK_TICKING is thin (a handful to a few hundred chunks even at a very large view
    // distance), and every entry drains itself on either a successful scan or its chunk genuinely
    // unloading (onChunkUnload). Round 3 sized this cap around per-tick cost, since every entry was
    // retried every tick; round 4's round-robin scanning makes per-tick cost independent of queue
    // size (MAX_CHUNK_SCANS_PER_TICK above), so this is purely a safety valve against unbounded
    // growth now, not a tuning knob — sized generously rather than tightly. 65536 is roughly 250x a
    // single dimension's perimeter at view distance 32 (~260 chunks), summed across every
    // simultaneously loaded dimension, at a trivial memory cost (a LinkedHashSet<ChunkPos> entry is
    // on the order of tens of bytes, so even the full cap is a few MB) — not expected to ever bind
    // in normal play. Hitting it means a reserve container in that one specific chunk may not get
    // registered until its chunk unloads and reloads (a fresh ChunkEvent.Load re-enqueues it then):
    // an accepted, narrow degrade under an extreme/pathological scenario, never a crash, block, or
    // force-load — and, unlike round 3, it is now logged (see onChunkLoad) rather than silent, so
    // the degrade is diagnosable instead of invisible.
    private static final int MAX_PENDING_CHUNK_SCANS = 65536;

    // Set true the first time MAX_PENDING_CHUNK_SCANS is hit, so onChunkLoad's warning below fires
    // once per breach rather than once per subsequent chunk load while still at the cap. Reset to
    // false the next time an enqueue succeeds normally (i.e. the total is back under the cap), so a
    // later, separate breach still gets its own warning. Plain static boolean is fine here: both
    // readers and writers only ever run on the single server thread (TickEvent.ServerTickEvent /
    // ChunkEvent.Load are both posted from tick processing), so there is no concurrent access to
    // guard against.
    private static boolean capWarningLogged = false;

    private CockroachSpiderEventHandler() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CockroachSpiderEventHandler.class);
    }

    @SubscribeEvent
    public static void onSpiderHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof CockroachSpiderHolder holder) {
            holder.buildingbridges$onSpiderHurt();
        }
    }

    @SubscribeEvent
    public static void onOothecaItemSpawn(EntityJoinLevelEvent event) {
        if (!CockroachConfig.bridgeEnabled()) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ItemEntity itemEntity)
                || !CockroachOothecaHelper.isAlexsMobsOotheca(itemEntity.getItem())) {
            return;
        }

        if (CockroachOothecaHelper.tryPlantDroppedOotheca(level, itemEntity)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        for (ServerLevel level : event.getServer().getAllLevels()) {
            // Deferred half of the chunk-load fix — run before tickTracked so a reserve
            // registered just now starts being maintained this same tick rather than next.
            processPendingChunkScans(level);
            CockroachContainerReserve.tickTracked(level);
            CockroachOothecaHelper.tickTrackedContainerOothecas(level);
        }
    }

    /**
     * Attempts to resolve up to {@link #MAX_CHUNK_SCANS_PER_TICK} chunk positions {@link
     * #onChunkLoad} queued for this level, registering any reserve container that vanilla's own
     * promotion pass has since made visible. Round-robin, bounded-per-tick design (round 4 fix —
     * see the class-level comment above); replaces round 3's whole-queue {@code removeIf} sweep,
     * which was itself an unbounded-per-tick lag source.
     *
     * <p>{@link #PENDING_CHUNK_SCANS}' per-dimension set is a {@link LinkedHashSet}, so its
     * iterator yields entries in insertion order. Each tick, at most {@link
     * #MAX_CHUNK_SCANS_PER_TICK} entries are pulled off the front via the iterator and attempted;
     * a resolved entry ({@link #tryScanIfTicking} returns {@code true} — scanned successfully) is
     * simply removed, while an unresolved one is also removed from its current position but
     * collected into {@code retry} and re-added afterwards. {@code LinkedHashSet#add} appends new
     * entries at the tail of iteration order, so re-adding an unresolved entry moves it behind
     * every other still-pending entry — exactly the rotation a round-robin needs. This makes
     * per-tick cost {@code O(MAX_CHUNK_SCANS_PER_TICK)}, a fixed constant independent of {@code
     * pending.size()}, while still guaranteeing every entry is retried again within {@code
     * ceil(pending.size() / MAX_CHUNK_SCANS_PER_TICK)} ticks no matter how large the queue grows —
     * nothing is ever skipped forever, it only ever waits longer to cycle back to.
     *
     * <p>Genuine unload is handled separately and precisely by {@link #onChunkUnload}, not here —
     * see {@link #tryScanIfTicking}'s javadoc for why {@code getChunkNow() == null} can no longer
     * be treated as proof of unload.
     *
     * <p>Chunk-safety invariant: never requests a chunk — see {@link #tryScanIfTicking}.
     */
    private static void processPendingChunkScans(ServerLevel level) {
        Set<ChunkPos> pending = PENDING_CHUNK_SCANS.get(level.dimension());
        if (pending == null || pending.isEmpty()) {
            return;
        }
        List<ChunkPos> retry = new ArrayList<>(MAX_CHUNK_SCANS_PER_TICK);
        Iterator<ChunkPos> iterator = pending.iterator();
        int budget = MAX_CHUNK_SCANS_PER_TICK;
        while (budget-- > 0 && iterator.hasNext()) {
            ChunkPos chunkPos = iterator.next();
            iterator.remove();
            if (!tryScanIfTicking(level, chunkPos)) {
                retry.add(chunkPos);
            }
        }
        // Re-added after the loop, not inside it: mutating a LinkedHashSet mid-iteration via any
        // path other than the same iterator's own remove() would risk ConcurrentModificationException.
        pending.addAll(retry);
        if (pending.isEmpty()) {
            // Prevents an empty Set from lingering in the outer map for a dimension that simply
            // has nothing pending right now — keeps PENDING_CHUNK_SCANS' total size (and therefore
            // MAX_PENDING_CHUNK_SCANS' accounting) exactly equal to genuinely queued chunks.
            PENDING_CHUNK_SCANS.remove(level.dimension());
        }
    }

    /**
     * Attempts to resolve one queued chunk position. Returns {@code true} when the caller should
     * stop tracking it — it was successfully scanned at BLOCK_TICKING — {@code false} to keep
     * retrying (this tick's round-robin rotates it to the back of the queue; see {@link
     * #processPendingChunkScans}). Genuine unload is <em>not</em> decided here — see below and
     * {@link #onChunkUnload}.
     *
     * <p>Chunk-safety invariant: only {@code getChunkNow} (non-blocking, returns {@code null}
     * instead of loading if absent) and {@code isPositionTicking} (below) are used — never a
     * chunk request, never a force-promotion of any block entity.
     */
    private static boolean tryScanIfTicking(ServerLevel level, ChunkPos chunkPos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkPos.x, chunkPos.z);
        if (chunk == null) {
            // Round 4 fix (2026-08-03 second cross-model recheck, open finding 2): getChunkNow()
            // returning null does NOT prove the chunk actually unloaded, so — unlike rounds 2/3 —
            // this no longer resolves the entry. FULL demotion completes/replaces the ChunkHolder's
            // FULL future (and therefore what getChunkNow can see) before the later unload callback
            // that actually fires ChunkEvent.Unload runs: see ChunkHolder.java:380 (future
            // replacement on ticket-level demotion) versus ChunkMap.java:497-507's scheduleUnload,
            // which posts ChunkEvent.Unload only from inside the branch that runs once the chunk
            // has genuinely been saved and removed (after LevelChunk#setLoaded(false)) — a later
            // point than a mere FULL-future read. A chunk that is demoted and then rescued before
            // that branch ever runs would be wrongly treated as unloaded here, and there is no
            // guarantee a fresh ChunkEvent.Load fires for a rescue that never fully unloaded — so
            // dropping the entry on a null read alone could silently strand it forever. Instead,
            // leave it queued; onChunkUnload is the only place that removes an entry for "chunk
            // unloaded", and it does so precisely, only on the real event.
            return false;
        }
        // Correct non-blocking 1.20.1 status test, verified by reading the mapped source rather
        // than assumed (round 2's bug): ServerChunkCache#isPositionTicking, defined at
        // reference/forge-1.20.1-mapped-src/net/minecraft/server/level/ServerChunkCache.java:283.
        // It looks up the chunk's ChunkHolder and calls
        // chunkHolder.getTickingChunkFuture().getNow(null) — CompletableFuture#getNow never
        // blocks, it just reads whatever the future currently holds, so this is a pure state read.
        // It answers true exactly once FullChunkStatus.BLOCK_TICKING has been reached for this
        // position, i.e. exactly the point at which
        // ChunkHolder.java:385-389 (scheduleFullChunkPromotion(..., FullChunkStatus.BLOCK_TICKING))
        // has already run LevelChunk#postProcessGeneration for this chunk (see
        // ChunkMap#prepareTickingChunk / LevelChunk.java:514, the same promotion path
        // PENDING_CHUNK_SCANS' javadoc cites) — so every pending block entity here is guaranteed
        // already force-promoted by vanilla itself, and getBlockEntities() below is complete.
        // ServerLevel#getChunkSource() is a public covariant override returning ServerChunkCache
        // (see ServerLevel.java:1004), so no cast is needed.
        if (!level.getChunkSource().isPositionTicking(chunkPos.toLong())) {
            return false; // still only FULL (or less) — a still-pending reserve may not be
                           // visible yet; retry next tick rather than guessing.
        }
        for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
            if (CockroachContainerReserve.hasReserve(blockEntity)) {
                // CockroachContainerReserve.register is a plain Set#add, so re-registering an
                // already-tracked position (e.g. one the immediate scan in onChunkLoad already
                // caught) is a harmless no-op, not a double-registration.
                CockroachContainerReserve.register(level, blockEntity.getBlockPos());
            }
        }
        return true;
    }

    /**
     * Fix 2 secondary leak (2026-08-03 cross-model recheck): {@link #PENDING_CHUNK_SCANS}
     * is static and keyed by {@code ResourceKey<Level>}, but {@link #onServerTick} only ever drains
     * keys still present in {@code event.getServer().getAllLevels()}. A dimension dynamically
     * unregistered at runtime (or the server shutting down, which posts this same event for every
     * level — see {@code MinecraftServer}'s stop sequence) stops appearing in {@code getAllLevels()}
     * but its map entry is otherwise untouched, so any still-pending {@code ChunkPos} set for it
     * would be stranded in this static map forever. Drop it explicitly here instead, mirroring the
     * same {@code LevelEvent.Unload} → per-dimension cleanup pattern
     * {@code net.minecraftforge.common.ForgeInternalHandler#onDimensionUnload} already uses for
     * {@code FakePlayerFactory}.
     */
    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            PENDING_CHUNK_SCANS.remove(level.dimension());
        }
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        // Chunk-load deadlock fix: do NOT call chunk.getBlockEntity(pos) here. For a position
        // still in the chunk's pending-BE queue, that call FORCE-PROMOTES it right now — inside
        // ChunkEvent.Load, i.e. inside chunk promotion itself — which runs that block entity's
        // onLoad() mid-promotion. A promoted BE (remnantstars' StarwellBlockEntity, in the
        // confirmed incident) can then reach into a neighbouring, not-yet-loaded chunk and park
        // the server thread waiting on itself forever (live jstack in
        // reference/session_context/2026-08-02/EVIDENCE-threaddump-starwell-freeze.txt). This
        // handler has no reason to force that promotion, and doing so also risks any other mod's
        // block entity the same way. Only look at block entities that are ALREADY instantiated;
        // a genuinely still-pending reserve container is caught by the deferred, non-force-
        // promoting re-check queued below instead of being silently skipped forever (2026-08-03
        // review, blocking bug 2 — see PENDING_CHUNK_SCANS's javadoc).
        if (!(event.getChunk() instanceof LevelChunk levelChunk)) {
            return;
        }
        for (BlockEntity blockEntity : levelChunk.getBlockEntities().values()) {
            if (CockroachContainerReserve.hasReserve(blockEntity)) {
                CockroachContainerReserve.register(level, blockEntity.getBlockPos());
            }
        }
        // A reserve container can still be PENDING (not yet promoted) at this exact instant — the
        // loop above only ever sees already-instantiated block entities, by design. Queue this
        // chunk for a deferred, non-force-promoting re-check that now keeps retrying, a bounded
        // number per tick (round-robin — see MAX_CHUNK_SCANS_PER_TICK / processPendingChunkScans),
        // until vanilla's own promotion has actually run (see PENDING_CHUNK_SCANS's javadoc and
        // tryScanIfTicking) instead of checking once and silently giving up. Note this queue is a
        // LinkedHashSet: new positions are always appended at the tail regardless of which branch
        // below adds them, which is exactly the ordering the round-robin in
        // processPendingChunkScans depends on.
        //
        // Set#add on an already-queued position (e.g. a rapid unload/reload racing this handler)
        // is a harmless no-op — no double-registration risk, matching CockroachContainerReserve
        // .register's own idempotent Set#add — and also does not disturb the entry's existing
        // rotation position, since LinkedHashSet#add is a no-op (not a re-insertion) for an
        // already-present element. The size-cap check is skipped for an already-queued position
        // for the same reason: re-adding it can never grow the set.
        Set<ChunkPos> dimensionPending = PENDING_CHUNK_SCANS.computeIfAbsent(level.dimension(), key -> new LinkedHashSet<>());
        if (dimensionPending.contains(levelChunk.getPos())) {
            return;
        }
        if (totalPendingChunkScans() < MAX_PENDING_CHUNK_SCANS) {
            dimensionPending.add(levelChunk.getPos());
            // Back under the cap with room to spare — a future breach is a distinct event worth its
            // own warning, so allow onChunkLoad to warn again next time the cap is actually hit.
            capWarningLogged = false;
            return;
        }
        // See MAX_PENDING_CHUNK_SCANS' javadoc: over the cap, this chunk simply isn't queued — an
        // accepted, narrow degrade under an extreme scenario, not a crash or a forced load. Unlike
        // round 3, this is no longer silent: log it once per breach (capWarningLogged guards
        // against re-warning on every subsequent chunk load while still at the cap) so the degrade
        // is diagnosable instead of invisible.
        if (!capWarningLogged) {
            LOGGER.warn("CockroachSpiderEventHandler: MAX_PENDING_CHUNK_SCANS ({}) reached; chunk {} "
                    + "in {} will not be queued for a deferred reserve scan until it unloads and "
                    + "reloads — a reserve container there may go unregistered until then",
                    MAX_PENDING_CHUNK_SCANS, levelChunk.getPos(), level.dimension().location());
            capWarningLogged = true;
        }
    }

    /**
     * Precise-removal half of the round 4 fix (see {@link #tryScanIfTicking}'s javadoc for why
     * {@code getChunkNow() == null} alone cannot be trusted to mean "unloaded"). Fires from {@code
     * ChunkMap#scheduleUnload} exactly when a {@link LevelChunk} has genuinely been saved and
     * removed — verified against {@code
     * reference/forge-1.20.1-mapped-src/net/minecraft/server/level/ChunkMap.java:497-507}: the
     * event is posted only inside the branch guarded by {@code this.pendingUnloads.remove(...) &&
     * chunk != null}, after {@code ((LevelChunk) chunk).setLoaded(false)} — i.e. after the unload
     * is real and final, not a mere ticket-level demotion (contrast the earlier, unreliable FULL-
     * future read {@code getChunkNow} performs, which can already read null well before this point
     * — see {@code ChunkHolder.java:380}). {@code ChunkEvent.java}'s own javadoc confirms the
     * pairing: "fired when vanilla Minecraft attempts to unload a Chunk from the level... in
     * Chunk.onChunkUnload()". A future reload of the same position fires a fresh {@link
     * ChunkEvent.Load}, which re-enqueues it (see {@link #onChunkLoad}), so this is a deferred
     * miss, not a silent permanent one — the same reasoning {@link #PENDING_CHUNK_SCANS}'s javadoc
     * already relies on for the round-robin-not-yet-scanned case.
     *
     * <p>{@code ChunkEvent.Unload} also fires client-side (see {@code ClientChunkCache.java:63}),
     * hence the same {@code instanceof ServerLevel} guard {@link #onChunkLoad} already uses.
     */
    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getChunk() instanceof LevelChunk levelChunk)) {
            return;
        }
        Set<ChunkPos> pending = PENDING_CHUNK_SCANS.get(level.dimension());
        if (pending != null && pending.remove(levelChunk.getPos()) && pending.isEmpty()) {
            // Mirrors processPendingChunkScans' own empty-set cleanup — keeps PENDING_CHUNK_SCANS'
            // total size exactly equal to genuinely queued chunks even when the last entry for a
            // dimension resolves via unload rather than via a successful scan.
            PENDING_CHUNK_SCANS.remove(level.dimension());
        }
    }

    /** Sum of every dimension's pending set size — see {@link #MAX_PENDING_CHUNK_SCANS}. */
    private static int totalPendingChunkScans() {
        int total = 0;
        for (Set<ChunkPos> pending : PENDING_CHUNK_SCANS.values()) {
            total += pending.size();
        }
        return total;
    }

    /** Cockroaches reproduce through oothecae: a bred pair gets the vanilla breeding payoff
     *  (hearts, stat/advancement, XP, love reset and cooldown) but no baby — parent A goes
     *  egg-ready instead and walks off to lay at a safe site. */
    @SubscribeEvent
    public static void onCockroachBred(BabyEntitySpawnEvent event) {
        if (!CockroachConfig.bridgeEnabled()) {
            return;
        }
        if (!(event.getParentA() instanceof CockroachBreedingState breeder)
                || !(event.getParentA() instanceof Animal parentA)
                || !(event.getParentB() instanceof Animal parentB)
                || !(parentA.level() instanceof ServerLevel level)) {
            return;
        }
        event.setCanceled(true);
        parentA.finalizeSpawnChildFromBreeding(level, parentB, null);
        breeder.buildingbridges$queueBredOotheca();
    }

    @SubscribeEvent
    public static void onContainerBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            CockroachContainerReserve.releaseAll(level, event.getPos(), true);
            respawnContainerCampers(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onContainerOpened(PlayerContainerEvent.Open event) {
        Player player = event.getEntity();
        if (!(player.level() instanceof ServerLevel serverLevel) || player.isSpectator()) {
            return;
        }

        Set<BlockPos> openedContainers = findOpenedStorageContainers(serverLevel, event.getContainer(), player);
        CockroachContainerReserve.releaseRandom(serverLevel, openedContainers, CockroachConfig.CONTAINER_OPEN_EJECT_CHANCE.get(), true);
        ejectContainerCampers(serverLevel, openedContainers, true, CockroachConfig.CONTAINER_OPEN_EJECT_CHANCE.get());
    }

    @SubscribeEvent
    public static void onPotionImpact(ProjectileImpactEvent event) {
        if (!(event.getProjectile() instanceof ThrownPotion potion)
                || event.getRayTraceResult().getType() != HitResult.Type.BLOCK
                || !(event.getRayTraceResult() instanceof BlockHitResult blockHit)
                || !isSplashOrLingeringBugPheromones(potion.getItem())) {
            return;
        }

        Level level = potion.level();
        BlockPos hitPos = blockHit.getBlockPos();
        if (CockroachGapNavigation.isCockroachStorageContainerBlock(level, hitPos)) {
            removeContainerOothecaHatching(level, hitPos);
            CockroachContainerReserve.releaseAll((ServerLevel) level, hitPos, true);
            ejectContainerCampers(level, hitPos, true);
        }
    }

    private static boolean isSplashOrLingeringBugPheromones(ItemStack stack) {
        if (!stack.is(Items.SPLASH_POTION) && !stack.is(Items.LINGERING_POTION)) {
            return false;
        }
        for (MobEffectInstance effect : PotionUtils.getMobEffects(stack)) {
            ResourceLocation effectId = ForgeRegistries.MOB_EFFECTS.getKey(effect.getEffect());
            if (BUG_PHEROMONES.equals(effectId)) {
                return true;
            }
        }
        return false;
    }

    private static void ejectContainerCampers(Level level, BlockPos pos, boolean frantic) {
        ejectContainerCampers(level, pos, frantic, 1.0D);
    }

    private static void ejectContainerCampers(Level level, BlockPos pos, boolean frantic, double chancePerCockroach) {
        ejectCampers(level, findContainerCampers(level, pos), frantic, chancePerCockroach);
    }

    private static void ejectContainerCampers(Level level, Set<BlockPos> positions, boolean frantic, double chancePerCockroach) {
        ejectCampers(level, findContainerCampers(level, positions), frantic, chancePerCockroach);
    }

    private static void ejectCampers(Level level, List<LivingEntity> campers, boolean frantic, double chancePerCockroach) {
        for (LivingEntity entity : campers) {
            if (chancePerCockroach < 1.0D && level.random.nextDouble() >= chancePerCockroach) {
                continue;
            }
            ((CockroachContainerCampState) entity).buildingbridges$ejectFromContainerCamp(frantic);
        }
    }

    private static void respawnContainerCampers(ServerLevel level, BlockPos pos) {
        List<LivingEntity> campers = findContainerCampers(level, pos);
        if (campers.isEmpty()) {
            return;
        }

        // The respawned entities are discard()+type.create() fresh (no NBT carried over), so any
        // per-entity cooldown would not survive this; stamp the position itself so the fresh
        // cockroaches can't immediately re-enter what is (or was) this same container.
        CockroachGapNavigation.markContainerExited(level, pos);

        int index = 0;
        for (LivingEntity camper : campers) {
            EntityType<?> type = camper.getType();
            boolean baby = camper instanceof AgeableMob ageable && ageable.isBaby();
            ((CockroachContainerCampState) camper).buildingbridges$clearContainerCampForRespawn();
            camper.discard();

            Entity spawned = type.create(level);
            if (!(spawned instanceof LivingEntity cockroach)) {
                continue;
            }
            if (baby && cockroach instanceof AgeableMob ageable) {
                ageable.setBaby(true);
            }
            Vec3 spawnPos = findContainerBreakRespawnPosition(level, pos, index++);
            cockroach.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, level.random.nextFloat() * 360.0F, 0.0F);
            level.addFreshEntity(cockroach);
        }
    }

    private static List<LivingEntity> findContainerCampers(Level level, BlockPos pos) {
        return findContainerCampers(level, Set.of(pos));
    }

    private static List<LivingEntity> findContainerCampers(Level level, Set<BlockPos> positions) {
        List<LivingEntity> campers = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (BlockPos pos : positions) {
            for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(level, pos)) {
                AABB searchBox = new AABB(containerPos).inflate(0.75D);
                for (LivingEntity entity : level.getEntitiesOfClass(LivingEntity.class, searchBox,
                        entity -> entity instanceof CockroachContainerCampState campState
                                && campState.buildingbridges$isCampingInContainerAt(containerPos))) {
                    if (seen.add(entity.getId())) {
                        campers.add(entity);
                    }
                }
            }
        }
        return campers;
    }

    private static Vec3 findContainerBreakRespawnPosition(ServerLevel level, BlockPos pos, int index) {
        Direction[] directions = Direction.Plane.HORIZONTAL.stream().toArray(Direction[]::new);
        for (int pass = 0; pass < 3; pass++) {
            Direction direction = directions[(index + pass) % directions.length];
            BlockPos base = pos.relative(direction);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos candidate = base.above(dy);
                Vec3 target = new Vec3(
                        candidate.getX() + 0.5D + (level.random.nextDouble() - 0.5D) * 0.35D,
                        candidate.getY(),
                        candidate.getZ() + 0.5D + (level.random.nextDouble() - 0.5D) * 0.35D);
                AABB bounds = new AABB(target.x - 0.2D, target.y, target.z - 0.2D,
                        target.x + 0.2D, target.y + 0.35D, target.z + 0.2D);
                if (level.noCollision(bounds) && level.getFluidState(candidate).isEmpty()) {
                    return target;
                }
            }
        }
        return new Vec3(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
    }

    private static void removeContainerOothecaHatching(Level level, BlockPos pos) {
        Container container = CockroachGapNavigation.getCockroachStorageContainer(level, pos);
        if (container == null) {
            return;
        }
        if (CockroachOothecaHelper.removeAllContainerOothecaHatchData(container)) {
            for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(level, pos)) {
                BlockEntity blockEntity = level.getBlockEntity(containerPos);
                if (blockEntity != null) {
                    blockEntity.setChanged();
                    level.sendBlockUpdated(containerPos, level.getBlockState(containerPos), level.getBlockState(containerPos), 3);
                }
            }
        }
    }

    private static Set<BlockPos> findOpenedStorageContainers(ServerLevel level, AbstractContainerMenu menu, Player player) {
        Set<BlockPos> positions = new HashSet<>();
        Set<Integer> seenContainers = new HashSet<>();

        for (Slot slot : menu.slots) {
            if (slot.container instanceof Inventory || !seenContainers.add(System.identityHashCode(slot.container))) {
                continue;
            }
            if (slot.container instanceof BlockEntity blockEntity) {
                BlockPos pos = blockEntity.getBlockPos();
                if (CockroachGapNavigation.isCockroachStorageContainerBlock(level, pos)) {
                    positions.addAll(CockroachGapNavigation.getCockroachStorageContainerPositions(level, pos));
                }
            }
        }

        if (positions.isEmpty()) {
            BlockPos origin = player.blockPosition();
            for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-5, -2, -5), origin.offset(5, 2, 5))) {
                if (CockroachGapNavigation.isCockroachStorageContainerBlock(level, pos)
                        && hasContainerCampers(level, pos)) {
                    positions.add(pos.immutable());
                }
            }
        }
        return positions;
    }

    private static boolean hasContainerCampers(Level level, BlockPos pos) {
        if (CockroachContainerReserve.count(level, pos) > 0) {
            return true;
        }
        for (BlockPos containerPos : CockroachGapNavigation.getCockroachStorageContainerPositions(level, pos)) {
            AABB searchBox = new AABB(containerPos).inflate(0.75D);
            if (!level.getEntitiesOfClass(LivingEntity.class, searchBox,
                    entity -> entity instanceof CockroachContainerCampState campState
                            && campState.buildingbridges$isCampingInContainerAt(containerPos)).isEmpty()) {
                return true;
            }
        }
        return false;
    }
}
