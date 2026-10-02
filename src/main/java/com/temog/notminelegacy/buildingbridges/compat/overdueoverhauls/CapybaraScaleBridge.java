package com.temog.notminelegacy.buildingbridges.compat.overdueoverhauls;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.OverdueScaleConfig;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import org.slf4j.Logger;

import java.lang.reflect.Field;

/**
 * Capybara carrying meets Overdue Overhauls' entity scale: a capybara will not take a mob onto its back
 * if that mob LOOKS too big for it.
 *
 * <p>The capybara's own {@code canCarry} gate compares raw hitboxes, scaled by its
 * {@code mobRidingSizeRatio} config. A hitbox-scaled mob or capybara already works through that, since
 * the hitbox itself moved. What the gate cannot see is a render-only scale -- an enlarged-looking mob
 * with a normal hitbox sails through. This vetoes that boarding using visual size on both sides, the
 * same way the gate does ({@code mobSize <= capybaraSize * ratio} on width and height).
 *
 * <p>It only ever vetoes, and only when at least one of the two has a render-only scale, so with no
 * scaled entity in play the capybara's own gate decides exactly as before. A render-SHRUNK mob with a
 * large hitbox is not let on: the gate rejects it before boarding is ever attempted, and there is no
 * event to hook (use {@code /scale <n> hitbox} to shrink both and it fits natively).
 *
 * <p>No class from either mod is imported. The capybara is recognised by class name, and its ratio is
 * read reflectively from {@code CapybaraConfig.mobRidingSizeRatio}, falling back to that field's
 * shipped default if it cannot be resolved.
 */
public final class CapybaraScaleBridge {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String CAPYBARA_CLASS = "com.temog.unnamedanimalmod.common.entity.Capybara";
    private static final String CAPYBARA_CONFIG_CLASS = "com.temog.unnamedanimalmod.CapybaraConfig";
    private static final String RATIO_FIELD = "mobRidingSizeRatio";
    private static final double DEFAULT_RATIO = 0.85D;

    private static boolean ratioResolveAttempted;
    private static Field ratioField;

    private CapybaraScaleBridge() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(CapybaraScaleBridge.class);
    }

    // LOW so a veto by anything else (the capybara's own reboard cooldown, a protection mod) is final
    // before this looks at the click; receiveCanceled stays false.
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onMount(EntityMountEvent event) {
        if (!event.isMounting() || event.getLevel().isClientSide()
                || !(event.getEntityMounting() instanceof Mob rider)
                || !CAPYBARA_CLASS.equals(event.getEntityBeingMounted().getClass().getName())
                || !OverdueScaleConfig.CAPYBARA_USE_SCALE.get()) {
            return;
        }

        Entity capybara = event.getEntityBeingMounted();
        double riderRatio = OverdueScaleView.visualRatio(rider);
        double capybaraRatio = OverdueScaleView.visualRatio(capybara);
        if (riderRatio == 1.0D && capybaraRatio == 1.0D) {
            return; // nothing render-scaled in play: the capybara's own gate already decided
        }

        double ratio = mobRidingSizeRatio();
        boolean fits = OverdueScaleView.visualWidth(rider) <= OverdueScaleView.visualWidth(capybara) * ratio
                && OverdueScaleView.visualHeight(rider) <= OverdueScaleView.visualHeight(capybara) * ratio;
        if (!fits) {
            event.setCanceled(true);
        }
    }

    private static double mobRidingSizeRatio() {
        if (!ratioResolveAttempted) {
            ratioResolveAttempted = true;
            try {
                ratioField = Class.forName(CAPYBARA_CONFIG_CLASS).getField(RATIO_FIELD);
            } catch (ReflectiveOperationException | LinkageError e) {
                LOGGER.warn("[buildingbridges] capybara_uam's {} is not readable ({}); using the default {}",
                        RATIO_FIELD, e.toString(), DEFAULT_RATIO);
            }
        }
        if (ratioField != null) {
            try {
                return ratioField.getDouble(null);
            } catch (ReflectiveOperationException e) {
                return DEFAULT_RATIO;
            }
        }
        return DEFAULT_RATIO;
    }
}
