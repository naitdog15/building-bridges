package com.temog.notminelegacy.buildingbridges.events;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.compat.critters.CritterColours;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Conversion of Naturalist snails and dragonflies into their Critters and Companions counterparts, with an
 * admin command that can convert them back. No compile dependency on either mod: registry ids and NBT key
 * strings only. Registered only when BOTH mods are loaded (see {@code BuildingBridges}).
 *
 * <p>Design and the pitfalls it avoids:
 * <ul>
 *   <li><b>The join event is never cancelled.</b> A cancelled entity that was loaded from disk is not
 *       re-saved, so a stop/crash before a replacement exists would delete it. The Naturalist mob joins
 *       normally and is queued instead.</li>
 *   <li><b>Conversion is deferred</b> to the server-tick end and capped per tick. Bucket release spawns
 *       the entity first and applies the bucket NBT (colour, health, name) afterwards, so a join-time
 *       snapshot would be wrong; deferral also avoids adding entities while a chunk section is loading.
 *       Entities removed before their turn (unloaded, killed) are dropped and convert at next load.</li>
 *   <li><b>Bounded retry.</b> A queued conversion that comes back SKIPPED or FAILED (unsafe moment, level
 *       mismatch, vehicle refused the replacement, exception) is parked in a delay list for
 *       {@link #RETRY_DELAY_TICKS} ticks and re-queued, at most {@link #MAX_ATTEMPTS} attempts in total, then
 *       dropped with one debug log. Parked entries cost no budget while waiting, so they never starve
 *       others; every dequeued entry (converted, skipped, failed or dropped) still costs one budget unit.
 *       The identity set {@code QUEUED} covers both the queue and the delay list, and
 *       {@code ServerStoppedEvent} clears all of it.</li>
 *   <li><b>No {@code finalizeSpawn}.</b> CAC's VariantBehaviour re-rolls {@code Variant} for every spawn
 *       type except BUCKET, which would destroy the mapped colour.</li>
 *   <li><b>Strip list.</b> Attributes/Health (Naturalist snail max health 2 vs CAC 16 would be imported),
 *       UUID/id (fresh identity, avoids duplicate-UUID clashes), Brain, Passengers, Leash, ForgeCaps
 *       (unknown capability payloads: never loaded into the replacement, but the original compound, if at
 *       most {@code MAX_STASHED_CAPS_BYTES}, is kept inside the {@code bb_legacy_nat} stash and put back into
 *       the recreated Naturalist mob by the reverse command), the other mod's own keys (forward: Color, FromBucket, HasEgg, Variant;
 *       reverse: Variant, SlimeHarvestCooldown, Climbing, HasChest, ChestItems, Owner, Sitting) and NoGravity
 *       (Naturalist's dragonfly is permanently gravity-free; CAC relies on gravity, so the reverse path
 *       writes NoGravity=true again). Transient combat state (AbsorptionAmount, HurtTime, DeathTime,
 *       HurtByTimestamp) is dropped; ActiveEffects are kept.</li>
 *   <li><b>Health ratio.</b> The replacement keeps {@code health / maxHealth} of the original applied to its
 *       own max health, clamped to [1, max], instead of resetting to full.</li>
 *   <li><b>Riders, vehicles and leashes are carried over.</b> A mob that rides a vehicle (for example a snail
 *       carried by a capybara) steps off, and the replacement is mounted on the same vehicle with
 *       {@code startRiding(vehicle, true)}; passengers of a vehicle mob are re-parented to the replacement.
 *       This happens after the replacement was added and BEFORE the original is discarded. If any link fails
 *       the original relationships are restored (passengers back on the original, original back on its
 *       vehicle) and the replacement is discarded, so the result is FAILED with nothing lost. A leash holder
 *       is transferred with {@code setLeashedTo(holder, true)} and the original leash is dropped without an
 *       item drop. A mob loaded from disk whose saved {@code Leash} compound has no resolved holder yet
 *       (vanilla resolves it in the first {@code tickLeash}) returns SKIPPED, which the bounded retry
 *       re-attempts later, so the lead is never lost; CAC's dragonfly cannot be leashed ({@code canBeLeashed} is false), so in that direction
 *       the lead item is dropped once instead.</li>
 *   <li><b>Colour system.</b> Forward: a snail's Naturalist {@code Color} 0..15 becomes the persistent
 *       {@code bb_snail_colour} (12/brown/missing: no key = undyed) and a dragonfly's {@code Variant} 0..2
 *       becomes {@code bb_dragonfly_variant}; both are written into the replacement's {@code ForgeData} inside
 *       the tag BEFORE {@code load}/add, never through a syncing setter. The CAC base {@code Variant} no longer
 *       derives from Color: it is the stable source-UUID hash, unless a Naturalist bucket released from a CAC
 *       snail carries {@code bb_cac_colour} (exact -1/0..15, overrides the Color mapping) and/or
 *       {@code bb_cac_variant} (0..2, overrides the hash) in its persistent data (copied there by
 *       {@code NaturalistSnailBucketDataMixin}); those keys are consumed and stripped. {@code bb_cac_slime_harvest_cooldown} (0..6000 ticks, also copied by
 *       the mixin) is restored as the replacement's {@code SlimeHarvestCooldown} so a bucket cannot reset it. A bucket with
 *       {@code bb_cac_variant} but no {@code bb_cac_colour} is an older bucket whose Color was only the variant,
 *       so it yields no dye. Reverse: a snail's Naturalist Color comes from the CURRENT {@code bb_snail_colour}
 *       (key missing = undyed or washed -> brown 12; the stashed Color is deliberately NOT used); a dragonfly's
 *       Variant comes from the current variant, then the stash (0..2), then the UUID hash; {@code bb_snail_colour},
 *       {@code bb_dragonfly_variant} and every {@code bb_cac_*} key are scrubbed from the Naturalist mob.</li>
 *   <li><b>Egg.</b> A Naturalist snail saved with {@code HasEgg=true} drops one {@code naturalist:snail_eggs}
 *       item at its position after a successful conversion so the egg is not lost.</li>
 *   <li><b>Add first, discard second:</b> if adding the replacement fails the original is left in place.
 *       Any exception is logged (see Rollback for what is kept).</li>
 *   <li><b>Origin tracking.</b> {@code Entity.changeDimension} re-adds an existing entity with
 *       {@code loadedFromDisk()==false}. The origin ("disk" or "new") is therefore recorded in the
 *       entity's persistent data ({@code bb_nat_origin}, regardless of config). A disk join ALWAYS
 *       promotes the stamp to "disk" (even over an earlier "new", so a saved mob is never treated as newly
 *       created). A non-disk join (fresh spawn, portal travel) preserves an existing valid stamp and only
 *       sets "new" if the stamp is absent or invalid, so a portal-travelling legacy mob stays legacy.
 *       Eligibility uses the stored stamp. The marker is stripped from the saved tag so it never reaches
 *       the replacement. Queue entries carry their origin and the matching config switch is re-checked
 *       when draining.</li>
 *   <li><b>Cancelled joins:</b> the handler runs at LOWEST priority and a mob is only converted if it is
 *       really the level's entity for its UUID ({@code level.getEntity(uuid) == src}).</li>
 *   <li><b>Rollback:</b> if anything fails once the add was attempted, the outcome depends on the original.
 *       If the original is still present the relationships are restored and the replacement is discarded
 *       (cleanup failures are logged), so there are never two entities. If the original is already removed
 *       (Entity.discard marks it removed before running removal callbacks, so a throwing callback can leave
 *       it removed) the replacement is KEPT so the mob is not lost. Only Exceptions are caught.</li>
 *   <li><b>No loop:</b> the CAC types never match the join filter, and a Naturalist mob produced by the
 *       reverse command carries the persistent marker {@code bb_no_convert=true}, which the join handler
 *       and the queue drain honour. Only the forward admin command ignores that marker (an explicit force);
 *       the marker is never copied to the CAC mob. It also survives a Naturalist bucket round trip: the mixin
 *       writes it into the bucket tag on save and restores it into persistent data on release.</li>
 *   <li><b>Reverse command</b> ({@code /buildingbridges convert_legacy reverse [radius] [dry]}): converts CAC
 *       snails/dragonflies that carry the {@code bb_legacy_nat} stash (so only mobs this class converted
 *       earlier) back to the Naturalist id recorded in the stash. Colour/Variant come from the current colour
 *       keys (see Colour system; snail without {@code bb_snail_colour} -> brown), FromBucket from the stash.
 *       Tamed CAC mobs are skipped on purpose, as Naturalist cannot represent taming. It runs through the
 *       same direction-parameterised routine as the forward conversion.</li>
 * </ul>
 */
