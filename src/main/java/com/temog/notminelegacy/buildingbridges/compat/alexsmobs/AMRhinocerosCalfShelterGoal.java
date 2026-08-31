package com.temog.notminelegacy.buildingbridges.compat.alexsmobs;

import com.github.alexthe666.alexsmobs.entity.EntityRhinoceros;
import com.github.alexthe666.citadel.server.entity.pathfinding.raycoms.AdvancedPathNavigate;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemLoader;
import com.temog.notminelegacy.buildingbridges.ecosystem.EcosystemSpec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.EnumSet;
import java.util.List;

/**
 * Calf self-preservation: when a predator that preys on the young is near, a baby rhino keeps its
 * parent between itself and the danger rather than simply bolting.
 *
 * <p>The threat list is the ecosystem spec's {@code young_threats} (from
 * {@code data/buildingbridges/ecosystem/rhinoceros.json}) — the same set the adult
 * {@link AMRhinocerosCalfDefenseGoal} charges at when calves are around. Here it's read from the
 * calf's side: those species are the ones a calf shelters from.
 *
 * <h3>Behaviour</h3>
 * <ul>
 *   <li><b>Parent nearby</b> (the usual case) — the calf paths to the far side of the nearest adult
 *       rhino from the threat, so the adult screens it. As the threat circles, the calf keeps
 *       repositioning to stay behind the parent. This is deliberately <i>not</i> a blind flee: a
 *       calf's safest place is tucked behind two tonnes of angry parent, which is itself busy
 *       charging that predator ({@link AMRhinocerosCalfDefenseGoal}).</li>
 *   <li><b>No parent nearby</b> — with no guardian to hide behind, the calf falls back to putting
 *       distance between itself and the predator (a plain flee).</li>
 * </ul>
 *
 * <h3>Priority / interaction</h3>
 * Registered at {@code goalSelector} priority 3, so it preempts ordinary follow-parent/wander but
 * yields to AM's {@code AnimalAIPanicBaby} (priority 2): a calf that actually gets hurt panics
 * outright, while one that has merely spotted a predator shelters. Baby-only — {@link #canUse()}
 * short-circuits on any adult (adults handle threats via the charge/defense goals instead).
 *
 * <h3>Movement</h3>
 * Like the charge/melee goals, this drives AM's Citadel navigator through its own async request API
 * ({@link AdvancedPathNavigate#moveToXYZ}) rather than the raw vanilla {@code moveTo(x,y,z,speed)},
 * whose synchronous {@code createPath} returns {@code null} on this navigator (see
 * {@link AMRhinocerosChargeGoal} for the full note).
 */
public class AMRhinocerosCalfShelterGoal extends Goal {

    /** Radius at which a nearby young-threat first triggers sheltering. */
    private static final double THREAT_SCAN_RADIUS = 16.0;
    /** Slightly larger radius the threat must leave before the calf relaxes (hysteresis). */
    private static final double THREAT_KEEP_RADIUS = 20.0;
    /** How close an adult rhino must be to count as a guardian to hide behind. */
    private static final double PARENT_RANGE       = 12.0;
    /** How far past the parent (on the side away from the threat) the calf tucks itself. */
    private static final double SHELTER_OFFSET     = 2.5;
    /** How far the calf runs when there's no parent to shelter behind. */
    private static final double FLEE_DISTANCE      = 8.0;
    /** Movement speed multiplier while sheltering/fleeing (a scared calf hustles). */
    private static final double SHELTER_SPEED      = 1.3;
    /** Re-scan for the nearest threat + parent this often (ticks) so both are tracked as they move. */
    private static final int    RESCAN_INTERVAL    = 20;
    /** Throttle the idle {@link #canUse()} predator scan so every calf isn't scanning entities each tick. */
    private static final int    CANUSE_INTERVAL    = 10;

    private final EntityRhinoceros calf;
    private final AdvancedPathNavigate navigation;
    private final ResourceLocation rhinoTypeId;
    private final IRhinocerosBridge bridge;

    private LivingEntity threat;
    private EntityRhinoceros parent;
    private int rescanCooldown;
    private int canUseCooldown;

    public AMRhinocerosCalfShelterGoal(EntityRhinoceros calf) {
        this.calf        = calf;
        this.navigation  = (AdvancedPathNavigate) calf.getNavigation();
        this.rhinoTypeId = ForgeRegistries.ENTITY_TYPES.getKey(calf.getType());
        this.bridge      = (IRhinocerosBridge) calf;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!calf.isBaby()) return false;                                 // adults defend, not shelter
        if (canUseCooldown-- > 0) return false;                           // throttle the idle predator scan
        canUseCooldown = CANUSE_INTERVAL;
        if (!(calf.level() instanceof ServerLevel sl)) return false;

