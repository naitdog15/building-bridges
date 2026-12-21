package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Heat / Frost / Temperature Immunity: block a share of LSO's temperature DAMAGE. Matches damage types by id (no LSO import):
 * {@code legendarysurvivaloverhaul:hyperthermia} for heat only (fire, lava and burning are NOT matched), {@code legendarysurvivaloverhaul:hypothermia} for cold
 * (also what Building Bridges' Freezing bridge deals) and, if configured, vanilla {@code minecraft:freeze} for cold. Highest priority, so it runs before LSO's own
 * damage handling and body-damage split. A full block cancels the hit (no hurt animation); a partial one scales the amount. Server side only. The temperature,
 * LSO's effects and the overlays are untouched.
 */
public final class TinkersShieldEvents {
    private static final ResourceLocation HEAT = new ResourceLocation("legendarysurvivaloverhaul", "hyperthermia");
    private static final ResourceLocation COLD = new ResourceLocation("legendarysurvivaloverhaul", "hypothermia");
    private static final ResourceLocation FREEZE = new ResourceLocation("minecraft", "freeze");

    /** Share (0..1) of this hit that the player's gear blocks. */
    static float fraction(Player player, DamageSource source) {
        if (player == null || player.level().isClientSide() || !TinkersTemperatureConfig.on()) {
            return 0.0f;
        }
        ResourceLocation id = source.typeHolder().unwrapKey().map(ResourceKey::location).orElse(null);
        if (id == null) {
            return 0.0f;
        }
        boolean heat = HEAT.equals(id);
        boolean cold = COLD.equals(id) || (FREEZE.equals(id) && TinkersTemperatureConfig.frostBlocksFreeze());
        if (!heat && !cold) {
            return 0.0f;
        }
        TinkersGear.Gear g = TinkersGear.read(player);
        return heat
                ? TinkersTemperatureMath.shield(g.heatPieces(), g.heatHeld(), TinkersTemperatureConfig.shieldPerPiece(), TinkersTemperatureConfig.heldShield())
                : TinkersTemperatureMath.shield(g.coldPieces(), g.coldHeld(), TinkersTemperatureConfig.shieldPerPiece(), TinkersTemperatureConfig.heldShield());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof Player player && fraction(player, event.getSource()) >= 0.999f) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof Player player) {
            float f = fraction(player, event.getSource());
            if (f > 0.0f) {
                event.setAmount(TinkersTemperatureMath.afterShield(event.getAmount(), f));
            }
        }
    }
}