public final class LegacyCritterMigration {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Naturalist id to CAC id. Hardcoded on purpose (independent of the collision spec format). */
    private static final Map<ResourceLocation, ResourceLocation> ID_MAP = Map.of(
            new ResourceLocation("naturalist", "snail"), new ResourceLocation("crittersandcompanions", "snail"),
            new ResourceLocation("naturalist", "dragonfly"), new ResourceLocation("crittersandcompanions", "dragonfly"));
    private static final ResourceLocation NAT_SNAIL = new ResourceLocation("naturalist", "snail");
    private static final ResourceLocation NAT_SNAIL_EGGS = new ResourceLocation("naturalist", "snail_eggs");

    /** ForgeData key holding the original Naturalist Color/Variant/FromBucket and the source id. */
    private static final String STASH_KEY = "bb_legacy_nat";

    /** ForgeData key recording whether the mob first joined from disk ("disk") or as new ("new"). */
    private static final String ORIGIN_KEY = "bb_nat_origin";

    /** ForgeData key on a Naturalist mob produced by the reverse command: never convert it again. */
    private static final String NO_CONVERT_KEY = "bb_no_convert";

    /** Tag keys removed in both directions. */
    private static final String[] STRIP_COMMON = {"id", "UUID", "Attributes", "Health", "AbsorptionAmount",
            "HurtTime", "DeathTime", "HurtByTimestamp", "Brain", "Passengers", "Leash", "ForgeCaps", "NoGravity"};
    /** Naturalist-only keys, removed on the way to CAC. */
    private static final String[] STRIP_FORWARD = {"Color", "FromBucket", "HasEgg", "Variant"};
    /** CAC-only keys, removed on the way to Naturalist. */
    private static final String[] STRIP_REVERSE = {"Variant", "SlimeHarvestCooldown", "Climbing", "HasChest",
            "ChestItems", "Owner", "Sitting"};

