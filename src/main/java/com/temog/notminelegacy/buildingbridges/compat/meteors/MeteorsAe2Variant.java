package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides, once per falling Oh My Meteors meteor, whether it becomes an AE2 meteor.
 *
 * The result is stored on the entity (see {@link MeteorsAe2Marker}) so it survives reloads and is never
 * rerolled. Every early exit is silent and fails open: the meteor then stays a plain Oh My Meteors meteor.
 * A failed roll writes nothing at all, so another variant add-on can still claim the meteor.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsAe2Variant {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsAe2Variant.class);

    private static boolean loggedFirstRoll;

    private MeteorsAe2Variant() {}

    /** Master gate used by every part of the variant: compat active and the variant switch on. */
    public static boolean active() {
        return MeteorsCompatModule.isActive() && MeteorsCompatConfig.ae2VariantEnabled();
    }

    /**
     * LOW priority so the trail tracker (LOWEST) sees the marker, and so an add-on rolling at NORMAL claims first.
     * The event fires for every entity, so the cheap vanilla checks come first.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        try {
            Level level = event.getLevel();
            if (level.isClientSide()) {
                return;
            }
            Entity entity = event.getEntity();
            if (!MeteorsAe2Marker.isOmmMeteor(entity)) {
                return;
            }
            // Another variant already claimed it (any value), or BB already decided: never reroll, never overwrite.
            if (MeteorsAe2Marker.hasClaim(entity) || MeteorsAe2Marker.hasRoll(entity)) {
                return;
            }
            // A meteor loaded from disk with no marker predates this feature or lost the roll: leave it normal.
            if (event.loadedFromDisk()) {
                return;
            }
            if (!active()) {
                return;
            }
            ResourceLocation dimension = level.dimension().location();
            if (!MeteorsCompatConfig.ae2VariantAllowedDimensions().contains(dimension)) {
                return;
            }
            double chance = MeteorsCompatConfig.ae2VariantChancePercent();
            if (chance <= 0.0) {
                return;
            }
            // Scatter children never roll. isScatter answers TRUE when unknown, so an unreadable meteor is skipped.
            if (MeteorsOmmReflection.isScatter(entity)) {
                return;
            }
            int size = MeteorsOmmReflection.getSize(entity);
            if (size < MeteorsCompatConfig.ae2VariantMinSize() || size > MeteorsCompatConfig.ae2VariantMaxSize()) {
                return;
            }
            RandomSource random = level.getRandom();
            if (!rollIsAe2(random, chance)) {
                return; // failed roll: write nothing
            }
            long seed = random.nextLong();
            MeteorsAe2Marker.write(entity, MeteorsAe2Marker.ROLL_AE2, seed);
            MeteorsStatus.ae2VariantsRolled.incrementAndGet();
            if (!loggedFirstRoll) {
                loggedFirstRoll = true;
                LOGGER.info("[BuildingBridges] Meteors compat rolled the first AE2 meteor (size {}, seed {}); "
                        + "further rolls are counted, see /bb meteors status", size, seed);
            } else {
                LOGGER.debug("[BuildingBridges] Meteors compat rolled an AE2 meteor (size {}, seed {})", size, seed);
            }
        } catch (Throwable t) {
            // Fail open: a roll problem must never stop entities from joining.
            LOGGER.warn("[BuildingBridges] AE2 meteor roll failed; leaving the meteor normal", t);
        }
    }

    private static boolean rollIsAe2(RandomSource random, double percent) {
        return random.nextDouble() * 100.0 < percent;
    }
}
