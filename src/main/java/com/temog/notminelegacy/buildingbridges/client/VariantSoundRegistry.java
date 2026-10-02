package com.temog.notminelegacy.buildingbridges.client;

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

    private static RegistryObject<SoundEvent> reg(String name) {
        return SOUNDS.register(name,
                () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath("buildingbridges", name)));
    }

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }
}