    /** Sentinel for a missing int key (outside every valid colour/variant range). */
    private static final int ABSENT = Integer.MIN_VALUE;
    /** Persistent keys copied from a CAC-made Naturalist snail bucket by NaturalistSnailBucketDataMixin. */
    private static final String KEY_CAC_COLOUR = "bb_cac_colour";
    private static final String KEY_CAC_VARIANT = "bb_cac_variant";
    /** Bucket-carried CAC slime harvest cooldown in ticks (CAC HARVEST_COOLDOWN is 6000). */
    private static final String KEY_CAC_SLIME_COOLDOWN = "bb_cac_slime_harvest_cooldown";
    private static final int MAX_SLIME_COOLDOWN = 20 * 60 * 5;
    /** Upper bound for a stashed ForgeCaps compound (larger payloads are dropped, never stashed). */
    private static final int MAX_STASHED_CAPS_BYTES = 16384;

    /** Total attempts per queued mob (first try included) and the wait between attempts. */
    private static final int MAX_ATTEMPTS = 3;
    private static final int RETRY_DELAY_TICKS = 200;

    /** A queued mob with its effective origin, the attempts used so far and the earliest next attempt. */
    private record Pending(Entity entity, boolean fromDisk, int attempts, long notBeforeGameTime) {}

    private static final ArrayDeque<Pending> QUEUE = new ArrayDeque<>();
    /** Entries waiting out their retry backoff. Their entities are also in {@link #QUEUED}. */
    private static final List<Pending> DELAYED = new ArrayList<>();
    /** Identity set of every entity currently in QUEUE or DELAYED. */
    private static final Set<Entity> QUEUED = Collections.newSetFromMap(new IdentityHashMap<>());
    private static boolean loggedFailure = false;

