package com.temog.notminelegacy.buildingbridges.compat.quark;

import com.temog.notminelegacy.remnantstars.core.item.MagicBoomerangItem;
import com.temog.notminelegacy.buildingbridges.config.toggle.QuarkPickarangFeelToggle;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import org.violetmoon.quark.base.handler.QuarkSounds;
import org.violetmoon.quark.content.tools.config.PickarangType;
import org.violetmoon.quark.content.tools.entity.rang.AbstractPickarang;
import org.violetmoon.quark.content.tools.item.PickarangItem;
import org.violetmoon.quark.content.tools.module.PickarangModule;

/**
 * Gives Quark's Pickarang (and its Flamerang subtype — both are the same {@link PickarangItem}
 * class) the Magic Boomerang's charge-throw feel, reusing
 * {@link MagicBoomerangItem}'s now-public quality math so both weapons feel identical.
 *
 * <p>Two things Quark's own {@code PickarangItem} does that must be fully replaced rather than
 * just intercepted:
 * <ul>
 *   <li>{@code PickarangItem#use(Level, Player, InteractionHand)} throws instantly — cancelled
 *   here via {@link PlayerInteractEvent.RightClickItem} so it never runs, replaced with
 *   {@code player.startUsingItem(hand)} so {@code QuarkPickarangChargeMixin}'s SPEAR/72000-tick
 *   duration can take over (Quark's item itself never overrides {@code getUseAnimation}/
 *   {@code getUseDuration}, so without the mixin there'd be nothing to charge in the first
 *   place).</li>
 *   <li>{@code PickarangItem} never overrides {@code releaseUsing(...)} either, so the default
 *   {@code Item.releaseUsing} (a no-op) would run when the charge ends — meaning the pickarang
 *   would just vanish from the "in use" state without ever throwing. Cancelled here via
 *   {@link LivingEntityUseItemEvent.Stop} and replaced with a line-for-line reimplementation of
 *   Quark's own {@code use()} throw logic (entity spawn, Efficiency-scaled sound, advancement
 *   trigger, cooldown, stat award), with velocity and inaccuracy additionally scaled by the
 *   boomerang's charge-quality math. Durability is untouched — pickarangs keep only Quark's own
 *   per-hit/per-mine cost, never the boomerang's throw cost.</li>
 * </ul>
 *
 * <p>Quark's numeric cooldown (including its Efficiency reduction) is preserved exactly; it is
 * enforced upstream in {@code ServerPlayerGameMode.useItem()} before either of these events fire,
 * so no extra plumbing is needed here beyond re-applying the same cooldown Quark itself would
 * have applied.
 */
public final class QuarkPickarangChargeEvents {

    private QuarkPickarangChargeEvents() {}

    /**
     * "Well-charged" cutoff for {@link QuarkPickarangFlightEvents}' subtler flight-curve
     * constant, handed across as a plain boolean so the flight tracker stays agnostic of what
     * "quality" even means. Reuses the same 0.85 cutoff {@code MagicBoomerangItem}'s own
     * (private) {@code calculateDurabilityUse} already treats as the edge of the perfect zone,
     * rather than reproducing {@code EntityMagicBoomerang}'s constructor check verbatim — that
     * check compares its *speedMultiplier* to [0.95, 1.05], but {@code calculateSpeedMultiplier}
     * never actually returns above 0.9 for any non-overthrow quality, so that flag is
     * effectively dead code on the boomerang itself and not worth replicating a no-op. Quality
     * is otherwise already a clean 0.0-1.0 scale (negative for overthrows), so comparing it
     * directly is the simpler and actually-functional equivalent.
     */
    private static final float WELL_CHARGED_QUALITY_THRESHOLD = 0.85f;

