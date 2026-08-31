package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.collision.CollisionLoader;
import com.temog.notminelegacy.buildingbridges.collision.CollisionSpec;
import net.minecraft.advancements.Advancement;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.AnimalTameEvent;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.List;
import java.util.Set;

/**
 * Generic event handler for ALL mob collisions registered in
 * {@code data/<namespace>/collision/*.json} via {@link CollisionLoader}.
 *
 * <p>Adding a new cross-mod mob collision at Tier 0 or Tier 1 requires only a JSON
 * file — this handler picks it up automatically on data-pack reload. No new Java needed.
 * Extension fields ({@code mirror_advancements}, {@code sound_overrides},
 * {@code grafts}, {@code item_interactions}) are all optional and additive.
 *
 * <h3>Features handled here (active runtime)</h3>
 * <ul>
 *   <li><b>Drop forwarding</b> ({@code inherit_loot_table}): when a canonical entity
 *       dies, rolls the specified loot table with full loot context (looting, killer
 *       player) and appends the results to the existing drop list.</li>
 *   <li><b>Spawn suppression</b> ({@code suppress_natural_spawns: true}): cancels natural
 *       world-gen spawns of the suppressed entity. Explicit spawns (spawn egg, command,
 *       breeding, etc.) are always exempted.</li>
 *   <li><b>Drop replacement</b> ({@code replace_loot_table: true}): the inherited table
 *       replaces the canonical entity's native drops instead of appending to them. No-op
 *       when the inherited table doesn't resolve, so native drops survive a missing mod.</li>
 *   <li><b>Spawn replacement</b> ({@code replace_spawns: true}): each cancelled suppressed
 *       spawn places a canonical entity at the same position instead — the canonical mob
 *       inherits the loser's spawn distribution without any worldgen data.</li>
 *   <li><b>Dimension whitelist</b> ({@code canonical_spawn_dimensions}): natural spawns of
 *       the canonical entity outside the listed dimensions are cancelled (exempt spawn
 *       types unaffected). Pair with {@code require_mods} so the whitelist can't refer to
 *       a dimension whose mod is missing.</li>
 *   <li><b>Advancement mirroring</b> ({@code mirror_advancements}): grants advancements to
 *       the responsible player based on the trigger type:
 *       <ul>
 *         <li>{@code "kill"}  — on canonical-mob death ({@code LivingDropsEvent})</li>
 *         <li>{@code "tame"}  — when canonical mob is tamed ({@code AnimalTameEvent});
 *                               only fires for standard {@code TameableAnimal} mobs —
 *                               custom taming (e.g. bears) should use data-file overrides</li>
 *         <li>{@code "breed"} — when canonical mob breeds ({@code BabyEntitySpawnEvent})</li>
 *       </ul>
 *   </li>
 *   <li><b>Sound overrides</b> ({@code sound_overrides}): handled globally by
 *       {@code CollisionSoundOverrideMixin} (a {@code LivingEntity} RETURN inject).
 *       This handler does not touch sounds.</li>
 * </ul>
 *
 * <h3>Documentation-only fields (not accessed at runtime by this handler)</h3>
 * <ul>
 *   <li>{@code grafts} / {@code item_interactions} — stored in {@link CollisionSpec} for
 *       auditing and future tooling.</li>
 * </ul>
 */
public final class CollisionBridgeHandler {

    // Spawn types that are always allowed even when suppression is active.
    private static final Set<MobSpawnType> EXEMPT_SPAWN_TYPES = Set.of(
            MobSpawnType.SPAWN_EGG, MobSpawnType.COMMAND, MobSpawnType.BREEDING,
            MobSpawnType.CONVERSION, MobSpawnType.DISPENSER, MobSpawnType.BUCKET
    );