    private LegacyCritterMigration() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(LegacyCritterMigration.class);
    }

    /** Result of one conversion attempt. */
    private enum Result { CONVERTED, SKIPPED, FAILED }

    /** Conversion direction. */
    private enum Dir { FORWARD, REVERSE }

    private static boolean isLegacy(Entity e) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id != null && ID_MAP.containsKey(id);
    }

    /**
     * For a CAC mob that this class converted earlier (valid {@code bb_legacy_nat} stash whose {@code from}
     * matches its own type): the Naturalist id to convert it back to, else null.
     */
    private static ResourceLocation reverseNatId(Entity e) {
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        if (id == null || !ID_MAP.containsValue(id)) return null;
        CompoundTag pd = e.getPersistentData();
        if (!pd.contains(STASH_KEY, Tag.TAG_COMPOUND)) return null;
        CompoundTag stash = pd.getCompound(STASH_KEY);
        if (!stash.contains("from", Tag.TAG_STRING)) return null;
        ResourceLocation from = ResourceLocation.tryParse(stash.getString("from"));
        return from != null && id.equals(ID_MAP.get(from)) ? from : null;
    }

    private static boolean isEligible(Entity e, Dir dir) {
        return dir == Dir.FORWARD ? isLegacy(e) : reverseNatId(e) != null;
    }

    private static boolean hasNoConvertMarker(Entity e) {
        return e.getPersistentData().getBoolean(NO_CONVERT_KEY);
    }

    // ------------------------------------------------------------------ //
    //  Join -> queue -> tick drain
    // ------------------------------------------------------------------ //

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        // Master off: touch nothing (no origin stamp, no queue entry, no tick cost). Mobs already queued are dropped by isEnabled().
        if (!CrittersBridgeConfig.bridgeEnabled()) return;
        Entity entity = event.getEntity();
        if (!isLegacy(entity)) return;
        CompoundTag data = entity.getPersistentData();
        // A mob produced by the reverse command must never be converted again by the automatic path.
        if (data.getBoolean(NO_CONVERT_KEY)) return;
        if (event.loadedFromDisk()) {
            // A disk join always promotes the stamp to "disk", even if it was stamped "new" earlier.
            data.putString(ORIGIN_KEY, "disk");
        } else {
            // Non-disk join (fresh spawn, portal travel): keep a valid existing stamp, else mark "new".
            String stamp = data.contains(ORIGIN_KEY, Tag.TAG_STRING) ? data.getString(ORIGIN_KEY) : "";
            if (!"disk".equals(stamp) && !"new".equals(stamp)) {
                data.putString(ORIGIN_KEY, "new");
            }
        }
        boolean fromDisk = "disk".equals(data.getString(ORIGIN_KEY));
        if (!isEnabled(fromDisk)) return;
        if (QUEUED.add(entity)) QUEUE.add(new Pending(entity, fromDisk, 0, 0L));
    }

    private static boolean isEnabled(boolean fromDisk) {
        if (!CrittersBridgeConfig.bridgeEnabled()) return false;
        return fromDisk ? CrittersBridgeConfig.CONVERT_LEGACY_FROM_DISK.get()
                : CrittersBridgeConfig.CONVERT_NEWLY_CREATED.get();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || (QUEUE.isEmpty() && DELAYED.isEmpty())) return;
        promoteDue();
        if (QUEUE.isEmpty()) return;
        int budget = CrittersBridgeConfig.MAX_PER_TICK.get();
        // Only the entries present now are processed; anything queued by a conversion waits.
        int pending = QUEUE.size();
        while (pending-- > 0 && budget > 0) {
            Pending p = QUEUE.poll();
            if (p == null) break;
            budget--; // every dequeued entry costs budget, converted or not
            Entity e = p.entity();
            QUEUED.remove(e);
            if (e.isRemoved() || !isEnabled(p.fromDisk()) || hasNoConvertMarker(e)) continue;
            Result res = convert(e, Dir.FORWARD, false);
            if (res != Result.CONVERTED) retryLater(p, res);
        }
    }

    /** Moves parked entries whose backoff elapsed back into the queue; drops those that were removed. */
    private static void promoteDue() {
        for (Iterator<Pending> it = DELAYED.iterator(); it.hasNext(); ) {
            Pending p = it.next();
            Entity e = p.entity();
            if (e.isRemoved()) {
                it.remove();
                QUEUED.remove(e);
            } else if (e.level().getGameTime() >= p.notBeforeGameTime()) {
                it.remove(); // stays in QUEUED: it is queued again
                QUEUE.add(p);
            }
        }
    }

    /** Parks a failed/skipped entry for another attempt, or drops it after the last one. */
    private static void retryLater(Pending p, Result res) {
        Entity e = p.entity();
        int attempts = p.attempts() + 1;
        if (attempts >= MAX_ATTEMPTS) {
            LOGGER.debug("[BuildingBridges] Dropping legacy critter {} after {} attempts (last result {})",
                    e.getType(), attempts, res);
            return;
        }
        if (e.isRemoved() || !QUEUED.add(e)) return;
        DELAYED.add(new Pending(e, p.fromDisk(), attempts, e.level().getGameTime() + RETRY_DELAY_TICKS));
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        QUEUE.clear();
        DELAYED.clear();
        QUEUED.clear();
    }

    // ------------------------------------------------------------------ //
    //  Conversion routine (shared by the join queue and the command, both directions)
    // ------------------------------------------------------------------ //

    /** Naturalist to CAC when {@code dir} is FORWARD, CAC (with stash) back to Naturalist when REVERSE. */
    private static Result convert(Entity src, Dir dir, boolean force) {
        final boolean forward = dir == Dir.FORWARD;
        Entity dst = null;
        boolean addAttempted = false;
        Entity vehicle = src.getVehicle(); // original vehicle, if src is a passenger
        List<Entity> moved = new ArrayList<>(); // passengers already re-parented to dst
        List<ItemStack> extras = new ArrayList<>(); // items to drop once the conversion succeeded
        ServerLevel levelRef = null;
        Vec3 pos = src.position();
        try {
            if (src.isRemoved() || !(src.level() instanceof ServerLevel level)) return Result.SKIPPED;
            levelRef = level;
            // A join cancelled by another handler never made it into the level.
            if (level.getEntity(src.getUUID()) != src) return Result.SKIPPED;
            if (src instanceof LivingEntity ls0 && ls0.isDeadOrDying()) return Result.SKIPPED;
            // The automatic path honours the marker (also checked at drain); only a forced command ignores it.
            if (forward && !force && hasNoConvertMarker(src)) return Result.SKIPPED;
            // Naturalist cannot represent taming; never silently strip a pet.
            if (!forward && src instanceof TamableAnimal ta && ta.isTame()) return Result.SKIPPED;

            ResourceLocation srcId = ForgeRegistries.ENTITY_TYPES.getKey(src.getType());
            ResourceLocation dstId = forward ? (srcId == null ? null : ID_MAP.get(srcId)) : reverseNatId(src);
            if (srcId == null || dstId == null || !ForgeRegistries.ENTITY_TYPES.containsKey(dstId)) {
                return Result.SKIPPED;
            }
            EntityType<?> dstType = ForgeRegistries.ENTITY_TYPES.getValue(dstId);
            if (dstType == null) return Result.SKIPPED;
            ResourceLocation natId = forward ? srcId : dstId;
            boolean snail = NAT_SNAIL.equals(natId);

            // Snapshot BEFORE any relationship changes: stopRiding on a capybara stamps a re-board cooldown
            // into the persistent data, which must not reach the replacement.
            CompoundTag tag = new CompoundTag();
            src.saveWithoutId(tag);
            CompoundTag stashIn = src.getPersistentData().contains(STASH_KEY, Tag.TAG_COMPOUND)
                    ? src.getPersistentData().getCompound(STASH_KEY).copy() : new CompoundTag();
            // A mob freshly loaded from disk keeps its saved leash in Mob.leashInfoTag; isLeashed() and
            // getLeashHolder() only resolve on its first tickLeash. Stripping "Leash" now would silently lose
            // the lead, so skip: the bounded retry re-attempts after vanilla resolved (or dropped) the leash.
            if (src instanceof Mob lm && tag.contains("Leash", Tag.TAG_COMPOUND) && lm.getLeashHolder() == null) {
                return Result.SKIPPED;
            }
            // ForgeCaps is never loaded into the replacement; it is stashed (forward) / restored (reverse).
            CompoundTag capsIn = forward && tag.contains("ForgeCaps", Tag.TAG_COMPOUND)
                    ? tag.getCompound("ForgeCaps").copy() : null;
            if (capsIn != null && (capsIn.isEmpty() || capsIn.sizeInBytes() > MAX_STASHED_CAPS_BYTES)) {
                if (!capsIn.isEmpty()) LOGGER.debug("[BuildingBridges] ForgeCaps too large to stash, dropped");
                capsIn = null;
            }
            // Slime harvest cooldown carried through a Naturalist bucket (bounded ticks, forward only).
            int slimeCooldownIn = 0;

            // Colour-system keys, read from the snapshot and always scrubbed from the carried ForgeData.
            int cacColourIn = ABSENT;  // forward: bucket-carried exact colour (-1..15), ABSENT if none
            int cacVariantIn = -1;     // forward: bucket-carried base variant 0..2
            int curColour = -1;        // reverse: current bb_snail_colour 0..15, else -1
            int curDragonVariant = -1; // reverse: current bb_dragonfly_variant 0..2, else -1
            if (tag.contains("ForgeData", Tag.TAG_COMPOUND)) {
                CompoundTag forgeData = tag.getCompound("ForgeData");
                forgeData.remove(ORIGIN_KEY);
                forgeData.remove(NO_CONVERT_KEY); // never copied to a CAC mob / re-applied to a Naturalist mob
                if (!forward) forgeData.remove(STASH_KEY);
                if (forward) {
                    int c = readInt(forgeData, KEY_CAC_COLOUR);
                    if (c >= -1 && c <= 15) cacColourIn = c;
                    int v = readInt(forgeData, KEY_CAC_VARIANT);
                    if (v >= 0 && v <= 2) cacVariantIn = v;
                    int cd = readInt(forgeData, KEY_CAC_SLIME_COOLDOWN);
                    if (cd != ABSENT) slimeCooldownIn = Math.max(0, Math.min(MAX_SLIME_COOLDOWN, cd));
                } else {
                    int c = readInt(forgeData, CritterColours.SNAIL_COLOUR_KEY);
                    if (c >= 0 && c <= 15) curColour = c;
                    int v = readInt(forgeData, CritterColours.DRAGONFLY_VARIANT_KEY);
                    if (v >= 0 && v <= 2) curDragonVariant = v;
                }
                forgeData.remove(CritterColours.SNAIL_COLOUR_KEY);
                forgeData.remove(CritterColours.DRAGONFLY_VARIANT_KEY);
                for (String k : new ArrayList<>(forgeData.getAllKeys())) {
                    if (k.startsWith("bb_cac_")) forgeData.remove(k);
                }
                if (forgeData.isEmpty()) tag.remove("ForgeData");
            }

            boolean named = tag.contains("CustomName");
            boolean fromBucket = tag.getBoolean("FromBucket");
            boolean hasEgg = forward && snail && tag.getBoolean("HasEgg");
            int origColor = tag.contains("Color") ? tag.getInt("Color") : -1;
            int origVariant = tag.contains("Variant") ? tag.getInt("Variant") : -1;
            Entity holder = src instanceof Mob sm && sm.isLeashed() ? sm.getLeashHolder() : null;
            double ratio = 1.0d;
            if (src instanceof LivingEntity ls1 && ls1.getMaxHealth() > 0.0f) {
                ratio = ls1.getHealth() / ls1.getMaxHealth();
            }

            for (String k : STRIP_COMMON) tag.remove(k);
            for (String k : forward ? STRIP_FORWARD : STRIP_REVERSE) tag.remove(k);
            if (forward) {
                if (snail) {
                    // Base variant: bucket-carried value, else the stable UUID hash (independent of colour).
                    tag.putInt("Variant", cacVariantIn >= 0 ? cacVariantIn : Math.floorMod(src.getUUID().hashCode(), 3));
                    int colour;
                    if (cacColourIn != ABSENT) colour = cacColourIn;
                    else if (cacVariantIn >= 0) colour = -1; // older CAC bucket: its Color was only the variant
                    else colour = CritterColours.natColorToBBColour(origColor);
                    if (colour >= 0) putForgeInt(tag, CritterColours.SNAIL_COLOUR_KEY, colour);
                    // Restore the cooldown a bucket round trip would otherwise reset (CAC reads this top-level key).
                    if (slimeCooldownIn > 0) tag.putInt("SlimeHarvestCooldown", slimeCooldownIn);
                } else if (origVariant >= 0 && origVariant <= 2) {
                    putForgeInt(tag, CritterColours.DRAGONFLY_VARIANT_KEY, origVariant);
                }
                if (fromBucket || named) tag.putBoolean("PersistenceRequired", true);
            } else if (snail) {
                int natColor;
                // No bb_snail_colour key = undyed (or washed): brown. Never fall back to the stashed Color,
                // which would resurrect an old colour (conversion always writes the key for a dyed snail).
                if (curColour >= 0) natColor = CritterColours.bbColourToNatColor(curColour);
                else natColor = CritterColours.NATURALIST_BROWN;
                tag.putInt("Color", natColor);
                if (stashIn.getBoolean("FromBucket")) tag.putBoolean("FromBucket", true);
                restoreCaps(tag, stashIn);
            } else {
                int natVariant;
                int stashVariant = stashIn.contains("Variant") ? stashIn.getInt("Variant") : -1;
                if (curDragonVariant >= 0) natVariant = curDragonVariant;
                else if (stashVariant >= 0 && stashVariant <= 2) natVariant = stashVariant;
                else natVariant = Math.floorMod(src.getUUID().hashCode(), 3);
                tag.putInt("Variant", natVariant);
                tag.putBoolean("NoGravity", true); // Naturalist's dragonfly is permanently gravity-free
                restoreCaps(tag, stashIn);
            }

            dst = dstType.create(level);
            if (dst == null) return Result.SKIPPED;
            dst.load(tag);
            if (dst instanceof LivingEntity living) {
                float max = living.getMaxHealth();
                living.setHealth(Math.min(max, Math.max(1.0f, (float) (ratio * max))));
            }
            dst.moveTo(src.getX(), src.getY(), src.getZ(), src.getYRot(), src.getXRot());
            if (dst instanceof Mob mob) {
                mob.setYBodyRot(src instanceof LivingEntity sl ? sl.yBodyRot : src.getYRot());
                mob.setYHeadRot(src instanceof LivingEntity sl2 ? sl2.getYHeadRot() : src.getYRot());
            }
            if (forward) {
                CompoundTag stash = new CompoundTag();
                if (origColor >= 0) stash.putInt("Color", origColor);
                if (origVariant >= 0) stash.putInt("Variant", origVariant);
                if (fromBucket) stash.putBoolean("FromBucket", true);
                if (capsIn != null) stash.put("ForgeCaps", capsIn);
                stash.putString("from", String.valueOf(natId));
                dst.getPersistentData().put(STASH_KEY, stash);
            } else {
                dst.getPersistentData().putBoolean(NO_CONVERT_KEY, true);
            }

            // Deliberately NO finalizeSpawn: it would re-roll the mapped Variant.
            addAttempted = true; // set BEFORE the add so partial-add failures are covered
            if (!level.addFreshEntity(dst)) return Result.FAILED;

            // --- relationships: all of this is undone by rollback() if anything throws ---
            List<Entity> passengers = new ArrayList<>(src.getPassengers());
            if (vehicle != null) {
                src.stopRiding(); // frees the seat (Entity.canAddPassenger needs a free slot)
                if (src.getVehicle() != null) throw new IllegalStateException("dismount was refused");
                if (!dst.startRiding(vehicle, true)) throw new IllegalStateException("vehicle refused the replacement");
            }
            for (Entity p : passengers) {
                p.stopRiding();
                if (p.getVehicle() != null) throw new IllegalStateException("passenger dismount was refused");
                moved.add(p);
                if (!p.startRiding(dst, true)) throw new IllegalStateException("replacement refused a passenger");
            }
            boolean dropLead = false;
            if (holder != null) {
                // CAC's dragonfly has canBeLeashed()==false; do not leash it, drop the lead instead.
                boolean leashable = !forward || !"dragonfly".equals(dstId.getPath());
                if (leashable && dst instanceof Mob dm) {
                    dm.setLeashedTo(holder, true);
                    if (!dm.isLeashed()) throw new IllegalStateException("leash transfer failed");
                } else {
                    dropLead = true;
                }
            }
            if (hasEgg) {
                Item eggs = ForgeRegistries.ITEMS.containsKey(NAT_SNAIL_EGGS)
                        ? ForgeRegistries.ITEMS.getValue(NAT_SNAIL_EGGS) : null;
                if (eggs != null && eggs != Items.AIR) extras.add(new ItemStack(eggs));
            }
            if (dropLead) extras.add(new ItemStack(Items.LEAD));

            // Everything above succeeded: only now give up the original (no item drop for its leash).
            if (holder != null && src instanceof Mob sm2) sm2.dropLeash(true, false);
            src.discard();
            spawnExtras(level, pos, extras);
            return Result.CONVERTED;
        } catch (Exception t) {
            if (src.isRemoved()) {
                // Entity.discard marks the original removed before running removal callbacks; keep the
                // replacement (and its carried relationships) so the mob is not lost.
                LOGGER.warn("[BuildingBridges] Legacy critter conversion threw after the original mob "
                        + "was removed; the replacement was kept.", t);
                if (levelRef != null) spawnExtras(levelRef, pos, extras);
            } else {
                rollback(src, dst, vehicle, moved, addAttempted);
                if (!loggedFailure) {
                    loggedFailure = true;
                    LOGGER.warn("[BuildingBridges] Legacy critter conversion failed; the original "
                            + "mob was left in place (further failures logged at debug).", t);
                } else {
                    LOGGER.debug("[BuildingBridges] Legacy critter conversion failed", t);
                }
            }
            return Result.FAILED;
        }
    }

    /**
     * Restores the original relationships and discards the replacement. Order matters: passengers go back
     * first (discarding the replacement would otherwise eject them), then the original is re-mounted on its
     * vehicle, and only then is the replacement discarded. Each step is isolated so one failure cannot skip
     * the rest.
     */
    private static void rollback(Entity src, Entity dst, Entity vehicle, List<Entity> moved,
                                 boolean addAttempted) {
        for (Entity p : moved) {
            try {
                if (p.getVehicle() != src) {
                    p.stopRiding();
                    if (!p.startRiding(src, true)) {
                        LOGGER.warn("[BuildingBridges] Rollback could not re-mount a passenger on the original.");
                    }
                }
            } catch (Exception ex) {
                LOGGER.warn("[BuildingBridges] Rollback failed to restore a passenger.", ex);
            }
        }
        if (vehicle != null) {
            try {
                if (dst != null && dst.getVehicle() == vehicle) dst.stopRiding();
                if (src.getVehicle() != vehicle && !src.startRiding(vehicle, true)) {
                    LOGGER.warn("[BuildingBridges] Rollback could not re-mount the original on its vehicle.");
                }
            } catch (Exception ex) {
                LOGGER.warn("[BuildingBridges] Rollback failed to re-mount the original on its vehicle.", ex);
            }
        }
        if (addAttempted && dst != null) {
            try {
                if (dst instanceof Mob dm && dm.isLeashed()) dm.dropLeash(true, false);
                dst.discard(); // never leave two entities
            } catch (Exception cleanup) {
                LOGGER.warn("[BuildingBridges] Failed to discard the replacement during rollback.", cleanup);
            }
        }
    }

    /** Drops the collected items at the mob's position; a failure here never affects the conversion result. */
    private static void spawnExtras(ServerLevel level, Vec3 pos, List<ItemStack> extras) {
        for (ItemStack stack : extras) {
            try {
                level.addFreshEntity(new ItemEntity(level, pos.x, pos.y, pos.z, stack));
            } catch (Exception ex) {
                LOGGER.debug("[BuildingBridges] Could not drop a legacy conversion item", ex);
            }
        }
        extras.clear();
    }

    /** Reverse: puts the original Naturalist ForgeCaps (stashed by the forward conversion) back into the tag. */
    private static void restoreCaps(CompoundTag tag, CompoundTag stashIn) {
        if (stashIn.contains("ForgeCaps", Tag.TAG_COMPOUND)) tag.put("ForgeCaps", stashIn.getCompound("ForgeCaps").copy());
    }

    /** Int value of a numeric key, or {@link #ABSENT} when missing / not numeric. */
    private static int readInt(CompoundTag t, String key) {
        return t.contains(key, Tag.TAG_ANY_NUMERIC) ? t.getInt(key) : ABSENT;
    }

    /** Writes an int into the tag's ForgeData compound (created if needed), i.e. before the entity exists. */
    private static void putForgeInt(CompoundTag tag, String key, int value) {
        CompoundTag fd = tag.contains("ForgeData", Tag.TAG_COMPOUND) ? tag.getCompound("ForgeData") : new CompoundTag();
        fd.putInt(key, value);
        tag.put("ForgeData", fd);
    }

    // ------------------------------------------------------------------ //
    //  Admin command: /buildingbridges convert_legacy [reverse] [radius] [dry]   (also under /bb)
    // ------------------------------------------------------------------ //

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> d = event.getDispatcher();
        d.register(commandTree("buildingbridges"));
        d.register(commandTree("bb"));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> commandTree(String root) {
        return Commands.literal(root)
                .requires(src -> src.hasPermission(2))
                .then(Commands.literal("convert_legacy")
                        .executes(ctx -> run(ctx, Dir.FORWARD, 64, false))
                        .then(Commands.literal("dry").executes(ctx -> run(ctx, Dir.FORWARD, 64, true)))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 256))
                                .executes(ctx -> run(ctx, Dir.FORWARD, radius(ctx), false))
                                .then(Commands.literal("dry").executes(
                                        ctx -> run(ctx, Dir.FORWARD, radius(ctx), true))))
                        .then(Commands.literal("reverse")
                                .executes(ctx -> run(ctx, Dir.REVERSE, 64, false))
                                .then(Commands.literal("dry").executes(ctx -> run(ctx, Dir.REVERSE, 64, true)))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 256))
                                        .executes(ctx -> run(ctx, Dir.REVERSE, radius(ctx), false))
                                        .then(Commands.literal("dry").executes(
                                                ctx -> run(ctx, Dir.REVERSE, radius(ctx), true))))));
    }

    private static int radius(CommandContext<CommandSourceStack> ctx) {
        return IntegerArgumentType.getInteger(ctx, "radius");
    }

    private static int run(CommandContext<CommandSourceStack> ctx, Dir dir, int radius, boolean dry) {
        final boolean forward = dir == Dir.FORWARD;
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        Vec3 c = src.getPosition();
        double r2 = (double) radius * radius;
        AABB box = new AABB(c.x - radius, c.y - radius, c.z - radius, c.x + radius, c.y + radius, c.z + radius);
        List<Entity> found = new ArrayList<>(level.getEntities((Entity) null, box,
                e -> !e.isRemoved() && e.distanceToSqr(c) <= r2 && isEligible(e, dir)));

        int total = found.size();
        int carried = 0; // riders, vehicles and leashed mobs: carried over by the conversion, reported for information
        int tamed = 0;
        for (Entity e : found) {
            if (e.isPassenger() || e.isVehicle() || (e instanceof Mob m && m.isLeashed())) carried++;
            if (!forward && e instanceof TamableAnimal ta && ta.isTame()) tamed++;
        }

        if (dry) {
            int convertible = total - tamed;
            int cr = carried;
            int tm = tamed;
            src.sendSuccess(() -> Component.literal((forward ? "Legacy critters" : "Converted CAC critters")
                    + " within " + radius + " blocks: " + total + " found, " + convertible + " convertible, "
                    + cr + " riding/carrying/leashed (carried over)"
                    + (forward ? "" : ", " + tm + " tamed (skipped)") + ". Dry run, nothing changed."), false);
            return total;
        }

        int converted = 0;
        int skippedNow = 0;
        int failed = 0;
        for (Entity e : found) {
            Result res = convert(e, dir, true); // an explicit admin command forces, ignoring bb_no_convert
            if (res == Result.CONVERTED) {
                converted++;
                QUEUED.remove(e);
            } else if (res == Result.SKIPPED) {
                skippedNow++;
            } else {
                failed++;
            }
        }
        int cv = converted;
        int sk = skippedNow;
        int fl = failed;
        src.sendSuccess(() -> Component.literal(forward
                ? "Converted " + cv + " of " + total + " Naturalist snails/dragonflies within " + radius
                + " blocks (" + sk + " skipped, " + fl + " failed). Undo with convert_legacy reverse."
                : "Reversed " + cv + " of " + total + " converted CAC snails/dragonflies within " + radius
                + " blocks back to Naturalist (" + sk + " skipped, " + fl + " failed)."), true);
        return converted;
    }
}