    /**
     * Scales the boomerang's {@code accuracyDeviation} into an inaccuracy value that produces a
     * comparable <em>visible spread</em> out of {@link AbstractPickarang#shoot(double, double,
     * double, float, float)}, whose jitter model is a different shape and a different raw scale
     * than vanilla {@code Projectile#shoot} (which the boomerang itself goes through via
     * {@code shootFromRotation}). Passing {@code accuracyDeviation} straight through — the
     * previous behaviour — fed a raw ~0-3 value into a jitter term roughly an order of magnitude
     * weaker than the one it was tuned against, so even a full overthrow barely nudged the aim.
     *
     * <p>Boomerang path (confirmed against {@code MagicBoomerangItem.releaseUsing} and vanilla's
     * {@code Projectile.shoot}/{@code RandomSource.triangle} as they exist in this codebase right
     * now, not assumed): {@code releaseUsing} converts quality to {@code accuracyDeviation}, then
     * to {@code accuracyDeviation * 15.0f} before handing it to vanilla's
     * {@code shoot(x, y, z, velocity, inaccuracy)}. That method jitters each axis by
     * {@code random.triangle(0.0, 0.0172275 * inaccuracy)}, and {@code RandomSource.triangle(mode,
     * dev)} is {@code mode + dev * (nextDouble() - nextDouble())} — NOT the 4-term
     * "(nextFloat()-nextFloat()+nextFloat()-nextFloat())*0.5" shape sometimes quoted for this
     * distribution. {@code (nextDouble() - nextDouble())} is the difference of two independent
     * Uniform(0,1) samples (each variance 1/12), so its variance is 1/12 + 1/12 = 1/6, i.e.
     * RMS = sqrt(1/6) ~= 0.40825. So for a given {@code accuracyDeviation}, the boomerang's
     * per-axis jitter RMS = 0.0172275 * 15.0 * sqrt(1/6) * accuracyDeviation
     * ~= 0.10550 * accuracyDeviation.
     *
     * <p>Pickarang path: {@code AbstractPickarang#shoot} jitters each axis by
     * {@code random.nextGaussian() * 0.0075 * inaccuracy} — a unit-RMS gaussian scaled by 0.0075,
     * so per-axis jitter RMS = 0.0075 * inaccuracy.
     *
     * <p>Equating the two RMS values and solving for the pickarang's {@code inaccuracy} in terms
     * of {@code accuracyDeviation} gives this constant:
     * {@code inaccuracy = accuracyDeviation * (15.0 * 0.0172275 * sqrt(1/6)) / 0.0075
     * ~= accuracyDeviation * 14.066}.
     */
    private static final float INACCURACY_SCALE =
            (15.0f * 0.0172275f * (float) Math.sqrt(1.0 / 6.0)) / 0.0075f;

    public static void register() {
        MinecraftForge.EVENT_BUS.register(QuarkPickarangChargeEvents.class);
    }

    /**
     * Pre-empts Quark's instant throw. Fires on both logical sides (matching how {@code use()}
     * itself would have run on both sides), for either hand.
     */
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        // Master switch off: leave Quark's own instant throw untouched.
        if (!QuarkPickarangFeelToggle.onShared()) return;
        ItemStack stack = event.getItemStack();
        if (!(stack.getItem() instanceof PickarangItem)) return;

