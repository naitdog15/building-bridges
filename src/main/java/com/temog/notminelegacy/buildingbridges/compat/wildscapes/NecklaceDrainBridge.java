package com.temog.notminelegacy.buildingbridges.compat.wildscapes;

import com.temog.notminelegacy.buildingbridges.config.NecklaceDrainConfig;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Escalating durability drain for Wildscapes' Illusionist Necklace (see {@link NecklaceDrainState} for the rules).
 *
 * <p>Mirrors Wildscapes' own test for "active": sneaking with a necklace that is not yet down to max-1 durability in
 * either hand. The extra durability comes off the same stack Wildscapes drains (main hand first, else off hand), through
 * {@code hurtAndBreak}, and is clamped so the necklace is never left below max-1: it stops working instead of breaking.
 * The streak lives in the player's persistent data under {@link #KEY} (Forge does not carry it across a death).
 *
 * <p>No Wildscapes class is referenced: the necklace is found by registry id, so this class is safe to load without
 * Wildscapes. It is registered by BuildingBridges only when Wildscapes is present.
 */
public final class NecklaceDrainBridge {

    public static final ResourceLocation NECKLACE_ID = new ResourceLocation("wildscapes", "illusionist_necklace");
    public static final String KEY = "buildingbridges_necklace";

    private static final String ACTIVE = "active";
    private static final String STREAK_SECONDS = "seconds";
    private static final String SECOND_TICKS = "ticks";
    private static final String IDLE_TICKS = "idle";

    /** Resolved lazily, once the registry is filled; AIR when the item does not exist. */
    private Item necklace;

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        tick(player);
    }

    /** One server tick for one player. Returns the extra durability actually taken from the necklace (for the self-test). */
    public int tick(ServerPlayer player) {
        CompoundTag data = player.getPersistentData();
        boolean hasState = data.contains(KEY, Tag.TAG_COMPOUND);
        // the common case: not sneaking and nothing remembered
        if (!hasState && !player.isShiftKeyDown()) return 0;
        if (player.isSpectator() || player.getAbilities().instabuild) return 0;
        if (!NecklaceDrainConfig.ENABLED.get()) {
            if (hasState) data.remove(KEY);
            return 0;
        }
        Item item = necklace();
        if (item == Items.AIR) return 0;

        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        boolean mainOk = usable(main, item);
        boolean offOk = usable(off, item);
        boolean activeNow = player.isShiftKeyDown() && (mainOk || offOk);
        if (!hasState && !activeNow) return 0;

        CompoundTag tag = hasState ? data.getCompound(KEY) : new CompoundTag();
        NecklaceDrainState state = read(tag);
        int want = state.tick(activeNow, params());
        int taken = 0;
        if (want > 0) {
            // the stack and slot Wildscapes drains: main hand when it is usable, otherwise the off hand
            EquipmentSlot slot = mainOk ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            taken = drain(player, mainOk ? main : off, slot, want);
        }
        if (state.isEmpty()) {
            if (hasState) data.remove(KEY);
        } else {
            write(state, tag);
            if (!hasState) data.put(KEY, tag);
        }
        return taken;
    }

    /** Wildscapes' own test: this is the necklace and it has not yet reached max-1 damage. */
    static boolean usable(ItemStack stack, Item necklace) {
        return stack.is(necklace) && stack.getDamageValue() < stack.getMaxDamage() - 1;
    }

    private static int drain(ServerPlayer player, ItemStack stack, EquipmentSlot slot, int want) {
        int amount = NecklaceDrainState.clampDrain(want, stack.getDamageValue(), stack.getMaxDamage());
        if (amount <= 0) return 0;
        int before = stack.getDamageValue();
        stack.hurtAndBreak(amount, player, p -> p.broadcastBreakEvent(slot));
        return Math.max(0, stack.getDamageValue() - before);
    }

    private Item necklace() {
        if (necklace == null) {
            necklace = ForgeRegistries.ITEMS.containsKey(NECKLACE_ID) ? ForgeRegistries.ITEMS.getValue(NECKLACE_ID) : Items.AIR;
        }
        return necklace;
    }

    static NecklaceDrainState.Params params() {
        return new NecklaceDrainState.Params(NecklaceDrainConfig.ACTIVATION_COST.get(), NecklaceDrainConfig.BASE_DRAIN_PER_SECOND.get(),
                NecklaceDrainConfig.STEP_SECONDS.get(), NecklaceDrainConfig.MAX_DRAIN_PER_SECOND.get(),
                NecklaceDrainConfig.RESET_AFTER_SECONDS.get());
    }

    static NecklaceDrainState read(CompoundTag tag) {
        NecklaceDrainState s = new NecklaceDrainState();
        s.active = tag.getBoolean(ACTIVE);
        s.streakSeconds = Math.max(0, tag.getInt(STREAK_SECONDS));
        s.secondTicks = Math.max(0, Math.min(NecklaceDrainState.TICKS_PER_SECOND - 1, tag.getInt(SECOND_TICKS)));
        s.idleTicks = Math.max(0, tag.getInt(IDLE_TICKS));
        return s;
    }

    static void write(NecklaceDrainState s, CompoundTag tag) {
        tag.putBoolean(ACTIVE, s.active);
        tag.putInt(STREAK_SECONDS, s.streakSeconds);
        tag.putInt(SECOND_TICKS, s.secondTicks);
        tag.putInt(IDLE_TICKS, s.idleTicks);
    }
}
