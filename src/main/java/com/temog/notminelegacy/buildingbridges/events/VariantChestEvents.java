package com.temog.notminelegacy.buildingbridges.events;

import com.temog.notminelegacy.buildingbridges.compat.chestvariants.CapybaraChestBridge;
import com.temog.notminelegacy.buildingbridges.compat.chestvariants.ChestVariantBridge;
import com.temog.notminelegacy.buildingbridges.config.toggle.ChestVariantsToggle;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import com.temog.notminelegacy.compat.DonkeyChestBridge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.LogicalSide;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Server-side logic of the variant mounted-chest bridge. Building Bridges bridges
 * external variant-chest mods (Quark, Ascended Quark, Twilight Forest) onto their
 * render targets — it does not depend on, or get called by, OverdueOverhauls
 * (donkey/mule chest management: equip-less container swap, shears-removal, ender
 * chest / shulker box) or the capybara_uam workspace. Everything here is BB
 * independently watching the same public interaction event / native entity data
 * those own and re-deriving state from it — never a direct call in either
 * direction.
 *
 * Donkeys/mules: the equip itself is Quark's (VariantChestsModule cancels the
 * interaction, consumes the item and stores the original stack in the horse's
 * persistent NBT under {@code Quark:DonkChest} — Quark's own external format, read
 * from {@link DonkeyChestBridge} (shared via NML) the same way OverdueOverhauls'
 * DonkeyChestHandler does, so neither module needs to reference the other's class
 * for it; it also restores the correct drop on death). Persistent NBT is never
 * synced, so this class watches
 * the same interaction at LOWEST priority (receiveCanceled — Quark cancels on
 * success, OO's DonkeyChestHandler may also cancel it for shears/swap) and
 * re-resolves + pushes the current state to tracking clients on every such
 * interaction, plus a catch-up sync whenever a player starts tracking a chested
 * donkey/mule. This makes BB's sync fully self-sufficient: it reacts to whatever
 * Quark or OO left in the NBT, without either of them needing to call into BB.
 *
 * Capybaras (capybara_uam): Building Bridges owns the whole chain — equip/upgrade
 * via {@link CapybaraChestBridge} reflection, storage in persistent NBT
 * ({@code BB_VariantChestItem}), client sync, death-drop swap (vanilla chest →
 * variant item) and shears-removal drop swap. Mixing a variant chest with a
 * vanilla chest in a double pair clears the stored variant: the pair renders as
 * vanilla and drops vanilla chests (documented limitation).
 */
public final class VariantChestEvents {

    /** BB persistent-NBT key on capybaras: the variant chest item id as a string. */
    public static final String CAPY_VARIANT_KEY = "BB_VariantChestItem";

    /** Pending shears-removal drop swaps, keyed by capybara entity id. */
    private static final Map<Integer, PendingDropSwap> PENDING_DROP_SWAPS = new HashMap<>();

    private static final class PendingDropSwap {
        final ResourceLocation itemId;
        final long gameTime;
        final ResourceKey<Level> dimension;
        final Vec3 pos;
        int remaining;

        PendingDropSwap(ResourceLocation itemId, long gameTime, ResourceKey<Level> dimension, Vec3 pos, int remaining) {
            this.itemId = itemId;
            this.gameTime = gameTime;
            this.dimension = dimension;
            this.pos = pos;
            this.remaining = remaining;
        }
    }

    private VariantChestEvents() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(VariantChestEvents.class);
    }

    // ------------------------------------------------------------------
    // Donkey / mule — piggyback on Quark's DonkChest equip
    // ------------------------------------------------------------------

    /** Last variant key sent per donkey/mule entity id — avoids redundant packets. */
    private static final Map<Integer, String> LAST_SENT_DONK_KEY = new HashMap<>();

    /**
     * Runs after every other handler on the exact same interact event OverdueOverhauls'
     * DonkeyChestHandler uses for equip/shears/swap (Quark's own equip handler is on
     * this event too, hence receiveCanceled) — this is BB's ONLY hook into donkey
     * chest state, deliberately independent of OverdueOverhauls: BB never calls into
     * OO and OO never calls into BB, so this listener re-derives the current state
     * itself from Quark's own {@code Quark:DonkChest} NBT key every time, rather than
     * being told when to resync. Sends the supported variant key, or an explicit ""
     * clear when the chest is gone / not a supported variant — covers fresh Quark
     * equips, OO shears-removal, and OO's chest-swap alike, all without OO knowing BB
     * exists.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onChestedHorseInteract(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!ChestVariantsToggle.on()) return;
        if (event.getSide() != LogicalSide.SERVER) return;
        if (!(event.getTarget() instanceof AbstractChestedHorse horse) || !isRenderableChestedHorse(horse)) return;
        syncChestedHorse(horse);
    }

    private static boolean isRenderableChestedHorse(AbstractChestedHorse horse) {
        // Only donkey/mule have the overlay layer; llamas/modded chested horses use
        // different chest geometry and are out of scope (vanilla visual fallback).
        return horse.getType() == EntityType.DONKEY || horse.getType() == EntityType.MULE;
    }

    /**
     * Resolves and sends the donkey/mule's current variant overlay state — the
     * variant key when a supported chest is equipped, or a clear ("") otherwise —
     * but only when it differs from the last value sent for this entity.
     */
    private static void syncChestedHorse(AbstractChestedHorse horse) {
        ResourceLocation id = horse.hasChest() ? readDonkChestItemId(horse) : null;
        String key = ChestVariantBridge.isSupported(id) ? id.toString() : "";
        if (key.equals(LAST_SENT_DONK_KEY.get(horse.getId()))) return;
        LAST_SENT_DONK_KEY.put(horse.getId(), key);
        BuildingBridgesNetwork.sendVariantToTracking(horse, key);
    }

    @Nullable
    private static ResourceLocation readDonkChestItemId(AbstractChestedHorse horse) {
        CompoundTag stackTag = horse.getPersistentData().getCompound(DonkeyChestBridge.QUARK_DONK_CHEST_KEY);
        if (stackTag.isEmpty()) return null;
        String id = stackTag.getString("id");
        return id.isEmpty() ? null : ResourceLocation.tryParse(id);
    }

    // ------------------------------------------------------------------
    // Capybara — full equip/storage chain
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onCapybaraInteract(PlayerInteractEvent.EntityInteract event) {
        // Not gated on the master switch here: shear/swap cleanup must keep running while off so no
        // stale variant key survives. Only new variant equips are gated (below).
        Entity target = event.getTarget();
        if (!CapybaraChestBridge.isCapybara(target)) return;
        LivingEntity capybara = (LivingEntity) target;
        Player player = event.getEntity();
        ItemStack held = event.getItemStack();
        boolean serverSide = event.getSide() == LogicalSide.SERVER;

        // Mirror Capybara.mobInteract gating: container interactions only happen on
        // tamed adults, and crouching routes to open-menu/mount instead.
        if (player.isCrouching()) return;
        if (!(capybara instanceof TamableAnimal tamable) || !tamable.isTame() || capybara.isBaby()) return;

        // Shears: the native handler is about to drop the container + contents.
        // Arm a same-tick drop swap so the spawned vanilla chests become the variant.
        // A capybara without a chest container is untouched → generic behaviour.
        if (held.is(Items.SHEARS)) {
            if (serverSide && CapybaraChestBridge.getContainerType(capybara) == CapybaraChestBridge.CONTAINER_CHEST) {
                armDropSwapAndClear(capybara);
            }
            return;
        }

        // Ender chest / shulker box over an equipped chest pair: the native
        // (capybara_uam) cross-category swap drops vanilla chests — arm the same
        // drop swap so the variant item(s) drop and no stale key survives.
        if (held.is(Items.ENDER_CHEST) || isShulkerBox(held)) {
            if (serverSide && !capybara.isVehicle()
                    && CapybaraChestBridge.getContainerType(capybara) == CapybaraChestBridge.CONTAINER_CHEST) {
                armDropSwapAndClear(capybara);
            }
            return; // the native swap performs the actual exchange
        }

        // Vanilla chest: native handles fresh equips and vanilla→vanilla double
        // upgrades. On a variant SINGLE chest, a vanilla chest swaps the shell
        // (cargo preserved) instead of forming a mixed double.
        if (held.is(Items.CHEST)) {
            if (serverSide && !capybara.isVehicle()
                    && CapybaraChestBridge.getContainerType(capybara) == CapybaraChestBridge.CONTAINER_CHEST
                    && CapybaraChestBridge.getChestCount(capybara) == 1
                    && !capybara.getPersistentData().getString(CAPY_VARIANT_KEY).isEmpty()) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
                dropStoredShell(capybara, 1);
                clearVariant(capybara);
                consumeAndSound(player, held, capybara);
            }
            return; // otherwise the native equip/upgrade handles the vanilla chest
        }

        if (!ChestVariantsToggle.on()) return; // master switch: no new variant equips while off
        ChestVariantBridge.Entry entry = ChestVariantBridge.entryFor(held);
        if (entry == null || capybara.isVehicle()) return;

        int containerType = CapybaraChestBridge.getContainerType(capybara);
        if (containerType == CapybaraChestBridge.CONTAINER_NONE) {
            // Equip a variant single chest (native equipContainer only accepts
            // minecraft:chest, so BB performs the whole equip and cancels).
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            if (serverSide && CapybaraChestBridge.equipChest(capybara, 1)) {
                consumeAndSound(player, held, capybara);
                capybara.getPersistentData().putString(CAPY_VARIANT_KEY, entry.itemId().toString());
                BuildingBridgesNetwork.sendVariantToTracking(capybara, entry.itemId().toString());
            }
        } else if (containerType == CapybaraChestBridge.CONTAINER_CHEST
                && CapybaraChestBridge.getChestCount(capybara) == 1) {
            // Same variant again → double-chest upgrade. Any DIFFERENT shell
            // (other variant, or a vanilla shell) → shell swap, cargo preserved.
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            if (!serverSide) return;
            String stored = capybara.getPersistentData().getString(CAPY_VARIANT_KEY);
            if (stored.equals(entry.itemId().toString())) {
                if (CapybaraChestBridge.equipChest(capybara, 2)) {
                    consumeAndSound(player, held, capybara);
                }
            } else {
                dropStoredShell(capybara, 1);
                capybara.getPersistentData().putString(CAPY_VARIANT_KEY, entry.itemId().toString());
                BuildingBridgesNetwork.sendVariantToTracking(capybara, entry.itemId().toString());
                consumeAndSound(player, held, capybara);
            }
        } else if (containerType == CapybaraChestBridge.CONTAINER_ENDER_CHEST
                || containerType == CapybaraChestBridge.CONTAINER_SHULKER_BOX) {
            // Variant chest over an ender chest / shulker box: full swap — drop the
            // old container (+ contents) via the native helper, then equip fresh.
            // No-ops on older capybara_uam builds lacking dropAndClearContainer().
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            if (serverSide
                    && CapybaraChestBridge.dropAndClearContainer(capybara)
                    && CapybaraChestBridge.equipChest(capybara, 1)) {
                consumeAndSound(player, held, capybara);
                capybara.getPersistentData().putString(CAPY_VARIANT_KEY, entry.itemId().toString());
                BuildingBridgesNetwork.sendVariantToTracking(capybara, entry.itemId().toString());
            }
        }
        // Double chests (count 2) are left alone — shear the pair off first (a swap
        // would exchange one held item for two dropped shells).
    }

    /** Vanilla shulker box block item check (any color). */
    private static boolean isShulkerBox(ItemStack stack) {
        return stack.getItem() instanceof BlockItem blockItem
                && blockItem.getBlock() instanceof ShulkerBoxBlock;
    }

    /**
     * Before native code drops the equipped chests as vanilla items (shears or
     * cross-category swap): register a same-tick drop swap for the stored variant
     * and clear the key + client overlay.
     */
    private static void armDropSwapAndClear(LivingEntity capybara) {
        String stored = capybara.getPersistentData().getString(CAPY_VARIANT_KEY);
        if (stored.isEmpty()) return;
        ResourceLocation id = ResourceLocation.tryParse(stored);
        if (id != null && ForgeRegistries.ITEMS.containsKey(id)) {
            PENDING_DROP_SWAPS.put(capybara.getId(), new PendingDropSwap(
                    id, capybara.level().getGameTime(), capybara.level().dimension(),
                    capybara.position(), Math.max(1, CapybaraChestBridge.getChestCount(capybara))));
        }
        clearVariant(capybara);
    }

    /**
     * Drops the currently stored shell item (the variant, or a vanilla chest when
     * no key is stored / the variant's mod is gone) without touching the container
     * state — used by shell-only swaps where the cargo stays aboard.
     */
    private static void dropStoredShell(LivingEntity capybara, int count) {
        String stored = capybara.getPersistentData().getString(CAPY_VARIANT_KEY);
        ResourceLocation id = stored.isEmpty() ? null : ResourceLocation.tryParse(stored);
        Item item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        if (item == null || item == Items.AIR) item = Items.CHEST;
        capybara.spawnAtLocation(new ItemStack(item, count));
    }

    private static void consumeAndSound(Player player, ItemStack held, LivingEntity capybara) {
        if (!player.getAbilities().instabuild) held.shrink(1);
        // Same sound the native Capybara.equipContainer plays.
        capybara.playSound(SoundEvents.ARMOR_EQUIP_LEATHER, 1.0f, 1.0f);
    }

    private static void clearVariant(LivingEntity capybara) {
        if (capybara.getPersistentData().contains(CAPY_VARIANT_KEY)) {
            capybara.getPersistentData().remove(CAPY_VARIANT_KEY);
            BuildingBridgesNetwork.sendVariantToTracking(capybara, "");
        }
    }

    // ------------------------------------------------------------------
    // Sync + drop handling
    // ------------------------------------------------------------------

    /** Catch-up sync when a player starts tracking an entity with a stored variant. */
    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!ChestVariantsToggle.on()) return;
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Entity target = event.getTarget();
        String key = null;
        if (target instanceof AbstractChestedHorse horse && isRenderableChestedHorse(horse) && horse.hasChest()) {
            ResourceLocation id = readDonkChestItemId(horse);
            if (ChestVariantBridge.isSupported(id)) key = id.toString();
        } else if (CapybaraChestBridge.isCapybara(target)) {
            String stored = target.getPersistentData().getString(CAPY_VARIANT_KEY);
            if (ChestVariantBridge.byKey(stored) != null) key = stored;
        }
        if (key != null) {
            BuildingBridgesNetwork.sendVariantToPlayer(player, target.getId(), key);
        }
    }

    /**
     * Capybara death: the native dropEquipment spawns vanilla chests (captured into
     * LivingDropsEvent). Swap up to chestCount of them back into the stored variant
     * item. If the variant's source mod is gone the id resolves to nothing and the
     * vanilla chests drop unchanged. (Donkey/mule death is Quark's own drop swap.)
     */
    @SubscribeEvent
    public static void onCapybaraDrops(LivingDropsEvent event) {
        LivingEntity dead = event.getEntity();
        if (!CapybaraChestBridge.isCapybara(dead)) return;
        String stored = dead.getPersistentData().getString(CAPY_VARIANT_KEY);
        if (stored.isEmpty()) return;
        ResourceLocation id = ResourceLocation.tryParse(stored);
        Item variantItem = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        if (variantItem == null || variantItem == Items.AIR) return;

        // Container chests are dropped before inventory contents, so iterating in
        // order converts the equipped chests first, never stored cargo beyond count.
        int remaining = Math.max(1, CapybaraChestBridge.getChestCount(dead));
        for (ItemEntity drop : event.getDrops()) {
            if (remaining <= 0) break;
            ItemStack stack = drop.getItem();
            if (stack.is(Items.CHEST) && stack.getCount() <= remaining) {
                drop.setItem(new ItemStack(variantItem, stack.getCount()));
                remaining -= stack.getCount();
            }
        }
    }

    /**
     * Shears removal: the native removeContainer spawns vanilla chest ItemEntities
     * directly (no capture window), synchronously within the interaction. The
     * pending marker armed in {@link #onCapybaraInteract} converts them here.
     *
     * <p>Matching requires {@link CapybaraChestBridge#CONTAINER_SHELL_MARKER} on the
     * stack, not just {@code Items.CHEST} — Capybara.dropShell() stamps that marker
     * on genuine shell drops only, so a player who happens to have vanilla chests
     * stored as cargo inside the equipped container can never have that cargo
     * mistaken for the shell, regardless of which drops in which order.
     */
    @SubscribeEvent
    public static void onItemJoinLevel(EntityJoinLevelEvent event) {
        if (PENDING_DROP_SWAPS.isEmpty() || event.getLevel().isClientSide()) return;
        if (!(event.getEntity() instanceof ItemEntity itemEntity)) return;
        ItemStack stack = itemEntity.getItem();
        if (!stack.is(Items.CHEST) || !stack.hasTag()
                || !stack.getTag().getBoolean(CapybaraChestBridge.CONTAINER_SHELL_MARKER)) return;

        long now = event.getLevel().getGameTime();
        Iterator<Map.Entry<Integer, PendingDropSwap>> it = PENDING_DROP_SWAPS.entrySet().iterator();
        while (it.hasNext()) {
            PendingDropSwap pending = it.next().getValue();
            if (pending.gameTime != now) {
                it.remove(); // stale marker from an earlier tick
                continue;
            }
            if (!event.getLevel().dimension().equals(pending.dimension)
                    || itemEntity.position().distanceToSqr(pending.pos) > 16.0) {
                continue;
            }
            Item variantItem = ForgeRegistries.ITEMS.getValue(pending.itemId);
            if (variantItem != null && variantItem != Items.AIR) {
                itemEntity.setItem(new ItemStack(variantItem, stack.getCount()));
            }
            pending.remaining -= stack.getCount();
            if (pending.remaining <= 0) it.remove();
            return;
        }
    }
}
