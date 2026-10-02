package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemTameGuard;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Set;

/**
 * Two species-agnostic {@link EcosystemSpec} consumers for on-hurt defensive behaviour:
 * {@code defensive_contact_effect} (platypus-style venom spur) and {@code retaliation}'s
 * group-escalation half (boar-sounder-style call for help). Both read the spec fresh per
 * event (never cached — see {@link EcosystemLoader#get}) so datapack reloads apply without
 * a restart, and both cheap-exit before touching the registry lookup so the 99% of hurt
 * events with no matching spec cost one {@code isClientSide}/{@code instanceof} check.
 *
 * <p>Registered unconditionally (no mod-presence gate): every check here is data-driven off
 * {@code EcosystemLoader}, which itself silently drops entity ids for mods that aren't
 * installed — there is nothing AM- or Naturalist-specific baked into this class.
 */
public final class EcosystemDefenseEvents {

    /**
     * Species whose own native class already applies {@code defensive_contact_effect}'s
     * mechanic in a hard-coded {@code hurt()} override, so this generic consumer must not
     * re-apply it. {@code alexsmobs:platypus} is the only entry today —
     * {@code EntityPlatypus.hurt(DamageSource, float)} (lines 202-209) applies
     * {@code minecraft:poison} for 100 ticks to {@code source.getDirectEntity()} whenever the
     * hit actually lands (i.e. {@code super.hurt()} returned true), which is exactly what
     * {@code platypus.json}'s {@code defensive_contact_effect} section documents — the field
     * exists on that spec purely as data-first parity/documentation, not for this handler to
     * act on. The data field stays reserved for FUTURE species that get a
     * {@code defensive_contact_effect} entry without already hard-coding it themselves.
     */
    @SuppressWarnings("removal")
    private static final Set<ResourceLocation> NATIVE_CONTACT_EFFECT_OWNERS = Set.of(
            new ResourceLocation("alexsmobs", "platypus")
    );

    /** Mirrors vanilla {@code HurtByTargetGoal.alertOthers()}'s own Y-inflation (10 blocks). */
    private static final double ALERT_RANGE_Y = 10.0;

