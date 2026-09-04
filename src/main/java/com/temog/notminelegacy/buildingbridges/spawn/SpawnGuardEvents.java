package com.temog.notminelegacy.buildingbridges.spawn;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The authoritative runtime spawn veto — the ONLY per-spawn-attempt hot path in the framework.
 * Fires on {@link MobSpawnEvent.SpawnPlacementCheck}, which is the correct hook for exactly the
 * reasons SPEC.md section 3.4.1 verifies: it reaches both natural spawn paths
 * ({@code NaturalSpawner.java:218} = {@code NATURAL}, {@code :357} = {@code CHUNK_GENERATION}),
 * fires before any {@code Mob} instance is allocated (so a veto is free and cannot corrupt
 * state), and is {@code @HasResult}, so setting the DENY result forces a clean refusal.
 *
 * <p><b>Per-tick performance mandate (SPEC.md section 3.4.3), followed exactly in evaluation
 * order:</b> everything expensive is precomputed by {@link SpawnLoader} into one immutable
 * {@link SpawnRuntimeIndex.RuntimeIndex} behind one volatile field. When no spec is armed the
 * entire cost of this handler is one volatile reference read, one field read and one branch —
 * no allocation, no stream, no string concatenation, no {@code ResourceLocation} construction.
 *
 * <p><b>What this handler will NEVER do, by construction:</b> it never forces the ALLOW result —
 * doing so would force-allow a spawn that vanilla or another mod already refused, which is out of
 * scope and would silently override every other mod's own veto (SPEC.md section 3.4.2) — and it
 * never cancels the spawn through the sibling {@code FinalizeSpawn} event's own mechanism, which
 * belongs to a different, later event entirely, not this one. A denial sets only the DENY result
 * and returns; anything else leaves the result untouched at its default, preserving vanilla and
 * every other mod's logic exactly.
 */
public final class SpawnGuardEvents {

    /** Counters drained by {@link SpawnDiagnostics}; a plain increment, never an allocation. */
    private static final AtomicLong DENIED_COUNT = new AtomicLong();

    private SpawnGuardEvents() {}

    /** Called unconditionally from the BuildingBridges constructor — see the class javadoc. */
    public static void register() {
        MinecraftForge.EVENT_BUS.register(SpawnGuardEvents.class);

        // SpawnLoader's per-server bake stamp MUST be cleared on ServerStoppedEvent, and NEVER on
        // the sibling early-startup event Forge posts one line after runModifiers(server) runs
        // (ServerLifecycleHooks.java:97 calls runModifiers; that sibling event posts at line 98,
        // strictly after) — resetting the stamp there would erase what runModifiers had just
        // written and permanently disarm the SPEC.md section 3.3.3 drift diagnostic.
        // ServerStoppedEvent fires once per server, at teardown — strictly between one server's
        // last modify() and the next server's first apply() — which is the only correct place.
        // This exact mistake was caught and rejected in review; do not reintroduce it.
        MinecraftForge.EVENT_BUS.addListener(SpawnLoader::onServerStopped);
    }

    /**
     * {@code EventPriority.HIGH} so BB's habitat rule is decided before lower-priority listeners
     * that might set {@code ALLOW}, while leaving {@code HIGHEST} free for anything that must
     * pre-empt BB (SPEC.md section 3.4.1).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onSpawnPlacementCheck(MobSpawnEvent.SpawnPlacementCheck event) {
        // Step 1 (SPEC.md 3.4.3): the FIRST statement after reading the index is the armed
        // branch. A disarmed index returns here, before any other call or allocation — this is
        // the entire cost of the framework when no rule is loaded.
        SpawnRuntimeIndex.RuntimeIndex idx = SpawnLoader.runtimeIndex();
        if (!idx.armed()) return;

        // Step 2: branch on spawn type BEFORE any world access. SpawnPlacementCheck genuinely
        // fires for SPAWNER (BaseSpawner.java:112) and REINFORCEMENT (Zombie.java:295) among
        // every other MobSpawnType — idx.anyReason() is the union of every compiled rule's own
        // spawn_reasons (default {NATURAL, CHUNK_GENERATION}), tested once up front, so a reason
        // no rule ever asked for never reaches the per-entity lookup below and mob spawners /
        // zombie reinforcements are left completely untouched, exactly as promised.
        MobSpawnType reason = event.getSpawnType();
        if (!idx.anyReason().contains(reason)) return;

        // Step 3 + 4: exact-id rules via one HashMap hit; tag rules only when the list is
        // non-empty (empty whenever no spec in the whole framework uses an entity tag).
        EntityType<?> type = event.getEntityType();
        List<SpawnRuntimeIndex.RuntimeRule> exactRules = idx.byEntity().get(type);
        List<SpawnRuntimeIndex.RuntimeRule> tagRules = idx.tagRules();
        boolean hasExact = exactRules != null && !exactRules.isEmpty();
        if (!hasExact && tagRules.isEmpty()) return;

        ServerLevelAccessor level = event.getLevel();
        BlockPos pos = event.getPos();

        // Step 5 before step 6, always: RuntimeRule#denies tests the dimension selector (a hash
        // hit on a value already in hand) before the biome selector (the one call that actually
        // touches the world, via ServerLevelAccessor#getBiome) — SPEC.md section 3.4.3's mandated
        // ordering, and skipped entirely per-rule when DimensionSelector.isAny().
        if (hasExact) {
            for (int i = 0; i < exactRules.size(); i++) {
                if (exactRules.get(i).denies(level, pos, reason)) {
                    event.setResult(Event.Result.DENY);
                    DENIED_COUNT.incrementAndGet();
                    return;
                }
            }
        }

        // tagRules is a flat list across every spec that uses an entity tag, not pre-bucketed by
        // entity — so each entry is checked against THIS entity's own tag membership first
        // (type.builtInRegistryHolder().is(tag), legal here: this runs long after tag binding,
        // never inside a reload listener's apply()) before the same dimension/biome test.
        for (int i = 0; i < tagRules.size(); i++) {
            SpawnRuntimeIndex.RuntimeRule rule = tagRules.get(i);
            TagKey<EntityType<?>> tag = rule.entityTag();
            if (tag == null || !type.builtInRegistryHolder().is(tag)) continue;
            if (rule.denies(level, pos, reason)) {
                event.setResult(Event.Result.DENY);
                DENIED_COUNT.incrementAndGet();
                return;
            }
        }

        // No rule denied: leave the result untouched at its default so vanilla and every other
        // mod's logic is preserved exactly. The ALLOW result is never forced here — see the
        // class javadoc for why.
    }

    /** Drained by {@link SpawnDiagnostics}; never allocates on the hot path. */
    public static long deniedCount() {
        return DENIED_COUNT.get();
    }

    public static void resetCounters() {
        DENIED_COUNT.set(0);
    }
}
