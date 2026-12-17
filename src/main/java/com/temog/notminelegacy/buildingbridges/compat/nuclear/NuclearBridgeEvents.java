package com.temog.notminelegacy.buildingbridges.compat.nuclear;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.temog.notminelegacy.buildingbridges.compat.nuclear.weave.WeaveGate;
import com.temog.notminelegacy.buildingbridges.config.NuclearBridgeConfig;
import com.temog.notminelegacy.buildingbridges.network.BuildingBridgesNetwork;
import com.temog.notminelegacy.buildingbridges.network.NuclearStatePacket;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.ArmorItem;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/** Forge-bus side of the nuclear bridge. Registered only when both mods are loaded. */
public final class NuclearBridgeEvents {
    private static final ResourceLocation RADIATOR = new ResourceLocation(NuclearBridge.ENLIGHTEND, "radiator");
    private static final ResourceLocation BOMB =
            new ResourceLocation(NuclearBridge.ENLIGHTEND, "activated_nuclear_bomb");
    private static final Map<EquipmentSlot, UUID> HAZMAT_UUIDS = new EnumMap<>(EquipmentSlot.class);

    static {
        HAZMAT_UUIDS.put(EquipmentSlot.HEAD, UUID.fromString("a1b6d2c4-0e3f-4b7a-9c58-11f0a2d3e401"));
        HAZMAT_UUIDS.put(EquipmentSlot.CHEST, UUID.fromString("a1b6d2c4-0e3f-4b7a-9c58-11f0a2d3e402"));
        HAZMAT_UUIDS.put(EquipmentSlot.LEGS, UUID.fromString("a1b6d2c4-0e3f-4b7a-9c58-11f0a2d3e403"));
        HAZMAT_UUIDS.put(EquipmentSlot.FEET, UUID.fromString("a1b6d2c4-0e3f-4b7a-9c58-11f0a2d3e404"));
    }

    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Nuclear");

    private NuclearBridgeEvents() {}

    /**
     * Runs before Create Nuclear's own tick handler (highest priority), so a dose the ledger restores is
     * counted in the same tick.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        CompoundTag data = entity.getPersistentData();
        if (entity.tickCount % 20 == 0 && data.contains(NuclearBridge.AURA_KEY)) {
            NuclearBridge.expireAura(entity);
        }
        boolean applied = false;
        // The ledger and the held dose are shared with the weave's doses: kept while either system is on.
        boolean doses = NuclearBridge.active() || WeaveGate.active();
        if (data.contains(CreateNuclearHooks.LEDGER_UNTIL)) {
            if (doses) {
                applied = CreateNuclearHooks.reconcile(entity);
            } else {
                CreateNuclearHooks.clearLedger(entity);
            }
        }
        if (data.contains(CreateNuclearHooks.HELD_DOSE)) {
            if (doses) {
                if (!applied) {
                    CreateNuclearHooks.resumeHeld(entity);
                }
            } else {
                data.remove(CreateNuclearHooks.HELD_DOSE);
                data.remove(CreateNuclearHooks.HELD_UNTIL);
            }
        }
        // The bomb counts its fuse in "timer" and explodes in its own tick procedure once the timer passes 200,
        // after this event. Its shield factors are measured in the last two ticks, while the shielding still
        // stands; the blast then removes it.
        if (data.contains("timer") && data.getDouble("timer") >= 199.0D && NuclearBridge.active()
                && entity.level() instanceof ServerLevel level
                && BOMB.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))) {
            NuclearBridge.snapshotBomb(level, entity);
        }
    }

    /** A dead player's dose and holds do not follow them to the respawned body. */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            CreateNuclearHooks.clearLedger(event.getEntity());
            event.getEntity().getPersistentData().remove(CreateNuclearHooks.HELD_DOSE);
            event.getEntity().getPersistentData().remove(CreateNuclearHooks.HELD_UNTIL);
        }
    }

    /** Tells a joining client whether the merge is on, so its radiation HUD follows the server. */
    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            boolean active = NuclearBridge.active();
            BuildingBridgesNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new NuclearStatePacket(active));
            LOGGER.info("nuclear state sent active={} to {}", active, player.getGameProfile().getName());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        NuclearBridge.forgetAllBombs();
    }

    /** Thermal hazmat armour counts as radiation protection, as it did against Enlightend's dose. */
    @SubscribeEvent
    public static void onItemAttributes(ItemAttributeModifierEvent event) {
        UUID uuid = HAZMAT_UUIDS.get(event.getSlotType());
        if (uuid == null || !(event.getItemStack().getItem() instanceof ArmorItem armor)
                || armor.getEquipmentSlot() != event.getSlotType()) {
            return;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(armor);
        if (id == null || !"thermal".equals(id.getNamespace()) || !id.getPath().startsWith("hazmat_")
                || !NuclearBridge.active()) {
            return;
        }
        Attribute attribute = CreateNuclearHooks.resistanceAttribute();
        double amount = NuclearBridgeConfig.HAZMAT_RESISTANCE.get();
        if (attribute != null && amount > 0.0D) {
            event.addModifier(attribute, new AttributeModifier(uuid, "Hazmat radiation resistance", amount,
                    AttributeModifier.Operation.ADDITION));
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        Entity attacker = event.getSource().getDirectEntity();
        if (attacker == null || event.getAmount() <= 0.0F || event.getEntity().level().isClientSide
                || !NuclearBridge.active()) {
            return;
        }
        if (RADIATOR.equals(ForgeRegistries.ENTITY_TYPES.getKey(attacker.getType()))) {
            NuclearBridge.radiatorHit(event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        Entity entity = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level) || !NuclearBridge.active()) {
            return;
        }
        if (!BOMB.equals(ForgeRegistries.ENTITY_TYPES.getKey(entity.getType()))) {
            return;
        }
        Entity.RemovalReason reason = entity.getRemovalReason();
        // Enlightend's bomb counts its fuse in "timer" and explodes once it passes 200; a bomb removed
        // earlier (killed, despawned on Peaceful, unloaded) has not gone off and gives no burst. A bomb whose
        // death ends on tick 200 still explodes that tick, so 200 counts. Its snapshot goes either way.
        if (reason != null && reason.shouldDestroy() && entity.getPersistentData().getDouble("timer") >= 200.0D) {
            NuclearBridge.bombBurst(level, entity.position(), entity.getUUID());
        } else {
            NuclearBridge.forgetBomb(entity.getUUID());
        }
    }
}
