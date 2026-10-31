package com.temog.notminelegacy.buildingbridges.compat.dunes;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityMobGriefingEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

/**
 * Makes Vanilla Backport sulfur cubes spawned by Dunes-remapped spawners (ForgeData {@value #MARKER}) hostile
 * and unable to absorb items. Unmarked cubes are never touched. Active only while the Dunes "vb" module is
 * mounted; every step fails open.
 *
 * <p>VB 1.2.1 members touched (package {@code com.blackgear.vanillabackport.common.level.entities.mob.monster.sulfur_cube}):
 * <ul>
 *   <li>{@code SulfurCube$SulfurCubeSearchForItemsGoal} and {@code SulfurCube$SulfurCubeTemptGoal}: removed from the
 *       goal selector BY CLASS-NAME SUFFIX (private nested classes, found via {@code goalSelector.getAvailableGoals()}).</li>
 *   <li>{@code AbstractCubeMob$CubeMobMoveControl#setDirection(float, boolean)}: invoked reflectively so the cube
 *       steers toward its target (protected class in source, public in bytecode). If missing the cube still
 *       chases only through its random-direction goal.</li>
 *   <li>Pickup is blocked without touching VB: {@code Mob#aiStep} only calls {@code pickUpItem} behind
 *       {@code ForgeEventFactory.getMobGriefingEvent}, which we DENY for marked cubes. Player-fed absorption
 *       ({@code SulfurCube#mobInteract -> equipItem}) is blocked by cancelling EntityInteract on marked cubes.</li>
 *   <li>Melee does not use VB: VB returns false from {@code isDealsDamage()} and the entity has no ATTACK_DAMAGE
 *       attribute, so the goal here deals fixed damage itself.</li>
 * </ul>
 * Known gap: {@code SulfurCube#collectEquipmentChanges} re-runs registerGoals if the chest slot changes
 * (shear/absorb); absorption is blocked, so it cannot happen on marked cubes.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID)
public final class DunesHostileCubes {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MARKER = "bb_dunes_chamber";
    private static final ResourceLocation CUBE_ID = new ResourceLocation("minecraft", "sulfur_cube");
    private static final String MOVE_CONTROL =
            "com.blackgear.vanillabackport.common.level.entities.mob.monster.sulfur_cube.AbstractCubeMob$CubeMobMoveControl";
    private static final float DAMAGE = 3.0F;

    private static final ResourceLocation TRIAL_SPAWNER_ID = new ResourceLocation("ntrials", "trial_spawner");
    /** ntrials findSpawnPosition stays within a few blocks of the spawner. */
    private static final int TRIAL_SPAWNER_RADIUS = 6;
    private static boolean dirResolved;
    private static Method setDirection;

    private DunesHostileCubes() {}

    private static boolean marked(Entity e) {
        try {
            return e instanceof Mob && e.getPersistentData().getBoolean(MARKER)
                    && CUBE_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        try {
            Entity e = event.getEntity();
            if (event.getLevel().isClientSide()) return;
            inheritFromDyingParent(e);
            markNearTrialSpawner(e);
            if (!marked(e)) return;
            if (!DunesCompatPacks.activeModules().contains("vb")) return;
            Mob mob = (Mob) e;
            for (WrappedGoal w : mob.goalSelector.getAvailableGoals()) {
                if (w.getGoal() instanceof HostileCubeGoal) return; // already armed (re-join)
            }
            List<Goal> drop = new ArrayList<>();
            for (WrappedGoal w : mob.goalSelector.getAvailableGoals()) {
                String n = w.getGoal().getClass().getName();
                if (n.endsWith("SulfurCubeSearchForItemsGoal") || n.endsWith("SulfurCubeTemptGoal")) drop.add(w.getGoal());
            }
            for (Goal g : drop) mob.goalSelector.removeGoal(g);
            mob.goalSelector.addGoal(2, new HostileCubeGoal(mob));
            mob.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(mob, Player.class, true));
        } catch (RuntimeException ex) {
            LOGGER.warn("[BuildingBridges] hostile chamber cube setup failed, leaving cube vanilla", ex);
        }
    }

    /**
     * ntrials' TrialSpawnerBlockEntity stores SpawnEntity as a bare id and calls finalizeSpawn directly (no Forge
     * spawn event, no NBT), so its cubes cannot carry the marker. Mark a fresh cube that appears within
     * {@link #TRIAL_SPAWNER_RADIUS} blocks of an ntrials trial spawner instead.
     */
    private static void markNearTrialSpawner(Entity e) {
        try {
            if (!(e instanceof Mob) || e.tickCount != 0 || marked(e)
                    || !CUBE_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()))
                    || !DunesCompatPacks.activeModules().contains("ntrials")) return;
            BlockPos origin = e.blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(origin.offset(-TRIAL_SPAWNER_RADIUS, -TRIAL_SPAWNER_RADIUS, -TRIAL_SPAWNER_RADIUS),
                    origin.offset(TRIAL_SPAWNER_RADIUS, TRIAL_SPAWNER_RADIUS, TRIAL_SPAWNER_RADIUS))) {
                if (TRIAL_SPAWNER_ID.equals(ForgeRegistries.BLOCKS.getKey(e.level().getBlockState(p).getBlock()))) {
                    e.getPersistentData().putBoolean(MARKER, true);
                    return;
                }
            }
        } catch (RuntimeException ignored) {
            // fail open
        }
    }

    /** VB split children do not copy ForgeData: mark a fresh cube that appears next to a dying marked cube. */
    private static void inheritFromDyingParent(Entity e) {
        try {
            if (!(e instanceof Mob) || e.tickCount != 0 || marked(e)
                    || !CUBE_ID.equals(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()))) return;
            for (Mob p : e.level().getEntitiesOfClass(Mob.class, e.getBoundingBox().inflate(3.0), m -> m != e && !m.isAlive())) {
                if (marked(p)) {
                    e.getPersistentData().putBoolean(MARKER, true);
                    return;
                }
            }
        } catch (RuntimeException ignored) {
            // fail open
        }
    }

    @SubscribeEvent
    public static void onMobGriefing(EntityMobGriefingEvent event) {
        try {
            if (marked(event.getEntity())) event.setResult(Event.Result.DENY);
        } catch (RuntimeException ignored) {
            // fail open
        }
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        try {
            if (marked(event.getTarget())) {
                net.minecraft.world.item.Item it = event.getItemStack().getItem();
                if (it instanceof net.minecraft.world.item.BucketItem || it instanceof net.minecraft.world.item.ShearsItem) return;
                event.setCanceled(true);
            }
        } catch (RuntimeException ignored) {
            // fail open
        }
    }

    private static void steer(Mob mob) {
        try {
            if (!dirResolved) {
                dirResolved = true;
                Class<?> c = Class.forName(MOVE_CONTROL);
                setDirection = c.getMethod("setDirection", float.class, boolean.class);
                setDirection.setAccessible(true);
            }
            if (setDirection != null && setDirection.getDeclaringClass().isInstance(mob.getMoveControl())) {
                setDirection.invoke(mob.getMoveControl(), mob.getYRot(), true);
            }
        } catch (ReflectiveOperationException | RuntimeException ex) {
            setDirection = null;
        }
    }

    /** Chase the current target and bite it on contact. Own damage: VB cubes have no attack attribute. */
    private static final class HostileCubeGoal extends Goal {
        private final Mob mob;
        private int cooldown;

        HostileCubeGoal(Mob mob) {
            this.mob = mob;
            setFlags(EnumSet.of(Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = mob.getTarget();
            return t != null && t.isAlive() && mob.canAttack(t);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            LivingEntity t = mob.getTarget();
            if (t == null) return;
            mob.lookAt(t, 10.0F, 10.0F);
            steer(mob);
            if (cooldown > 0) cooldown--;
            double reach = mob.getBbWidth() * 0.5 + t.getBbWidth() * 0.5 + 0.6;
            if (cooldown <= 0 && mob.level() instanceof ServerLevel
                    && mob.distanceToSqr(t) <= reach * reach + 1.0 && mob.hasLineOfSight(t)) {
                DamageSource src = mob.damageSources().mobAttack(mob);
                if (t.hurt(src, DAMAGE)) {
                    mob.playSound(SoundEvents.SLIME_ATTACK, 1.0F,
                            (mob.getRandom().nextFloat() - mob.getRandom().nextFloat()) * 0.2F + 1.0F);
                }
                cooldown = 20;
            }
        }
    }
}