    private EcosystemDefenseEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(EcosystemDefenseEvents.class);
    }

    // ── defensive_contact_effect ─────────────────────────────────────────────

    /**
     * {@code LivingDamageEvent} (post-resolution — armor/absorption/potion modifiers already
     * applied) is the correct hook here, not {@code LivingHurtEvent}: {@code EntityPlatypus}'s
     * own reference implementation only ever fires off the RESULT of {@code super.hurt()}
     * (i.e. the hit "actually landed"), and {@code LivingDamageEvent} is the Forge event that
     * matches that post-resolution timing. Using the pre-resolution {@code LivingHurtEvent}
     * would let a fully-blocked/absorbed hit still proc the effect, which native platypus
     * parity never would.
     */
    @SubscribeEvent
    public static void onDefensiveContactEffect(LivingDamageEvent event) {
        LivingEntity hurtEntity = event.getEntity();
        if (hurtEntity.level().isClientSide()) return;

        ResourceLocation hurtTypeId = ForgeRegistries.ENTITY_TYPES.getKey(hurtEntity.getType());
        if (hurtTypeId == null || NATIVE_CONTACT_EFFECT_OWNERS.contains(hurtTypeId)) return;

        EcosystemSpec spec = EcosystemLoader.get(hurtTypeId);
        EcosystemSpec.DefensiveContactEffect contactEffect = spec != null ? spec.defensiveContactEffect : null;
        if (contactEffect == null) return;
        if (!EcosystemSpec.DefensiveContactEffect.TRIGGER_ON_HURT_BY_LIVING.equals(contactEffect.trigger)) return;

        // getDirectEntity(), not getSource().getEntity(): matches EntityPlatypus.hurt()'s own
        // choice exactly (the immediate melee attacker, not e.g. the shooter behind a
        // projectile) — the venom spur is a contact reflex, not attributed retaliation.
        if (!(event.getSource().getDirectEntity() instanceof LivingEntity attacker)) return;

        attacker.addEffect(new MobEffectInstance(contactEffect.effect, contactEffect.durationTicks, contactEffect.amplifier));
    }

    // ── retaliation (group-escalation half only) ─────────────────────────────

    /**
     * Implements ONLY the group-alert half of {@code retaliation}. The struck individual's
     * own retaliation is already native vanilla behaviour wherever the target species carries
     * a {@code HurtByTargetGoal} (e.g. {@code naturalist:boar} priority-1 target goal) — it
     * reads {@code getLastHurtByMob()}/{@code getLastHurtByMobTimestamp()}, bookkeeping vanilla
     * sets upstream of any Forge event, one tick after this handler runs. Manually calling
     * {@code setTarget()} on the hurt entity here would be pure redundant work at best, and at
     * worst race the native goal's own {@code canUse()} gating (e.g. Boar's health-gated
     * {@code isAggro()}) with a target that has no backing goal to act on it.
     *
     * <p>What IS genuinely missing natively (per the boar audit: {@code HurtByTargetGoal} is
     * constructed with no {@code .setAlertOthers(...)} call, so {@code alertSameType} stays
     * false) is the call-for-help radius — so this mirrors vanilla's own
     * {@code HurtByTargetGoal.alertOther()} shape: same-type neighbors within
     * {@code escalation_radius} blocks (Y always ±10, matching vanilla's own hardcoded
     * {@code ALERT_RANGE_Y}) whose target is still {@code null} get {@code setTarget(attacker)}.
     * Neighbors that also implement {@link NeutralMob} additionally get
     * {@code setPersistentAngerTarget}/{@code startPersistentAngerTimer} — a raw
     * {@code Mob.setTarget()} does NOT feed {@code NeutralMob}'s own anger bookkeeping (see
     * {@code NeutralMob#updatePersistentAnger}), so without this an alerted neutral mob's
     * target is fragile and can be cleared by the very reset goals ({@code
     * ResetUniversalAngerTargetGoal}-style logic) that only ever check the persistent-anger
     * fields, not a raw target reference.
     */
    @SubscribeEvent
    public static void onRetaliationEscalation(LivingHurtEvent event) {
        LivingEntity hurtLiving = event.getEntity();
        if (hurtLiving.level().isClientSide()) return;
        if (!(hurtLiving instanceof Mob hurtEntity)) return;

        ResourceLocation hurtTypeId = ForgeRegistries.ENTITY_TYPES.getKey(hurtEntity.getType());
        if (hurtTypeId == null) return;

        EcosystemSpec spec = EcosystemLoader.get(hurtTypeId);
        EcosystemSpec.Retaliation retaliation = spec != null ? spec.retaliation : null;
        // escalationRadius == 0 is the documented "struck individual only" no-op for this
        // generic handler — that half is already native, nothing left for us to do.
        if (retaliation == null || !retaliation.whenHurt || retaliation.escalationRadius <= 0) return;

        if (!(event.getSource().getEntity() instanceof LivingEntity attacker)) return;
        if (EcosystemTameGuard.isProtectedPet(attacker)) return; // never rally a group against a tamed CAC pet
        // A creative/spectator player is never a legitimate provocation source — mirrors the
        // spirit of vanilla's own universal-anger player carve-outs (HurtByTargetGoal's
        // GameRules.RULE_UNIVERSAL_ANGER check, NeutralMob's isAngryAtAllPlayers gate).
        if (attacker instanceof Player player && (player.isCreative() || player.isSpectator())) return;

        double radius = retaliation.escalationRadius;
        AABB alertArea = AABB.unitCubeFromLowerCorner(hurtEntity.position()).inflate(radius, ALERT_RANGE_Y, radius);
        // hurtEntity.getClass() captures the concrete runtime type (e.g. Boar.class), exactly
        // like HurtByTargetGoal.alertOthers()'s own `this.mob.getClass()` scan — this is what
        // keeps "same type" scoped to the actual species rather than all Mob/Animal instances.
        List<? extends Mob> neighbors = hurtEntity.level().getEntitiesOfClass(hurtEntity.getClass(), alertArea, EntitySelector.NO_SPECTATORS);

        for (Mob neighbor : neighbors) {
            if (neighbor == hurtEntity) continue; // the struck individual stays on the native path
            if (neighbor.getTarget() != null) continue; // same guard vanilla's alertOther() uses

            neighbor.setTarget(attacker);
            if (neighbor instanceof NeutralMob neutralNeighbor) {
                neutralNeighbor.setPersistentAngerTarget(attacker.getUUID());
                neutralNeighbor.startPersistentAngerTimer();
            }
        }
    }
}
