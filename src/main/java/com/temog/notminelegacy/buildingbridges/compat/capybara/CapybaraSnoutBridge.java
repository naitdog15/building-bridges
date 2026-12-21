package com.temog.notminelegacy.buildingbridges.compat.capybara;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.toggle.CapybaraSnoutPerchToggle;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Constructor;

/**
 * Lets small mobs from other mods perch on a capybara_uam Capybara's snout. Building Bridges has no compile-time
 * dependency on capybara_uam, so the capybara's own universal goal
 * ({@code CapybaraSnoutPerchGoal(Mob, int)}) is resolved by name once; if it is missing the bridge stays off with one
 * log line. Which types may perch, and the size gate that keeps adults off, belong to capybara_uam (tag
 * {@code capybara_uam:rests_on_capybara_snout}, which this mod fills from its own data folder).
 */
public final class CapybaraSnoutBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MODID = "capybara_uam";
    private static final String GOAL_CLASS = "com.temog.unnamedanimalmod.common.entity.util.ai.CapybaraSnoutPerchGoal";

    private static boolean resolveAttempted;
    private static Constructor<?> goalCtor;

    private CapybaraSnoutBridge() {}

    private static boolean resolve() {
        if (resolveAttempted) return goalCtor != null;
        resolveAttempted = true;
        if (!ModList.get().isLoaded(MODID)) return false;
        try {
            goalCtor = Class.forName(GOAL_CLASS).getConstructor(Mob.class, int.class);
        } catch (Throwable t) {
            LOGGER.info("[BuildingBridges] capybara_uam has no snout perch goal (older build) - snout perching disabled");
            goalCtor = null;
        }
        return goalCtor != null;
    }

    /** Adds the snout perch goal to {@code mob} at {@code priority}, once. No-op when capybara_uam is absent. */
    public static void addPerchGoal(Mob mob, int priority) {
        if (!CapybaraSnoutPerchToggle.on()) return;
        if (!resolve()) return;
        if (mob.goalSelector.getAvailableGoals().stream()
                .anyMatch(g -> g.getGoal().getClass().getName().equals(GOAL_CLASS))) {
            return;
        }
        try {
            mob.goalSelector.addGoal(priority, (Goal) goalCtor.newInstance(mob, priority));
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] could not create the capybara snout perch goal - disabling it", t);
            goalCtor = null;
        }
    }
}
