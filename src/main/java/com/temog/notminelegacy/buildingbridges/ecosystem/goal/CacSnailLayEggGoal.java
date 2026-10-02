package com.temog.notminelegacy.buildingbridges.ecosystem.goal;

import com.temog.notminelegacy.buildingbridges.client.VariantSoundRegistry;
import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import com.temog.notminelegacy.buildingbridges.events.CritterSnailEggEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;

/**
 * Walks a pregnant Critters and Companions snail to a moist, shaded spot and lays Naturalist's
 * {@code naturalist:snail_eggs} block. Vanilla types only (the snail is identified by registry id by the
 * attach site, {@code CrittersEcosystemBehaviorEvents}); see {@link CritterSnailEggEvents} for the whole
 * pregnancy and hatch flow and the non-goals (hatchlings are wild: the egg block cannot carry ownership).
 *
 * <p><b>Placement rules</b> (verified against Naturalist 5.0pre4: {@code SnailEggBlock} is a plain block with
 * no state properties, no support/survival check and no block entity; it schedules its own hatch tick in
 * {@code onPlace}, so it is placed with its default state and nothing else is needed): the target block must
 * be in {@code #buildingbridges:cac_snail_egg_layable_on}, the air block above it receives the egg, the light at
 * that block must be at most {@code snailEggMaxLight}, and fewer than {@code snailEggDensityCap} CAC snails
 * plus snail egg blocks may stand within {@code snailEggDensityRadius}. Bright open ground is therefore
 * only used at night; a snail that finds no spot simply keeps the pregnancy and retries.
 *
 * <p><b>State.</b> {@code canUse} requires an adult, not sitting (ordered to sit or in a sitting pose),
 * pregnant snail; sitting also stops the goal, WITHOUT clearing the pregnancy, so laying resumes once the
 * snail is allowed to move again. The pregnancy is cleared only after {@code setBlock} succeeded.
 *
 * <p><b>Priority and cost.</b> Attached at priority 5. CAC's snail goals are Float0 Panic1 Sit2 Breed3 Tempt4
 * FollowParent5 FollowOwner6 DancingStroll7 Look8: this goal never replaces panic, sit, breed or tempt
 * (a goal only interrupts strictly higher numbers) and it does replace owner-following, fear avoidance and
 * strolling. It claims only the MOVE flag so floating in water still works. Nothing runs for non-pregnant
 * snails beyond one persistent-data lookup; the substrate scan is throttled to once per 3-6 seconds, and
 * the density scan runs only at the moment of laying (and once before a scan), skipping unloaded chunks.
 */
public class CacSnailLayEggGoal extends MoveToBlockGoal {

    public static final TagKey<Block> LAYABLE_ON = TagKey.create(Registries.BLOCK,
            new ResourceLocation("buildingbridges", "cac_snail_egg_layable_on"));

    private static final int SEARCH_RANGE = 8;
    private static final int VERTICAL_RANGE = 2;
    /** Ticks the snail spends on the spot before the egg appears. */
    private static final int LAY_TICKS = 60;
    /** Vertical half-extent of the egg-block density box. */
    private static final int DENSITY_VERTICAL = 4;

    private final PathfinderMob snail;
    private int layTicks;
    private boolean abort;