        EcosystemSpec spec = rhinoTypeId != null ? EcosystemLoader.get(rhinoTypeId) : null;
        if (spec == null || spec.youngThreats.isEmpty()) return false;

        this.threat = findNearestThreat(sl, spec, THREAT_SCAN_RADIUS);
        if (this.threat == null) return false;

        // Spotting a threat resets the sleep cycle too — a frightened calf shouldn't nap back
        // beside its parent (canUse's isRestable() check) the instant the danger is out of range.
        bridge.buildingbridges$setWakeLock(IRhinocerosBridge.WAKE_LOCK_TICKS);
        // A parent is preferred (shelter behind it) but not required — a lone calf flees instead.
        this.parent = findNearestParent(sl, PARENT_RANGE);
        this.rescanCooldown = RESCAN_INTERVAL;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (!calf.isBaby()) return false;
        if (this.threat == null || !this.threat.isAlive()) return false;
        return calf.distanceTo(this.threat) < THREAT_KEEP_RADIUS;
    }

    @Override
    public void tick() {
        // Track the threat (and re-check for a guardian) as everything moves around.
        if (--rescanCooldown <= 0) {
            rescanCooldown = RESCAN_INTERVAL;
            if (calf.level() instanceof ServerLevel sl) {
                EcosystemSpec spec = rhinoTypeId != null ? EcosystemLoader.get(rhinoTypeId) : null;
                if (spec != null) {
                    LivingEntity fresh = findNearestThreat(sl, spec, THREAT_KEEP_RADIUS);
                    if (fresh != null) this.threat = fresh;       // keep the last-known if momentarily out of scan
                    this.parent = findNearestParent(sl, PARENT_RANGE);
                }
            }
        }

        if (this.threat == null) return;
        calf.getLookControl().setLookAt(this.threat, 30.0F, 30.0F);   // keep eyes on the danger

        if (this.parent != null && this.parent.isAlive()) {
            // Tuck in on the far side of the parent from the threat, so the parent's bulk screens
            // the calf. Direction = threat → parent, extended past the parent by SHELTER_OFFSET.
            double dx = this.parent.getX() - this.threat.getX();
            double dz = this.parent.getZ() - this.threat.getZ();
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1.0E-4) { dx = 0.0; dz = 1.0; len = 1.0; }       // parent on top of threat — pick any side
            dx /= len; dz /= len;
            double sx = this.parent.getX() + dx * SHELTER_OFFSET;
            double sz = this.parent.getZ() + dz * SHELTER_OFFSET;
            navigation.moveToXYZ(sx, this.parent.getY(), sz, SHELTER_SPEED);
        } else {
            // No guardian to hide behind — just open the distance from the predator.
            double dx = calf.getX() - this.threat.getX();
            double dz = calf.getZ() - this.threat.getZ();
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 1.0E-4) { dx = 0.0; dz = 1.0; len = 1.0; }
            dx /= len; dz /= len;
            double fx = calf.getX() + dx * FLEE_DISTANCE;
            double fz = calf.getZ() + dz * FLEE_DISTANCE;
            navigation.moveToXYZ(fx, calf.getY(), fz, SHELTER_SPEED);
        }
    }

    @Override
    public void stop() {
        this.threat = null;
        this.parent = null;
        navigation.stop();
    }

    /**
     * Nearest living {@code young_threats} entity (or untrusted player, see
     * {@link IRhinocerosBridge#buildingbridges$isYoungThreat}) within {@code radius}, or
     * {@code null}.
     */
    private LivingEntity findNearestThreat(ServerLevel sl, EcosystemSpec spec, double radius) {
        List<LivingEntity> candidates = sl.getEntitiesOfClass(LivingEntity.class,
            calf.getBoundingBox().inflate(radius, 5.0, radius),
            e -> e.isAlive() && e != calf && bridge.buildingbridges$isYoungThreat(e, spec));

        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : candidates) {
            double d = calf.distanceToSqr(e);
            if (d < best) { best = d; nearest = e; }
        }
        return nearest;
    }

    /** Nearest adult rhino of the calf's own type within {@code radius} (the guardian), or {@code null}. */
    private EntityRhinoceros findNearestParent(ServerLevel sl, double radius) {
        EntityType<?> ownType = calf.getType();
        List<EntityRhinoceros> adults = sl.getEntitiesOfClass(EntityRhinoceros.class,
            calf.getBoundingBox().inflate(radius, 5.0, radius),
            a -> !a.isBaby() && a.isAlive() && a.getType() == ownType);

        EntityRhinoceros nearest = null;
        double best = Double.MAX_VALUE;
        for (EntityRhinoceros a : adults) {
            double d = calf.distanceToSqr(a);
            if (d < best) { best = d; nearest = a; }
        }
        return nearest;
    }
}