    private CollisionBridgeHandler() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CollisionBridgeHandler.class);
    }

    // ── Death handler: drop forwarding + kill advancements ────────────────────

    @SubscribeEvent
    public static void onEntityDeath(LivingDropsEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        CollisionSpec spec = CollisionLoader.getByCanonical(event.getEntity().getType());
        if (spec == null) return;

        DamageSource source = event.getSource();

        // Drop forwarding — roll the suppressed mob's loot table on canonical death
        if (spec.inheritLootTable != null) {
            ServerLevel level = (ServerLevel) event.getEntity().level();
            LootTable table = level.getServer().getLootData().getLootTable(spec.inheritLootTable);
            if (table != LootTable.EMPTY) {
                // replace_loot_table: inherited table REPLACES the native drops instead of
                // stacking on them. Only when the table actually resolved — a missing table
                // (mod absent / bad path) must fall through to untouched native drops.
                if (spec.replaceLootTable) {
                    event.getDrops().clear();
                }
                LootParams.Builder builder = new LootParams.Builder(level)
                        .withParameter(LootContextParams.THIS_ENTITY, event.getEntity())
                        .withParameter(LootContextParams.ORIGIN, event.getEntity().position())
                        .withParameter(LootContextParams.DAMAGE_SOURCE, source)
                        .withOptionalParameter(LootContextParams.KILLER_ENTITY, source.getEntity())
                        .withOptionalParameter(LootContextParams.DIRECT_KILLER_ENTITY, source.getDirectEntity());
                if (source.getEntity() instanceof Player player) {
                    builder.withParameter(LootContextParams.LAST_DAMAGE_PLAYER, player);
                }
                table.getRandomItems(builder.create(LootContextParamSets.ENTITY)).forEach(stack -> {
                    ItemEntity ie = new ItemEntity(level,
                            event.getEntity().getX(), event.getEntity().getY(), event.getEntity().getZ(),
                            stack);
                    ie.setDefaultPickUpDelay();
                    event.getDrops().add(ie);
                });
            }
        }

        // Kill-trigger advancement mirroring
        if (spec.mirrorAdvancements != null && source.getEntity() instanceof ServerPlayer sp) {
            grantAdvancements(sp, spec.mirrorAdvancements, CollisionSpec.MirrorAdvancement.TRIGGER_KILL);
        }
    }

    // ── Tame handler ──────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onEntityTamed(AnimalTameEvent event) {
        if (!(event.getTamer() instanceof ServerPlayer sp)) return;
        CollisionSpec spec = CollisionLoader.getByCanonical(event.getAnimal().getType());
        if (spec == null || spec.mirrorAdvancements == null) return;
        grantAdvancements(sp, spec.mirrorAdvancements, CollisionSpec.MirrorAdvancement.TRIGGER_TAME);
    }

    // ── Breed handler ─────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onEntityBred(BabyEntitySpawnEvent event) {
        if (!(event.getCausedByPlayer() instanceof ServerPlayer sp)) return;
        CollisionSpec spec = CollisionLoader.getByCanonical(event.getParentA().getType());
        if (spec == null || spec.mirrorAdvancements == null) return;
        grantAdvancements(sp, spec.mirrorAdvancements, CollisionSpec.MirrorAdvancement.TRIGGER_BREED);
    }

    // ── Spawn suppression ─────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onSpawnCheck(MobSpawnEvent.FinalizeSpawn event) {
        if (EXEMPT_SPAWN_TYPES.contains(event.getSpawnType())) return;

        CollisionSpec spec = CollisionLoader.getBySuppressed(event.getEntity().getType());
        if (spec != null && spec.suppressNaturalSpawns) {
            event.setSpawnCancelled(true);
            // replace_spawns: the canonical entity takes the exact spot the suppressed mob
            // would have occupied — its biome weights, group sizes and chunk-gen placement
            // carry over with zero worldgen data. Finalized as CONVERSION (exempt above),
            // so this cannot re-enter either branch of this handler.
            if (spec.replaceSpawns) {
                spawnCanonicalReplacement(spec, event);
            }
            return;
        }

        // canonical_spawn_dimensions: dimension whitelist for the canonical entity's own
        // natural spawns (e.g. deer only inside twilightforest:twilight_forest).
        spec = CollisionLoader.getByCanonical(event.getEntity().getType());
        if (spec != null && spec.canonicalSpawnDimensions != null
                && !spec.canonicalSpawnDimensions.contains(
                        event.getLevel().getLevel().dimension().location())) {
            event.setSpawnCancelled(true);
        }
    }

    private static void spawnCanonicalReplacement(CollisionSpec spec, MobSpawnEvent.FinalizeSpawn event) {
        ServerLevelAccessor level = event.getLevel();
        Mob original = event.getEntity();
        Entity created = spec.canonical.create(level.getLevel());
        if (!(created instanceof Mob mob)) return;
        mob.moveTo(original.getX(), original.getY(), original.getZ(),
                   original.getYRot(), original.getXRot());
        net.minecraftforge.event.ForgeEventFactory.onFinalizeSpawn(
                mob, level, level.getCurrentDifficultyAt(mob.blockPosition()),
                MobSpawnType.CONVERSION, null, null);
        level.addFreshEntity(mob);
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private static void grantAdvancements(ServerPlayer sp,
                                          List<CollisionSpec.MirrorAdvancement> mirrors,
                                          String trigger) {
        PlayerAdvancements pa = sp.getAdvancements();
        for (CollisionSpec.MirrorAdvancement mirror : mirrors) {
            if (!trigger.equals(mirror.trigger())) continue;
            Advancement adv = sp.server.getAdvancements().getAdvancement(mirror.id());
            if (adv != null) {
                for (String key : adv.getCriteria().keySet()) {
                    pa.award(adv, key);
                }
            }
        }
    }
}