    public CacSnailLayEggGoal(PathfinderMob snail, double speed) {
        super(snail, speed, SEARCH_RANGE, VERTICAL_RANGE);
        this.snail = snail;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    private boolean mayLay() {
        return CritterSnailEggEvents.isPregnant(snail)
                && !snail.isBaby()
                && !isSitting()
                && CritterSnailEggEvents.isActive();
    }

    private boolean isSitting() {
        return snail instanceof TamableAnimal t && (t.isOrderedToSit() || t.isInSittingPose());
    }

    @Override
    public boolean canUse() {
        if (!mayLay()) return false;
        if (!(snail.level() instanceof ServerLevel level)) return false;
        // Same throttle as MoveToBlockGoal.canUse, but the crowding pre-check (at the snail's own
        // position; the spot is within a few blocks) and the substrate scan only run once per interval.
        if (nextStartTick > 0) {
            nextStartTick--;
            return false;
        }
        nextStartTick = nextStartTick(snail);
        return !isCrowded(level, snail.blockPosition()) && findNearestBlock();
    }

    @Override
    protected int nextStartTick(PathfinderMob mob) {
        return reducedTickDelay(60 + mob.getRandom().nextInt(60));
    }

    @Override
    public boolean canContinueToUse() {
        return !abort && mayLay() && super.canContinueToUse();
    }

    @Override
    public void start() {
        super.start();
        layTicks = 0;
        abort = false;
    }

    @Override
    public void stop() {
        layTicks = 0;
        abort = false;
        snail.getNavigation().stop();
    }

    @Override
    public double acceptedDistance() {
        return 1.5D;
    }

    @Override
    protected boolean isValidTarget(LevelReader level, BlockPos pos) {
        BlockPos above = pos.above();
        return level.getBlockState(pos).is(LAYABLE_ON)
                && level.isEmptyBlock(above)
                && level.getMaxLocalRawBrightness(above) <= maxLight();
    }

    @Override
    public void tick() {
        super.tick();
        if (!isReachedTarget()) {
            layTicks = 0;
            return;
        }
        snail.getNavigation().stop();
        layTicks++;
        if (!(snail.level() instanceof ServerLevel level)) return;
        BlockPos spot = blockPos.above();
        if (layTicks % 15 == 1) {
            level.sendParticles(ParticleTypes.ITEM_SLIME, spot.getX() + 0.5D, spot.getY() + 0.2D, spot.getZ() + 0.5D,
                    3, 0.2D, 0.05D, 0.2D, 0.02D);
        }
        if (layTicks < LAY_TICKS) return;

        Block egg = CritterSnailEggEvents.eggBlock();
        if (egg == null || !isValidTarget(level, blockPos) || isCrowded(level, spot)) {
            abort = true; // conditions changed while walking/laying: keep the pregnancy, retry later
            nextStartTick = reducedTickDelay(200);
            return;
        }
        BlockState state = egg.defaultBlockState();
        if (level.setBlock(spot, state, 3)) {
            level.gameEvent(GameEvent.BLOCK_PLACE, spot, GameEvent.Context.of(snail, state));
            // Own event (sounds.json already applies volume 0.7 / pitch 1.2 to the turtle drop_egg
            // files), so the call-site volume is only a modest scale; falls back to the turtle sound.
            SoundEvent laySound = VariantSoundRegistry.CAC_SNAIL_LAY_EGG.isPresent()
                    ? VariantSoundRegistry.CAC_SNAIL_LAY_EGG.get() : SoundEvents.TURTLE_LAY_EGG;
            boolean own = laySound != SoundEvents.TURTLE_LAY_EGG;
            level.playSound(null, spot, laySound, SoundSource.BLOCKS, own ? 0.5F : 0.3F,
                    own ? 0.95F + level.random.nextFloat() * 0.2F : 0.9F + level.random.nextFloat() * 0.2F);
            CritterSnailEggEvents.setPregnant(snail, false); // only after a successful placement
            abort = true; // goal is done
        } else {
            abort = true;
            nextStartTick = reducedTickDelay(200);
        }
    }

    private static int maxLight() {
        return CrittersBridgeConfig.SNAIL_EGG_MAX_LIGHT.get();
    }

    /** True when CAC snails plus snail egg blocks around {@code center} reach the configured cap. */
    private boolean isCrowded(ServerLevel level, BlockPos center) {
        int radius = CrittersBridgeConfig.SNAIL_EGG_DENSITY_RADIUS.get();
        int cap = CrittersBridgeConfig.SNAIL_EGG_DENSITY_CAP.get();
        // Entities first (cheap, and the laying snail itself is counted: it will be one of the cap).
        AABB box = new AABB(center).inflate(radius);
        int count = level.getEntitiesOfClass(PathfinderMob.class, box, CritterSnailEggEvents::isCacSnail).size();
        if (count >= cap) return true;
        Block egg = CritterSnailEggEvents.eggBlock();
        if (egg == null) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                p.set(center.getX() + dx, center.getY(), center.getZ() + dz);
                if (!level.hasChunkAt(p)) continue; // never force-load chunks for a crowding check
                for (int dy = -DENSITY_VERTICAL; dy <= DENSITY_VERTICAL; dy++) {
                    p.setY(center.getY() + dy);
                    if (level.getBlockState(p).is(egg) && ++count >= cap) return true;
                }
            }
        }
        return false;
    }
}
