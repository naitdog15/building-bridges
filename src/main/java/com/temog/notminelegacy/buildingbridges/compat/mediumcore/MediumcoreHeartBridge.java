package com.temog.notminelegacy.buildingbridges.compat.mediumcore;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Baubley Heart Canisters hearts under Mediumcore. Eating a heart first restores max health
 * Mediumcore took; what is left becomes temporary hearts, a separate pool that is spent before
 * normal health and is never refilled. The heart's own heal is untouched. Registered only when
 * Mediumcore is loaded; every handler also checks Mediumcore's game rule.
 */
public final class MediumcoreHeartBridge {

    @SubscribeEvent
    public void onFinishUsing(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (MediumcoreHeartRules.isRedHeart(event.getItem())) return; // its restore and heal were handled in onRedHeal, before this event
        MediumcoreHeartRules.Preview p = MediumcoreHeartRules.previewFor(player, event.getItem());
        if (p.restoredHp() > 0.0F) MediumcoreHeartRules.applyRestore(player, p.restoredHp());
        if (p.tempHp() > 0.0F) MediumcoreHeartRules.grantTemp(player, p.tempHp());
    }

    /**
     * Red heart (owner's rule): max health missing = restore one heart of it and heal only that heart (2 HP at most); max complete = heal to full. Baubley's own finishUsingItem heals the heart's full amount BEFORE Forge's Finish event, so the heal is capped here, and only
     * while the red heart is being finished (using it, no ticks left: nothing else heals at that moment). Max health first, so the heart it just
     * gave back is the one that gets filled: restore up to redHeartMaxHealthHp, then heal at most redHeartHealHp (never 4 in total).
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onRedHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isCanceled()) return;
        if (!player.isUsingItem() || player.getUseItemRemainingTicks() > 0) return;
        ItemStack used = player.getUseItem();
        if (!MediumcoreHeartRules.isRedHeart(used) || !MediumcoreHeartRules.active(player)) return;
        // the case is decided from the state BEFORE anything changes here
        float lost = MediumcoreHeartRules.lostMaxHealth(player);
        if (lost > 0.0F) {
            // max health missing: give back one heart of it and heal only that heart
            float restore = MediumcoreHeartRules.previewFor(player, used).restoredHp();
            if (restore > 0.0F) MediumcoreHeartRules.applyRestore(player, restore);
            event.setAmount(MediumcoreHeartMath.redHeal(event.getAmount(), MediumcoreHeartRules.redHealHp()));
        } else {
            // max health complete: a red heart heals to FULL (the real normal max, canister hearts included; the temporary pool is never refilled)
            event.setAmount(MediumcoreHeartMath.redFullHeal(event.getAmount(), player.getHealth(), MediumcoreHeartRules.normalMaxHealth(player)));
        }
    }

    /** Red heart with nothing to gain (no max health missing and health full): eating does not start, so the heart is not wasted. Runs on both sides (attributes and health are synced). */
    @SubscribeEvent
    public void onRedStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!MediumcoreHeartRules.isRedHeart(event.getItem()) || !MediumcoreHeartRules.active(player)) return;
        if (!MediumcoreHeartMath.redUseful(MediumcoreHeartRules.lostMaxHealth(player), player.getHealth(), MediumcoreHeartRules.normalMaxHealth(player))) event.setCanceled(true);
    }

    /** No heal (regen, food, potion, other mods) may lift health above the normal max while a pool exists. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isCanceled()) return;
        if (MediumcoreHeartRules.tempPoolHp(player) <= 0.0F) return;
        event.setAmount(MediumcoreHeartMath.healAllowed(player.getHealth(), MediumcoreHeartRules.normalMaxHealth(player), event.getAmount()));
    }

    /** The pool takes the hit first. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.isCanceled()) return;
        if (MediumcoreHeartRules.tempPoolHp(player) <= 0.0F) return;
        event.setAmount(MediumcoreHeartRules.absorbDamage(player, event.getAmount()));
    }

    private final java.util.Map<java.util.UUID, double[]> beforeDeath = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Before Mediumcore's own death handler: drop the pool and remember Mediumcore's modifier and its
     * own base. Mediumcore measures the WHOLE max-health attribute, so left alone a death would turn
     * canisters, life shards and the pool into "lost" health.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MediumcoreHeartRules.clearTemp(player);
        if (MediumcoreHeartRules.mediumcoreModeOn(player)) {
            beforeDeath.put(player.getUUID(), new double[] {MediumcoreHeartRules.persistedModifier(player), MediumcoreHeartRules.ownBase(player)});
        }
    }

    /** After Mediumcore's handler: replace its result with one computed from base + its own modifier only. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeathFinal(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        double[] before = beforeDeath.remove(player.getUUID());
        if (before != null && !event.isCanceled()) MediumcoreHeartRules.fixDeath(player, before[0], before[1]);
    }

    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) MediumcoreHeartRules.reapplyTemp(player);
    }

    /** Catches healers that set health directly instead of healing. */
    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (player.tickCount % 10 != 0) return;
        // Master switch off (config menu): temporary hearts are this bridge's own state, so drop the pool.
        if (MediumcoreHeartRules.tempPoolHp(player) > 0.0F
                && !com.temog.notminelegacy.buildingbridges.configui.BridgeFlags.isOn(
                        com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartConfig.SPEC,
                        com.temog.notminelegacy.buildingbridges.config.MediumcoreHeartConfig.ENABLED)) {
            MediumcoreHeartRules.clearTemp(player);
        }
        MediumcoreHeartRules.enforceNormalMax(player);
    }
}
