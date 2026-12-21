package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.config.CrittersBridgeConfig;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.BabyEntitySpawnEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;

/**
 * Egg laying for Critters and Companions (CAC) snails, server side. No CAC or Naturalist imports:
 * every mob and block is resolved by registry id. Registered only when BOTH {@code crittersandcompanions}
 * and {@code naturalist} are loaded (see {@code BuildingBridges}).
 *
 * <h3>Flow</h3>
 * <ol>
 *   <li>Two CAC snails breed through CAC's ordinary vanilla {@code BreedGoal}. Vanilla
 *       {@code Animal.spawnChildFromBreeding} builds the CAC child (not yet added to the world) and posts
 *       {@link BabyEntitySpawnEvent}.</li>
 *   <li>{@link #onBabySpawn} (only when {@link #isActive()}): cancels the event, so no live baby is spawned,
 *       and marks one parent pregnant with the persistent-data flag {@link #PREGNANT_KEY} (saved
 *       automatically with the entity as {@code ForgeData}). Vanilla's cancelled path itself already sets
 *       both parents' age to 6000 (the normal adult breeding cooldown) and resets their love state, so
 *       that part is NOT repeated here.</li>
 *   <li>Vanilla's cancelled path returns before everything {@code finalizeSpawnChildFromBreeding} does, so
 *       this handler replays the parts that matter: the heart burst (entity event 18), the animals-bred
 *       stat and the {@code BRED_ANIMALS} advancement trigger for the player who fed them (the trigger takes
 *       a {@code null} child, exactly as Naturalist's own egg-layer breeding does), and the 1-7 XP orb when
 *       the {@code doMobLoot} gamerule allows it. The love cause is read here, before the reset.</li>
 *   <li>{@code CacSnailLayEggGoal} (attached on join by {@code CrittersEcosystemBehaviorEvents}) walks the
 *       pregnant, adult, not-sitting snail to a valid substrate and places Naturalist's
 *       {@code naturalist:snail_eggs} block, clearing the pregnancy only after a successful placement.</li>
 *   <li>Naturalist's block hatches itself (random delay 600-2400 ticks from placement, 2-6
 *       {@code naturalist:snail} babies, {@code setAge(-6000)}, added with {@code addFreshEntity}). Each
 *       hatchling joins the level as a non-disk join, so {@code LegacyCritterMigration} stamps its origin
 *       "new" and, at the end of that server tick, replaces it with a CAC snail. The conversion copies the
 *       saved tag (the {@code Age} is not stripped), so the CAC snail is a baby, and CAC's baby behaviours
 *       then apply normally. This needs {@code [migration] convertNewlyCreated}, hence {@link #isActive()}
 *       also requires it.</li>
 * </ol>
 *
 * <h3>Fallbacks</h3>
 * If the feature toggle is off, {@code convertNewlyCreated} is off, or the egg block is not in the registry,
 * this handler does nothing and never cancels: normal CAC live babies continue.
 *
 * <h3>Non-goals (v1)</h3>
 * <ul>
 *   <li><b>Ownership/variant inheritance.</b> CAC's live babies inherit the owner and the variant. The
 *       Naturalist egg block has no block entity, so a clutch cannot carry that. Hatchlings are wild and
 *       get the migration's variant (UUID hash). A tamed parent may lay, the babies are not tamed.</li>
 *   <li><b>Existing live babies</b> and already-born snails are untouched, and a snail that is bucketed or
 *       converted while pregnant loses the pregnancy with its persistent data.</li>
 *   <li>Breeding a snail with a non-CAC mob is not intercepted (both parents must be CAC snails).</li>
 * </ul>
 *
 * <p>If both parents are already pregnant when the event fires, the child is still cancelled (and the
 * stat/XP awarded) but no extra pregnancy is stored.
 */
public final class CritterSnailEggEvents {

    /** Persistent-data key marking a pregnant CAC snail. */
    public static final String PREGNANT_KEY = "bb_snail_pregnant";

    public static final ResourceLocation CAC_SNAIL = new ResourceLocation("crittersandcompanions", "snail");
    public static final ResourceLocation NATURALIST_SNAIL_EGGS = new ResourceLocation("naturalist", "snail_eggs");

    private CritterSnailEggEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CritterSnailEggEvents.class);
    }

    /** True while the egg feature should run: bridge master on, toggle on, hatch conversion on, and Naturalist's egg block exists. */
    public static boolean isActive() {
        try {
            return CrittersBridgeConfig.bridgeEnabled()
                    && CrittersBridgeConfig.ENABLE_CAC_SNAIL_EGG_LAYING.get()
                    && CrittersBridgeConfig.CONVERT_NEWLY_CREATED.get()
                    && eggBlock() != null;
        } catch (Throwable t) {
            return false; // config not loaded yet
        }
    }

    /** Naturalist's snail egg block, or null if it is not registered. */
    @Nullable
    public static Block eggBlock() {
        if (!ForgeRegistries.BLOCKS.containsKey(NATURALIST_SNAIL_EGGS)) return null;
        Block block = ForgeRegistries.BLOCKS.getValue(NATURALIST_SNAIL_EGGS);
        return block == null || block == Blocks.AIR ? null : block;
    }

    public static boolean isCacSnail(Entity entity) {
        return CAC_SNAIL.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()));
    }

    public static boolean isPregnant(Entity snail) {
        return snail.getPersistentData().getBoolean(PREGNANT_KEY);
    }

    public static void setPregnant(Entity snail, boolean pregnant) {
        if (pregnant) {
            snail.getPersistentData().putBoolean(PREGNANT_KEY, true);
        } else {
            snail.getPersistentData().remove(PREGNANT_KEY);
        }
    }

    @SubscribeEvent
    public static void onBabySpawn(BabyEntitySpawnEvent event) {
        Mob a = event.getParentA();
        Mob b = event.getParentB();
        if (!(a.level() instanceof ServerLevel level)) return;
        if (!(a instanceof Animal pa) || !(b instanceof Animal pb)) return;
        if (!isCacSnail(a) || !isCacSnail(b)) return;
        if (!isActive()) return; // normal CAC live baby

        event.setCanceled(true); // vanilla then sets both ages to 6000 and resets love, and returns
        Mob layer = !isPregnant(a) ? a : (!isPregnant(b) ? b : null);
        if (layer != null) setPregnant(layer, true);

        // Replay what the cancelled path skips (see Animal.finalizeSpawnChildFromBreeding).
        ServerPlayer cause = pa.getLoveCause() != null ? pa.getLoveCause() : pb.getLoveCause();
        if (cause != null) {
            cause.awardStat(Stats.ANIMALS_BRED);
            CriteriaTriggers.BRED_ANIMALS.trigger(cause, pa, pb, null);
        }
        level.broadcastEntityEvent(a, (byte) 18);
        if (level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)) {
            level.addFreshEntity(new ExperienceOrb(level, a.getX(), a.getY(), a.getZ(), a.getRandom().nextInt(7) + 1));
        }
    }
}