        event.setCanceled(true);
        event.getEntity().startUsingItem(event.getHand());
    }

    /**
     * Replaces Quark's (nonexistent) release behaviour with a full reimplementation of its
     * {@code use()} throw logic, scaled by charge quality. Fires on both logical sides — only the
     * entity spawn / advancement trigger are gated to the server, exactly like Quark's own
     * {@code use()} gated those same steps behind {@code !worldIn.isClientSide}.
     */
    @SubscribeEvent
    public static void onStopUsingItem(LivingEntityUseItemEvent.Stop event) {
        if (!QuarkPickarangFeelToggle.onShared()) return;
        if (!(event.getEntity() instanceof Player player)) return;

        ItemStack stack = event.getItem();
        if (!(stack.getItem() instanceof PickarangItem pickarangItem)) return;

        event.setCanceled(true);

        Level level = player.level();
        InteractionHand hand = player.getUsedItemHand();
        PickarangType<?> type = pickarangItem.type;

        // Charge quality: identical math to the Magic Boomerang, identical thresholds across
        // every PickarangType (no per-tier tuning per the design brief).
        int chargeTicks = stack.getUseDuration() - event.getDuration();
        float quality = MagicBoomerangItem.calculateThrowQuality(chargeTicks);
        float speedMultiplier = MagicBoomerangItem.calculateSpeedMultiplier(quality);
        float accuracyDeviation = MagicBoomerangItem.calculateAccuracyDeviation(quality);

        int eff = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_EFFICIENCY, stack);

        // --- Everything below mirrors Quark's PickarangItem#use() line for line. ---

        player.setItemInHand(hand, ItemStack.EMPTY);

        Vec3 pos = player.position();
        level.playSound(null, pos.x, pos.y, pos.z, QuarkSounds.ENTITY_PICKARANG_THROW, SoundSource.NEUTRAL,
                0.5F + eff * 0.14F, 0.4F / (level.random.nextFloat() * 0.4F + 0.8F));

        if (!level.isClientSide) {
            Inventory inventory = player.getInventory();
            int slot = hand == InteractionHand.OFF_HAND ? inventory.getContainerSize() - 1 : inventory.selected;

            AbstractPickarang<?> entity = type.makePickarang(level, player);
            entity.setThrowData(slot, stack);

            // Quark's own Efficiency term (1.5F + eff * 0.325F) kept as the base velocity, then
            // scaled by charge quality — quick taps throw short/weak, perfect charges throw at
            // Quark's normal speed, overthrows fly fast but wild. Inaccuracy is scaled by
            // INACCURACY_SCALE (derivation in its javadoc) before reaching AbstractPickarang's
            // own shoot() jitter term, so the same accuracyDeviation produces the same *visible*
            // spread on both weapons despite their differently-scaled/shaped jitter models —
            // passing accuracyDeviation straight through left overthrows essentially unnoticeable.
            float velocity = (1.5F + eff * 0.325F) * speedMultiplier;
            float pickarangInaccuracy = accuracyDeviation * INACCURACY_SCALE;
            entity.shoot(player, player.getXRot(), player.getYRot(), 0.0F, velocity, pickarangInaccuracy);
            entity.setOwner(player);

            // Seed QuarkPickarangFlightEvents' per-entity flight state with this throw's charge
            // quality before the entity ever joins the level, so its very first tracked tick
            // already has real float-strength/curve state instead of the tracker's unseeded
            // fallback. Mirrors EntityMagicBoomerang's own constructor math line for line:
            // initial float strength = min(1.5, speedMultiplier * 1.2), curve direction = look
            // vector crossed with world-up, floor-aim = pitch > 45 degrees down — so both
            // weapons share an identical flight feel, not just an identical charge-throw feel.
            float initialFloatStrength = Math.min(1.5f, speedMultiplier * 1.2f);
            Vec3 look = player.getLookAngle();
            Vec3 curve = look.cross(new Vec3(0, 1, 0));
            Vec3 curveDir = curve.lengthSqr() > 1.0E-6 ? curve.normalize() : Vec3.ZERO;
            boolean wellCharged = quality >= WELL_CHARGED_QUALITY_THRESHOLD;
            boolean aimedAtFloor = player.getXRot() > 45.0f;
            QuarkPickarangFlightEvents.seedThrow(entity.getId(), initialFloatStrength, curveDir, wellCharged, aimedAtFloor);

            level.addFreshEntity(entity);

            if (player instanceof ServerPlayer sp) {
                PickarangModule.throwPickarangTrigger.trigger(sp);
            }
        }

        if (!player.getAbilities().instabuild && type.cooldown > 0) {
            int cooldown = type.cooldown - eff;
            if (cooldown > 0) {
                player.getCooldowns().addCooldown(pickarangItem, cooldown);
            }
        }

        player.awardStat(Stats.ITEM_USED.get(pickarangItem));
    }
}
