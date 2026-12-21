package com.temog.notminelegacy.buildingbridges.compat.lso.tinkers;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourOutfit;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.registries.ForgeRegistries;

import sfiomn.legendarysurvivaloverhaul.api.ModDamageTypes;
import sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil;
import sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.registry.AttributeRegistry;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;
import sfiomn.legendarysurvivaloverhaul.util.DamageSourceUtil;

import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.definition.ToolDefinition;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

/**
 * Self-test of the Tinkers temperature bridge through LSO's REAL functions (dedicated server, FakePlayer, real Tinkers stacks with the marker modifiers).
 * Armed from {@code ArmourTemperatureSelfTest} (inert unless BB_ARMOUR_SELFTEST names a variant) and only when TConstruct and TTC are loaded. Needs the lab
 * server to carry TConstruct, Mantle and a Tinkers Temog Core build that contains the five marker modifiers. Written against the design in
 * _reference\lso-lite\tinkers-temperature-2026-12-20\DESIGN.md; every check names its expected numbers.
 */
public final class TinkersLsoSelfTest {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final UUID PIN = UUID.fromString("5b7d3e1a-0c4f-4f6e-9a21-bb0a2c0e0003");

    private final List<String> failures = new ArrayList<>();
    private ServerPlayer player;
    private ServerLevel level;

    private TinkersLsoSelfTest() {}

    public static String run(MinecraftServer server) throws Exception {
        TinkersLsoSelfTest t = new TinkersLsoSelfTest();
        t.level = server.overworld();
        t.player = FakePlayerFactory.get(t.level, new GameProfile(UUID.nameUUIDFromBytes("bb-tinkers-test".getBytes()), "bb-tinkers-test"));
        net.minecraft.core.BlockPos spawn = t.level.getSharedSpawnPos();
        t.player.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
        try {
            TinkersTemperatureConfig.TEST.clear();
            t.all();
        } finally {
            TinkersTemperatureConfig.TEST.clear();
            t.clearGear();
            t.pin(0.0);
        }
        return (t.failures.isEmpty() ? "PASS" : "FAIL " + t.failures) + " tinkers";
    }

    private void check(String name, boolean ok) {
        if (!ok) {
            failures.add(name);
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 0.11f;
    }

    // ---- helpers ----
    private void pin(double heating) {
        AttributeInstance inst = player.getAttribute(AttributeRegistry.HEATING_TEMPERATURE.get());
        inst.removeModifier(PIN);
        if (heating != 0.0) {
            inst.addTransientModifier(new AttributeModifier(PIN, "bb-tinkers-test", heating, AttributeModifier.Operation.ADDITION));
        }
    }

    private float base;

    private float target() {
        return TemperatureUtil.getPlayerTargetTemperature(player);
    }

    /** Pin the player's LSO target to a known value (about; rounded by LSO to one decimal). */
    private void pinTarget(float wanted) {
        clearGear(); // the pin must be measured on a BARE player, or whatever is still worn is baked into it
        pin(0.0);
        float b = target();
        pin(wanted - b);
    }

    private void clearGear() {
        for (EquipmentSlot s : EquipmentSlot.values()) {
            player.setItemSlot(s, ItemStack.EMPTY);
        }
    }

    /** A real Tinkers stack of a registered item with the given marker modifiers (level 1 each). */
    private ItemStack stack(String itemId, String... markers) {
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(itemId));
        if (!(item instanceof IModifiable modifiable)) {
            failures.add("not a Tinkers item: " + itemId);
            return ItemStack.EMPTY;
        }
        ToolDefinition def = modifiable.getToolDefinition();
        ItemStack st = ToolBuildHandler.buildToolForRendering(item, def);
        ToolStack tool = ToolStack.from(st);
        for (String m : markers) {
            tool.addModifier(new ModifierId(TinkersGear.NS, m), 1);
        }
        tool.rebuildStats();
        return tool.createStack();
    }

