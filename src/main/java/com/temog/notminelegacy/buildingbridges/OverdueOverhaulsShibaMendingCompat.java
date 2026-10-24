package com.temog.notminelegacy.buildingbridges;

import com.blackgear.vanillabackport.common.level.entities.mob.animal.wolf.ModCrackiness;
import com.temog.notminelegacy.buildingbridges.config.ShibaArmorConfig;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.InterModComms;
import org.violetmoon.quark.content.mobs.entity.Shiba;

import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * Building Bridges' provider for Overdue Overhauls' Mending pass, delivered over InterModComms so that
 * neither mod imports the other.
 *
 * <p>The contract is OO's {@code MendingProviderHooks}: IMC method {@code mending_target_provider}
 * with a {@code (String id, BiConsumer provider)} entry, JDK and vanilla types only. The method name
 * and payload shape below are OO's own format, duplicated here as literals on purpose -- the same
 * arrangement {@code ReachMergeBridge} uses for Reach. If OO is absent the message is simply never
 * read, and {@link BuildingBridges} only sends it behind the OO, Quark and VanillaBackport gates
 * anyway. The provider is a static method reference, so it captures no player, level, server or
 * entity; per-pickup Shiba references exist only inside the callbacks it emits.
 *
 * <p>Radius: OO hands the provider the radius in force ({@code wolf_armor.mendingSearchRadius}), so
 * one knob governs every pet-armor Mending radius when OO is present, Shibas included. Building
 * Bridges' own {@code ShibaArmorConfig.SHIBA_MENDING_SEARCH_RADIUS} is fallback-only -- it governs
 * Shibas through {@link ShibaMendingFallbackHandler}, which never runs while this provider is sent.
 */
public final class OverdueOverhaulsShibaMendingCompat {

    private static final String OO_MODID = "overdueoverhauls";
    private static final String IMC_PROVIDER = "mending_target_provider";
    private static final String PROVIDER_ID = "buildingbridges:shiba_armor";

    private OverdueOverhaulsShibaMendingCompat() {}

    public static void register() {
        BiConsumer<Map.Entry<Player, Double>, BiConsumer<ItemStack, BiConsumer<Integer, Integer>>> provider =
                OverdueOverhaulsShibaMendingCompat::collectTargets;
        InterModComms.sendTo(OO_MODID, IMC_PROVIDER, () -> Map.entry(PROVIDER_ID, provider));
    }

    private static void collectTargets(Map.Entry<Player, Double> context,
                                       BiConsumer<ItemStack, BiConsumer<Integer, Integer>> targetSink) {
        if (!ShibaArmorConfig.SHIBA_ARMOR_ENABLED.get()) return;

        Player player = context.getKey();
        double radius = context.getValue();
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

            targetSink.accept(armor, (oldDamage, newDamage) ->
                    ShibaWolfArmorHandler.syncCrackLevel(
                            shiba, ModCrackiness.WOLF_ARMOR.byDamage(armor).ordinal()));
        }
    }
}
