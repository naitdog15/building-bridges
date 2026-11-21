package com.temog.notminelegacy.buildingbridges.client;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.temog.notminelegacy.buildingbridges.ecosystem.sleep.NativeSleepCatalog;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers custom SoundEvents for warm/cold farm animal variants.
 * Each sound references vanilla .ogg files with pitch/volume tweaks in sounds.json.
 *
 * Warm variants  → slightly higher pitch, slightly quieter (think arid/hot)
 * Cold variants  → slightly lower pitch, slightly louder  (think woolly/stocky)
 *
 * NOTE: Sound events are registered under the "buildingbridges" namespace because
 * the sounds.json entries live in assets/buildingbridges/. The namespace
 * is a resource location concern, not a Java package concern.
 */
public final class VariantSoundRegistry {
    private VariantSoundRegistry() {}

    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, "buildingbridges");

    // ── Cow ───────────────────────────────────────────────────────────────
    public static final RegistryObject<SoundEvent> COW_WARM_AMBIENT = reg("entity.cow.warm_ambient");
    public static final RegistryObject<SoundEvent> COW_WARM_HURT    = reg("entity.cow.warm_hurt");
    public static final RegistryObject<SoundEvent> COW_WARM_DEATH   = reg("entity.cow.warm_death");
    public static final RegistryObject<SoundEvent> COW_COLD_AMBIENT = reg("entity.cow.cold_ambient");
    public static final RegistryObject<SoundEvent> COW_COLD_HURT    = reg("entity.cow.cold_hurt");
    public static final RegistryObject<SoundEvent> COW_COLD_DEATH   = reg("entity.cow.cold_death");

    // ── Pig ───────────────────────────────────────────────────────────────
    public static final RegistryObject<SoundEvent> PIG_WARM_AMBIENT = reg("entity.pig.warm_ambient");
    public static final RegistryObject<SoundEvent> PIG_WARM_HURT    = reg("entity.pig.warm_hurt");
    public static final RegistryObject<SoundEvent> PIG_WARM_DEATH   = reg("entity.pig.warm_death");
    public static final RegistryObject<SoundEvent> PIG_COLD_AMBIENT = reg("entity.pig.cold_ambient");
    public static final RegistryObject<SoundEvent> PIG_COLD_HURT    = reg("entity.pig.cold_hurt");
    public static final RegistryObject<SoundEvent> PIG_COLD_DEATH   = reg("entity.pig.cold_death");

    // ── Chicken ───────────────────────────────────────────────────────────
    public static final RegistryObject<SoundEvent> CHICKEN_WARM_AMBIENT = reg("entity.chicken.warm_ambient");
    public static final RegistryObject<SoundEvent> CHICKEN_WARM_HURT    = reg("entity.chicken.warm_hurt");
    public static final RegistryObject<SoundEvent> CHICKEN_WARM_DEATH   = reg("entity.chicken.warm_death");
    public static final RegistryObject<SoundEvent> CHICKEN_COLD_AMBIENT = reg("entity.chicken.cold_ambient");
    public static final RegistryObject<SoundEvent> CHICKEN_COLD_HURT    = reg("entity.chicken.cold_hurt");
    public static final RegistryObject<SoundEvent> CHICKEN_COLD_DEATH   = reg("entity.chicken.cold_death");

    // ── Cockroach ootheca ─────────────────────────────────────────────────
    public static final RegistryObject<SoundEvent> OOTHECA_CRACK = reg("block.cockroach_ootheca.crack");

    // ── Firefly ───────────────────────────────────────────────────────────
    public static final RegistryObject<SoundEvent> FIREFLY_DEPOSIT  = reg("entity.firefly.deposit");

    // ── Rhinoceros (AM sleep — resting snore) ───────────────────────────────
    // Naturalist has no rhino sleep sound; its only sleeper sound (bear_sleep) is itself the
    // vanilla fox snore, reused generically. We do the same here but with a rhino subtitle and
    // a deeper pitch to suit a large animal.
    public static final RegistryObject<SoundEvent> RHINOCEROS_SLEEP = reg("entity.rhinoceros.sleep");

    // ── Elephant (AM sleep — resting snore) ──────────────────────────────────
    // Same reused-fox-snore approach as the rhino, pitched even lower for the elephant's
    // larger size, with its own elephant subtitle.
    public static final RegistryObject<SoundEvent> ELEPHANT_SLEEP = reg("entity.elephant.sleep");

    // ── Aerbunny (Aether compat) ───────────────────────────────────────────
    public static final RegistryObject<SoundEvent> AERBUNNY_AMBIENT      = reg("entity.aerbunny.ambient");
    public static final RegistryObject<SoundEvent> AERBUNNY_JUMP         = reg("entity.aerbunny.jump");
    public static final RegistryObject<SoundEvent> AERBUNNY_BABY_AMBIENT = reg("entity.aerbunny.ambient.baby");
    public static final RegistryObject<SoundEvent> AERBUNNY_BABY_JUMP    = reg("entity.aerbunny.jump.baby");

    // ── Fly (BuildingBridges corpse-fly bridge) ──────────────────────────────
    // Plays in place of the fly's own idle buzz while landed on a corpse — see
    // AMFlyLandedStateMixin. Generated from vanilla llama ambient (tools/audio_bot/
    // generate_fly_sucking_sound.py), heavily pitched down and slowed into a soft slurp.
    public static final RegistryObject<SoundEvent> FLY_SUCKING = reg("entity.fly.sucking");

    // ── Vulture landed-state purr (vulture-purr plan, 2026-08-26) ────────────
    // Repeating short "purr" call played on a jittered interval while a vulture is landed on a
    // corpse -- see VultureLandedCallScheduler and NaturalistVultureCorpseGoal/
    // NaturalistVultureBeakFeedGoal/AMSoulVultureCorpseGoal. Naturalist's purr is generated from
    // its own vulture idle squawk (tools/audio_bot/generate_vulture_purr_sounds.py); Soul
    // Vulture's purr is generated separately from Alex's Mobs' own three soul_vulture_idle
    // sources, with added distortion for its own dry rasping soul-hiss style rather than a reuse
    // of the Naturalist clip.
    public static final RegistryObject<SoundEvent> VULTURE_PURR      = reg("entity.vulture.purr");
    public static final RegistryObject<SoundEvent> SOUL_VULTURE_PURR = reg("entity.soul_vulture.purr");

    // ── CAC snail egg laying (replaces vanilla turtle lay-egg sound/subtitle) ─────
    public static final RegistryObject<SoundEvent> CAC_SNAIL_LAY_EGG = reg("entity.cac_snail.lay_egg");

    // ── Sky Stone (AE2) meteor: distant crash heard by Oh No, More Meteors! (see MeteorsSkyStoneLook) ──
    public static final RegistryObject<SoundEvent> DISTANT_SKY_STONE_FAR = reg("distant.sky_stone.far");
    public static final RegistryObject<SoundEvent> DISTANT_SKY_STONE_VERY_FAR = reg("distant.sky_stone.very_far");

    // ── Sleep sounds (placeholder takes) ─────────────────────────────────────────
    // Events "<set>.sleep.<kind>", looked up through CacSleepSounds.get(mob, kind) (CAC) or
    // CacSleepSounds.getForSet(set, kind) (any set). Event keys must match the keys in
    // assets/buildingbridges/sounds.json.
    //  - CAC (21): sets cac.<mob> for the five full-treatment CAC mobs, 4 kinds each + otter water_lap.
    //    See _reference/building-bridges/docs/cac/sleep-assets-2026-11-04.
    //  - Alex's Mobs / Naturalist native sleepers (32): one set per row group of NativeSleepCatalog
    //    (nat.lion, nat.snake, am.tiger, am.snow_leopard, am.jerboa, am.bunfungus, am.potoo,
    //    am.cachalot_whale), 4 kinds each. Registered unconditionally (like the CAC events) so the
    //    synced sound registry is identical whichever mods are present.
    //    See _reference/building-bridges/docs/am-nat-sleep-2026-11-07.
    //  - Wave B1 (8): the catalog's GOAL rows nat.deer and nat.lizard (BB sleep goal), 4 kinds each, registered by
    //    the same loop after the native sets.
    //  - Wave 2, Naturalist half (12): GOAL rows nat.boar, nat.hippo, nat.duck, 4 kinds each, same catalog loop
    //    (no code change needed here; the rows in NativeSleepCatalog register them).
    private static final String[] SLEEP_KINDS = {"settle", "breath", "rare", "wake"};
    private static final List<String> CAC_SLEEP_SETS =
            List.of("cac.ferret", "cac.red_panda", "cac.otter", "cac.shima_enaga", "cac.snail");
    private static final Map<String, RegistryObject<SoundEvent>> SLEEP = new LinkedHashMap<>();
    static {
        // CAC first, in the original order (kind outer, mob inner), then the otter's extra kind.
        for (String kind : SLEEP_KINDS) {
            for (String set : CAC_SLEEP_SETS) {
                sleep(set, kind);
            }
        }
        sleep("cac.otter", "water_lap");
        // Native sleepers (list-driven from the catalog).
        for (String set : NativeSleepCatalog.soundSets()) {
            for (String kind : SLEEP_KINDS) {
                sleep(set, kind);
            }
        }
    }

    private static void sleep(String set, String kind) {
        SLEEP.put(set + "." + kind, reg(set + ".sleep." + kind));
    }

    /** Registered CAC sleep event for {@code mob}/{@code kind}, or null when unknown or not yet registered. */
    public static SoundEvent getCacSleep(String mob, String kind) {
        return getSleep("cac." + mob, kind);
    }

    /** Registered sleep event {@code <set>.sleep.<kind>}, or null when unknown or not yet registered. */
    public static SoundEvent getSleep(String set, String kind) {
        RegistryObject<SoundEvent> ro = SLEEP.get(set + "." + kind);
        return ro != null && ro.isPresent() ? ro.get() : null;
    }

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath("buildingbridges", name)));
    }

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }
}