    /** Wear a Tinkers armour set (travelers: head, chest, legs, feet) where the listed slots (0..3) carry the markers. */
    private void wearTravelers(String marker, int... slotsWithMarker) {
        clearGear();
        String[] names = {"travelers_helmet", "travelers_chestplate", "travelers_leggings", "travelers_boots"};
        for (int i = 0; i < 4; i++) {
            boolean has = false;
            for (int s : slotsWithMarker) {
                has |= s == i;
            }
            player.setItemSlot(SLOTS[i], has && marker != null ? stack("tconstruct:" + names[i], marker) : stack("tconstruct:" + names[i]));
        }
    }

    private static final int[] ALL4 = {0, 1, 2, 3};

    private float hit(DamageSource source, float amount) {
        LivingHurtEvent e = new LivingHurtEvent(player, source, amount);
        MinecraftForge.EVENT_BUS.post(e);
        return e.getAmount();
    }

    private boolean attackCancelled(DamageSource source) {
        return MinecraftForge.EVENT_BUS.post(new LivingAttackEvent(player, source, 1.0f));
    }

    private void all() throws Exception {
        float cold = 6.3f;
        // ================= A / B: cooling and warmth traits, through the REAL getPlayerTargetTemperature =================
        clearGear();
        pinTarget(31.0f);
        float bareHot = target();
        wearTravelers("cooling", ALL4);
        check("cooling full set at 31.0: -3.0 (good side) -> 28.0 (got " + target() + ")", near(target(), bareHot - 3.0f));
        pinTarget(cold);
        float bareCold = target();
        wearTravelers("cooling", ALL4);
        check("cooling full set at " + cold + ": bad side -1.0 -> " + (bareCold - 1.0f) + " (got " + target() + ")", near(target(), bareCold - 1.0f));
        check("a cooling-trait travelers set ignores the table's warm lean: no cold protection attribute (got " + player.getAttributeValue(AttributeRegistry.COLD_RESISTANCE.get()) + ")",
                player.getAttributeValue(AttributeRegistry.COLD_RESISTANCE.get()) < 0.01);
        wearTravelers("warmth", ALL4);
        check("warmth full set at " + cold + ": +3.0 (good side) (got " + target() + ")", near(target(), bareCold + 3.0f));
        pinTarget(31.0f);
        wearTravelers("warmth", ALL4);
        check("warmth full set at 31.0: bad side +1.0 (got " + target() + ")", near(target(), bareHot + 1.0f));
        pinTarget(19.0f);
        wearTravelers("warmth", ALL4);
        check("warmth never past 20: 19.0 -> 20.0 (got " + target() + ")", near(target(), 20.0f));
        pinTarget(cold);
        wearTravelers("warmth", 1, 2);
        check("warmth on chest + legs only (0.625 of a set): +1.875 (got " + target() + ")", near(target(), bareCold + 1.875f));
        wearTravelers("warmth");
        check("nothing carries the trait: the table's own lean for travelers applies, not the trait", target() >= bareCold - 0.01f);
        // held item: a Tinkers tool with warmth in the main hand counts 0.25 of a set; with armour the good side is capped at 3.5
        clearGear();
        pinTarget(cold);
        wearTravelers("cooling", ALL4);
        player.setItemSlot(EquipmentSlot.MAINHAND, stack("tconstruct:pickaxe", "cooling"));
        check("full cooling set + held cooling tool: bad side capped at 1.0, not 1.25 (target " + target() + " vs bare " + bareCold + ")", near(target(), bareCold - 1.0f));
        TinkersTemperatureConfig.TEST.put("bad_cap", 2.0f);
        TinkersTemperatureConfig.TEST.put("bad_full_set", 2.0f);
        check("a raised cap and bad side lets more through, held back at the whole-outfit cap of 2.0 (target " + target() + ")", near(target(), bareCold - 2.0f));
        TinkersTemperatureConfig.TEST.remove("bad_cap");
        TinkersTemperatureConfig.TEST.remove("bad_full_set");
        clearGear();
        player.setItemSlot(EquipmentSlot.MAINHAND, stack("tconstruct:pickaxe", "warmth"));
        check("held pickaxe with warmth alone: +0.75 (got " + target() + ")", near(target(), bareCold + 0.75f));
        wearTravelers("warmth", ALL4);
        player.setItemSlot(EquipmentSlot.MAINHAND, stack("tconstruct:pickaxe", "warmth"));
        check("full set + held: 3.75 capped at 3.5 (got " + target() + ")", near(target(), bareCold + 3.5f));
        // not from the inventory: the same pickaxe elsewhere does nothing
        clearGear();
        player.getInventory().setItem(10, stack("tconstruct:pickaxe", "warmth"));
        check("a warmth pickaxe in the inventory (not held) does nothing (got " + target() + ")", near(target(), bareCold));
        player.getInventory().setItem(10, ItemStack.EMPTY);
        // switches
        wearTravelers("warmth", ALL4);
        TinkersTemperatureConfig.TEST.put("warmth_enabled", Boolean.FALSE);
        check("warmth_enabled=false: no effect (got " + target() + ")", near(target(), bareCold));
        TinkersTemperatureConfig.TEST.remove("warmth_enabled");
        TinkersTemperatureConfig.TEST.put("enabled", Boolean.FALSE);
        check("master off: no effect (got " + target() + ")", near(target(), bareCold));
        TinkersTemperatureConfig.TEST.remove("enabled");

        // ================= C / D / E: damage shares, through LSO's real damage sources and the registered handlers =================
        DamageSource hypo = DamageSourceUtil.getDamageSource(level, ModDamageTypes.HYPOTHERMIA);
        DamageSource hyper = DamageSourceUtil.getDamageSource(level, ModDamageTypes.HYPERTHERMIA);
        DamageSource fire = level.damageSources().inFire();
        DamageSource lava = level.damageSources().lava();
        DamageSource freeze = level.damageSources().freeze();
        pinTarget(cold);
        clearGear();
        check("no gear: heat and cold hits unchanged", near(hit(hyper, 1.0f), 1.0f) && near(hit(hypo, 1.0f), 1.0f));
        for (int pieces = 1; pieces <= 3; pieces++) {
            int[] slots = java.util.Arrays.copyOf(ALL4, pieces);
            wearTravelers("heat_immunity", slots);
            check("heat immunity on " + pieces + " pieces: heat hit x" + (1.0f - 0.25f * pieces) + " (got " + hit(hyper, 1.0f) + ")", near(hit(hyper, 1.0f), 1.0f - 0.25f * pieces));
        }
        wearTravelers("heat_immunity", ALL4);
        check("heat immunity full set: heat hit cancelled", attackCancelled(hyper) && near(hit(hyper, 1.0f), 0.0f));
        check("heat immunity does NOT touch cold damage", !attackCancelled(hypo) && near(hit(hypo, 1.0f), 1.0f));
        check("heat immunity does NOT block fire, lava or freeze", !attackCancelled(fire) && near(hit(fire, 1.0f), 1.0f) && near(hit(lava, 1.0f), 1.0f) && near(hit(freeze, 1.0f), 1.0f));
        wearTravelers("frost_immunity", ALL4);
        check("frost immunity full set: cold hit cancelled, heat untouched", attackCancelled(hypo) && near(hit(hyper, 1.0f), 1.0f));
        check("frost immunity also blocks vanilla freeze damage", attackCancelled(freeze));
        TinkersTemperatureConfig.TEST.put("frost_blocks_freeze", Boolean.FALSE);
        check("frost_blocks_freeze=false: freeze damage passes", !attackCancelled(freeze));
        TinkersTemperatureConfig.TEST.remove("frost_blocks_freeze");
        wearTravelers("temperature_immunity", 0, 1);
        check("temperature immunity on 2 pieces blocks 50% of BOTH sides", near(hit(hyper, 1.0f), 0.5f) && near(hit(hypo, 1.0f), 0.5f));
        wearTravelers("temperature_immunity", ALL4);
        check("temperature immunity full set: both sides cancelled, fire still hurts", attackCancelled(hyper) && attackCancelled(hypo) && !attackCancelled(fire));
        clearGear();
        player.setItemSlot(EquipmentSlot.OFFHAND, stack("tconstruct:pickaxe", "frost_immunity"));
        check("a held frost-immunity tool blocks cold fully on its own (offhand)", attackCancelled(hypo) && near(hit(hyper, 1.0f), 1.0f));
        clearGear();
        player.getInventory().setItem(10, stack("tconstruct:pickaxe", "frost_immunity"));
        check("the same tool in the inventory blocks nothing", !attackCancelled(hypo));
        player.getInventory().setItem(10, ItemStack.EMPTY);
        // the temperature itself and LSO's effects are NOT hidden: the target is unchanged by an immunity upgrade
        pinTarget(cold);
        float before = target();
        wearTravelers("temperature_immunity", ALL4);
        check("immunity does not change the target (felt and shown): " + before + " vs " + target(), near(target(), before));

        // ================= E: the pull toward the middle, through the REAL tickTemperature =================
        java.lang.reflect.Method step = TemperatureCapability.class.getDeclaredMethod("tickTemperature", float.class, float.class);
        step.setAccessible(true);
        TemperatureCapability cap = CapabilityUtil.getTempCapability(player);
        clearGear();
        cap.setTemperatureLevel(8.0f);
        cap.tickUpdate(player, level, TickEvent.Phase.START);
        step.invoke(cap, 8.0f, 0.0f);
        float bare = cap.getTemperatureLevel();
        wearTravelers("temperature_immunity", ALL4);
        cap.setTemperatureLevel(8.0f);
        cap.tickUpdate(player, level, TickEvent.Phase.START);
        step.invoke(cap, 8.0f, 0.0f);
        float worn = cap.getTemperatureLevel();
        float expectedArmour = bare + (20.0f - bare) * 0.20f;
        check("full set E pulls the body toward 20 after the step: bare " + bare + " -> " + expectedArmour + " (got " + worn + ")", near(worn, expectedArmour) && worn > bare);
        clearGear();
        player.setItemSlot(EquipmentSlot.MAINHAND, stack("tconstruct:pickaxe", "temperature_immunity"));
        cap.setTemperatureLevel(8.0f);
        cap.tickUpdate(player, level, TickEvent.Phase.START);
        step.invoke(cap, 8.0f, 0.0f);
        float held = cap.getTemperatureLevel();
        check("held tool E pulls harder (0.30): expected " + (bare + (20.0f - bare) * 0.30f) + " (got " + held + ")", near(held, bare + (20.0f - bare) * 0.30f));
        wearTravelers("temperature_immunity", ALL4);
        player.setItemSlot(EquipmentSlot.MAINHAND, stack("tconstruct:pickaxe", "temperature_immunity"));
        cap.setTemperatureLevel(8.0f);
        cap.tickUpdate(player, level, TickEvent.Phase.START);
        step.invoke(cap, 8.0f, 0.0f);
        check("tool + armour: the larger pull wins, no sum (got " + cap.getTemperatureLevel() + ")", near(cap.getTemperatureLevel(), bare + (20.0f - bare) * 0.30f));
        cap.setTemperatureLevel(19.5f);
        cap.tickUpdate(player, level, TickEvent.Phase.START);
        step.invoke(cap, 19.5f, 30.0f);
        check("the pull never overshoots 20 (got " + cap.getTemperatureLevel() + ")", cap.getTemperatureLevel() <= 20.0f + 1e-4f);
        cap.setTemperatureLevel(20.0f);
        clearGear();
        // the startup probe: forced pull on a fake player through the real tickTemperature
        Boolean probe = TinkersPullProbe.observe(level.getServer());
        check("the pull probe sees the pull act (got " + probe + ")", Boolean.TRUE.equals(probe));

        // ================= interaction with the Armour Temperature table: a piece with NO trait keeps its table lean =================
        wearTravelers(null);
        ArmourOutfit o = ArmourOutfit.of(player);
        check("travelers without a trait: the armour table's warm lean still applies (outfit " + o + ")", o.warmPenalty() > 0.0f);
        wearTravelers("cooling", ALL4);
        o = ArmourOutfit.of(player);
        check("travelers with cooling: the table's warm penalty is replaced by the trait's cold-side bad 1.0 (outfit " + o + ")", o.warmPenalty() < 0.01f && near(o.coolPenalty(), 1.0f));
        clearGear();
    }
}
