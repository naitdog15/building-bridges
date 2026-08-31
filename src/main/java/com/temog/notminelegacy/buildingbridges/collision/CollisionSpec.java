package com.temog.notminelegacy.buildingbridges.collision;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Immutable, pre-resolved collision spec for one AM × Naturalist (or similar) mob pair.
 *
 * Built at data-pack reload by {@link CollisionLoader}.
 * All entity types are resolved to direct references — O(1) map lookup at runtime.
 *
 * <h3>JSON fields — Tier 0/1 (base, always supported)</h3>
 * <ul>
 *   <li>{@code canonical}               — the entity type that stays in the world ("winner")
 *   <li>{@code suppressed}              — the entity type displaced ("loser"); null = mod not loaded
 *   <li>{@code suppress_natural_spawns} — cancel world-gen spawns of suppressed (spawn eggs exempted)
 *   <li>{@code inherit_loot_table}      — loot table rolled on canonical death; omit to skip
 *   <li>{@code require_mods}            — modIds that must ALL be loaded or the spec is discarded
 *                                          (loader-time filter; not stored on the spec)
 *   <li>{@code replace_loot_table}      — with {@code inherit_loot_table}: clear the canonical's
 *                                          own drops first, so the inherited table fully replaces them
 *   <li>{@code replace_spawns}          — spawn the canonical entity in place of each cancelled
 *                                          suppressed natural spawn (inherits the loser's distribution)
 *   <li>{@code canonical_spawn_dimensions} — whitelist of dimension ids; natural spawns of the
 *                                          canonical entity anywhere else are cancelled
 * </ul>
 *
 * <h3>JSON fields — extension (all optional, null = feature disabled)</h3>
 * <ul>
 *   <li>{@code mirror_advancements} — list of advancement mirrors; each entry specifies an
 *       advancement ID and the event that should trigger it ({@code "kill"}, {@code "tame"},
 *       {@code "breed"}). String shorthand {@code "mod:adv/id"} defaults to {@code "kill"}.
 *   <li>{@code sound_overrides}     — map of slot → sound RL; consumed by a global
 *       {@code LivingEntity} mixin. Slots: {@code "ambient"}, {@code "hurt"}, {@code "death"}.
 *   <li>{@code grafts}              — documentation-only: behaviors ported from one mod to the other
 *   <li>{@code item_interactions}   — documentation-only: cross-mod item compat notes
 * </ul>
 */
public final class CollisionSpec {

    // ── Tier 0/1 fields ──────────────────────────────────────────────────────

    /** The entity type that persists in the world (the "winner"). */
    public final EntityType<?> canonical;

    /** The displaced entity type; null if that mod is not loaded. */
    @Nullable public final EntityType<?> suppressed;

    /**
     * Loot table path to roll on {@link #canonical} death and append to drops.
     * Null means no drop forwarding for this collision.
     */
    @Nullable public final ResourceLocation inheritLootTable;

    /** When true, natural world-gen spawns of {@link #suppressed} are cancelled. */
    public final boolean suppressNaturalSpawns;

    /**
     * When true (and {@link #inheritLootTable} resolves to a real table), the canonical
     * entity's own drops are cleared before the inherited table's rolls are added — the
     * inherited table fully replaces the native one instead of stacking on top of it.
     *
     * <p>Caveat: the clear removes everything already in the {@code LivingDropsEvent} drop
     * list, including equipment/saddle drops — only use on mobs that carry none. If the
     * inherited table is missing (its mod absent / bad path), the clear is skipped and
     * native drops fall through untouched.
     */
    public final boolean replaceLootTable;

    /**
     * When true, each cancelled natural spawn of {@link #suppressed} spawns a
     * {@link #canonical} at the same position instead (finalized as {@code CONVERSION}).
     * The canonical entity inherits the suppressed mob's exact spawn distribution —
     * biome weights, group sizes, chunk-gen placement — with zero worldgen data.
     */
    public final boolean replaceSpawns;

    /**
     * Dimension whitelist for natural spawns of {@link #canonical}; null = no restriction.
     * Non-exempt spawns (natural, chunk-gen, structure…) in any other dimension are
     * cancelled. Spawn eggs, commands, breeding etc. stay allowed everywhere.
     */
    @Nullable public final Set<ResourceLocation> canonicalSpawnDimensions;

    // ── Extension fields ─────────────────────────────────────────────────────

    /**
     * Advancements to mirror when specific events occur on the canonical mob.
     * Each entry carries an advancement ID and a trigger name.
     *
     * <p>Supported triggers:
     * <ul>
     *   <li>{@code "kill"}  — player kills the canonical mob (handled in {@code LivingDropsEvent})
     *   <li>{@code "tame"}  — canonical mob is tamed via {@code TameableAnimal.tame()}
     *                         (handled in {@code AnimalTameEvent}; custom taming like bears
     *                          should use the data-file override approach instead)
     *   <li>{@code "breed"} — canonical mob produces an offspring (handled in {@code BabyEntitySpawnEvent})
     * </ul>
     *
     * <p>Alternative (preferred for simple kill/tame advancements): override the advancement JSON
     * directly in {@code data/<mod>/advancements/} to add the canonical entity as an extra
     * criterion — zero runtime cost. See {@code data/alexsmobs/advancements/} for the bear pattern.
     */
    @Nullable public final List<MirrorAdvancement> mirrorAdvancements;

    /**
     * Sound slot overrides: slot key → SoundEvent ResourceLocation.
     * Slots: {@code "ambient"}, {@code "hurt"}, {@code "death"}.
     *
     * <p>Handled globally by {@code CollisionSoundOverrideMixin} which injects at RETURN on
     * {@code LivingEntity.getAmbientSound()}, {@code getHurtSound()}, and {@code getDeathSound()}.
     * An O(1) {@code CollisionLoader} lookup guards the fast-exit path — no cost for entities
     * without a collision spec.
     *
     * <p>JSON example (mix-and-match sounds from either mod):
     * <pre>{@code
     * "sound_overrides": {
     *   "ambient": "naturalist:mob.rattlesnake.rattle",
     *   "hurt":    "alexsmobs:entity.rattlesnake.hurt",
     *   "death":   "naturalist:mob.rattlesnake.death"
     * }
     * }</pre>
     */
    @Nullable public final Map<String, ResourceLocation> soundOverrides;

    /**
     * Documentation-only registry of behaviors grafted from one mod's entity onto the other.
     * Not accessed in any runtime hot path — read by tooling and future debug commands.
     */
    @Nullable public final List<GraftEntry> grafts;

    /**
     * Documentation-only registry of cross-mod item interactions (e.g. an AM item that
     * triggers a behaviour on the canonical Nat entity). Actual handling lives in the
     * per-mob mixin or goal; this field records the intent for auditing.
     */
    @Nullable public final List<ItemInteractionEntry> itemInteractions;

    public CollisionSpec(EntityType<?> canonical,
                         @Nullable EntityType<?> suppressed,
                         @Nullable ResourceLocation inheritLootTable,
                         boolean suppressNaturalSpawns,
                         boolean replaceLootTable,
                         boolean replaceSpawns,
                         @Nullable Set<ResourceLocation> canonicalSpawnDimensions,
                         @Nullable List<MirrorAdvancement> mirrorAdvancements,
                         @Nullable Map<String, ResourceLocation> soundOverrides,
                         @Nullable List<GraftEntry> grafts,
                         @Nullable List<ItemInteractionEntry> itemInteractions) {
        this.canonical                = canonical;
        this.suppressed               = suppressed;
        this.inheritLootTable         = inheritLootTable;
        this.suppressNaturalSpawns    = suppressNaturalSpawns;
        this.replaceLootTable         = replaceLootTable;
        this.replaceSpawns            = replaceSpawns;
        this.canonicalSpawnDimensions = canonicalSpawnDimensions;
        this.mirrorAdvancements       = mirrorAdvancements;
        this.soundOverrides           = soundOverrides;
        this.grafts                   = grafts;
        this.itemInteractions         = itemInteractions;
    }

    // ── Inner records ─────────────────────────────────────────────────────────

    /**
     * Maps an advancement ID to the in-game event that should grant it.
     *
     * <p>JSON forms — string shorthand (trigger defaults to {@code "kill"}):
     * <pre>{@code "alexsmobs:alexsmobs/rhinoceros" }</pre>
     * Full object form:
     * <pre>{@code { "id": "alexsmobs:alexsmobs/tame_rhino", "trigger": "tame" } }</pre>
     *
     * @param id      ResourceLocation of the advancement to grant
     * @param trigger When to grant it: {@code "kill"}, {@code "tame"}, or {@code "breed"}
     */
    public record MirrorAdvancement(ResourceLocation id, String trigger) {
        public static final String TRIGGER_KILL  = "kill";
        public static final String TRIGGER_TAME  = "tame";
        public static final String TRIGGER_BREED = "breed";
    }

    /**
     * Documents one behavior grafted from the suppressed mod's entity onto the canonical one
     * (or vice versa). JSON key: {@code "grafts"}.
     *
     * @param feature  Short identifier (e.g. {@code "charge_mechanic"})
     * @param from     Source entity registry ID (e.g. {@code "naturalist:rhinoceros"})
     * @param to       Target entity registry ID (e.g. {@code "alexsmobs:rhinoceros"})
     * @param impl     Comma-separated Java class names that implement the graft
     */
    public record GraftEntry(String feature, String from, String to, String impl) {}

    /**
     * Documents one cross-mod item interaction. JSON key: {@code "item_interactions"}.
     *
     * @param item         Registry ID of the item (e.g. {@code "alexsmobs:bear_dust"})
     * @param interaction  Interaction type (e.g. {@code "spawn_via_ritual"}, {@code "breeding_item"})
     * @param note         Human-readable context note
     */
    public record ItemInteractionEntry(String item, String interaction, String note) {}
}
