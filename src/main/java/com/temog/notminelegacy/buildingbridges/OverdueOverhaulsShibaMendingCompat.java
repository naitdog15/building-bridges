package com.temog.notminelegacy.buildingbridges;

import com.blackgear.vanillabackport.common.level.entities.wolf.ModCrackiness;
import com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig;
import com.temog.notminelegacy.overdueoverhauls.config.ArmorEnchantConfig;
import com.temog.notminelegacy.overdueoverhauls.enchant.MendingDistributor;
import com.temog.notminelegacy.overdueoverhauls.enchant.MendingTarget;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.violetmoon.quark.content.mobs.entity.Shiba;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * Classload-isolated Building Bridges provider for Overdue Overhauls' Mending pass.
 *
 * <p>{@link BuildingBridges} touches this class only behind ModList gates for OO, Quark, and
 * VanillaBackport. The registered provider is a static method reference and therefore captures no
 * player, level, server, entity, or cache; per-pickup Shiba references exist only in emitted target
 * callbacks and disappear when that distribution finishes.
 *
 * <p>Radius: this provider scans using OO's own {@code wolf_armor.mendingSearchRadius}
 * ({@link ArmorEnchantConfig#WOLF_MENDING_SEARCH_RADIUS}), NOT Building Bridges'
 * {@code ShibaArmorConfig.SHIBA_MENDING_SEARCH_RADIUS}. That BB key is fallback-only -- it governs
 * Shibas only through {@link ShibaMendingFallbackHandler}, which never runs while this provider is
 * registered. One knob for all pet-armor Mending radius when OO is present, Shibas included.
 */
public final class OverdueOverhaulsShibaMendingCompat {

    private static final String PROVIDER_ID = "buildingbridges:shiba_armor";

    private OverdueOverhaulsShibaMendingCompat() {}

    public static void register() {
        MendingDistributor.registerTargetProvider(
                PROVIDER_ID, OverdueOverhaulsShibaMendingCompat::collectTargets);
    }

    private static void collectTargets(Player player, Consumer<MendingTarget> targetSink) {
        if (!ShibaArmorConfig.SHIBA_ARMOR_ENABLED.get()) return;

        // Radius unification (boss decision): when OO is present, its wolf_armor.mendingSearchRadius
        // is the single source of truth for ALL pet-armor Mending radius, Shibas included -- BB's
        // own ShibaArmorConfig.SHIBA_MENDING_SEARCH_RADIUS is fallback-only (see that field's
        // config comment) and is deliberately not read here. This class already hard-imports OO
        // behind the ModList gate in BuildingBridges, so this adds no new coupling.
        double radius = ArmorEnchantConfig.WOLF_MENDING_SEARCH_RADIUS.get();
        if (radius <= 0.0) return;

        UUID ownerId = player.getUUID();
        for (Shiba shiba : player.level().getEntitiesOfClass(
                Shiba.class,
                player.getBoundingBox().inflate(radius),
                candidate -> candidate.isAlive()
                        && candidate.isTame()
                        && ownerId.equals(candidate.getOwnerUUID()))) {
            ItemStack armor = shiba.getItemBySlot(EquipmentSlot.CHEST);
            if (!ShibaWolfArmorHandler.isMendableArmor(armor)) continue;

            targetSink.accept(new MendingTarget(armor, (oldDamage, newDamage) ->
                    ShibaWolfArmorHandler.syncCrackLevel(
                            shiba, ModCrackiness.WOLF_ARMOR.byDamage(armor).ordinal())));
        }
    }
}
