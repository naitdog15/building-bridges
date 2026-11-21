package com.temog.notminelegacy.buildingbridges.compat.meteors;

import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps Oh My Meteors meteors out of the End while the Meteors compat is active. A meteor falling in the End
 * would hit the void instead of a surface, and the impact cores (with their cube) would be wasted there.
 *
 * Runtime safety net for the config ruling (spawn_dimensions without the End): it still holds for players who
 * keep an old Oh My Meteors config. OMM itself compares the dimension TYPE id of the level, so this guard uses
 * the same value (Level.dimensionTypeId()). Data-only gating: matched by registry name, no OMM classes.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MeteorsEndGuard {
    private static final Logger LOGGER = LoggerFactory.getLogger(MeteorsEndGuard.class);

    private static final ResourceLocation METEOR_PROJECTILE = new ResourceLocation("ohmymeteors", "meteor_projectile");
    private static final ResourceLocation THE_END = new ResourceLocation("minecraft", "the_end");

    private static boolean loggedFirstBlock;

    private MeteorsEndGuard() {}

    /**
     * True when a meteor joining this level would be cancelled by the guard. Dimension TYPE first (cheapest),
     * then the compat module and config. Shared with the meteor rites so a rite refuses up front in the End.
     */
    public static boolean wouldBlock(Level level) {
        return THE_END.equals(level.dimensionTypeId().location())
                && MeteorsCompatModule.isActive() && MeteorsCompatConfig.endGuardEnabled();
    }

    /**
     * LOWEST priority so any other mod that already cancelled the join is respected; we only ever add a cancel.
     * The cheap checks (client side, entity type, dimension type) run first because this event fires for every
     * entity; the config and mod list are only consulted for an actual meteor in the End.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        try {
            Level level = event.getLevel();
            if (level.isClientSide()) {
                return;
            }
            Entity entity = event.getEntity();
            if (!METEOR_PROJECTILE.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))) {
                return;
            }
            if (!wouldBlock(level)) {
                return;
            }
            event.setCanceled(true);
            int total = MeteorsStatus.endMeteorsBlocked.incrementAndGet();
            if (!loggedFirstBlock) {
                loggedFirstBlock = true;
                LOGGER.info("[BuildingBridges] Meteors compat blocked an Oh My Meteors meteor from entering the End "
                        + "(further blocks are counted, see /bb meteors status)");
            } else {
                LOGGER.debug("[BuildingBridges] Meteors compat blocked an Oh My Meteors meteor in the End (total {})", total);
            }
        } catch (RuntimeException e) {
            // Fail open: a guard problem must never stop entities from joining.
            LOGGER.warn("[BuildingBridges] Meteors End guard failed; letting the entity join", e);
        }
    }
}
