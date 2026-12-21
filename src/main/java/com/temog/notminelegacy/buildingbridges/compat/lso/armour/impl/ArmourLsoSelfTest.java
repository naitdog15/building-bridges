package com.temog.notminelegacy.buildingbridges.compat.lso.armour.impl;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.common.collect.Multimap;
import com.mojang.authlib.GameProfile;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourOutfit;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureMath;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureState;
import com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTemperatureTable;
import com.temog.notminelegacy.buildingbridges.config.LsoArmourTemperatureConfig;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;

import sfiomn.legendarysurvivaloverhaul.api.temperature.DynamicModifierBase;
import sfiomn.legendarysurvivaloverhaul.common.capabilities.temperature.TemperatureCapability;
import sfiomn.legendarysurvivaloverhaul.config.Config;
import sfiomn.legendarysurvivaloverhaul.registry.AttributeRegistry;
import sfiomn.legendarysurvivaloverhaul.registry.TemperatureModifierRegistry;
import sfiomn.legendarysurvivaloverhaul.util.CapabilityUtil;

/**
 * Self-test of the Armour Temperature bridge against the REAL LSO (dedicated server, FakePlayer). Vanilla armour stands in for the modded sets:
 * chainmail (the bridge supplies its protection: cool metal), iron and diamond (cool metal, group vanilla_metals), leather and netherite
 * (warm themed, group lso_shipped; the two groups are switched on for the test and restored). Armed only through ArmourTemperatureSelfTest.
 */
public final class ArmourLsoSelfTest {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private final List<String> failures = new ArrayList<>();
    private final StringBuilder info = new StringBuilder();
    private final Map<EquipmentSlot, Multimap<Attribute, AttributeModifier>> applied = new EnumMap<>(EquipmentSlot.class);
    private ServerPlayer player;

    private ArmourLsoSelfTest() {}

    public static String run(MinecraftServer server, boolean lite) throws Exception {
        ArmourLsoSelfTest t = new ArmourLsoSelfTest();
        t.server = server;
        try {
            LsoArmourTemperatureConfig.TEST.clear();
            LsoArmourTemperatureConfig.TEST.put("vanilla_metals", Boolean.TRUE);
            LsoArmourTemperatureConfig.TEST.put("lso_shipped", Boolean.TRUE);
            t.player = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.nameUUIDFromBytes("bb-armour".getBytes()), "bb-armour"));
            t.all(lite);
        } finally {
            LsoArmourTemperatureConfig.runtimeOff = false;
            LsoArmourTemperatureConfig.TEST.clear();
        }
        return (t.failures.isEmpty() ? "PASS" : "FAIL " + t.failures) + (lite ? " lite" : " lsoOnly") + " " + t.info;
    }

    private void check(String name, boolean ok) {
        if (!ok) {
            failures.add(name);
        }
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) < 1e-3f;
    }

    private void wear(Item head, Item chest, Item legs, Item feet) {
        Item[] items = {head, chest, legs, feet};
        for (EquipmentSlot s : SLOTS) {
            Multimap<Attribute, AttributeModifier> old = applied.remove(s);
            if (old != null) {
                player.getAttributes().removeAttributeModifiers(old);
            }
            player.setItemSlot(s, ItemStack.EMPTY);
        }
        for (int i = 0; i < 4; i++) {
            if (items[i] == null) {
                continue;
            }
            ItemStack stack = new ItemStack(items[i]);
            player.setItemSlot(SLOTS[i], stack);
            Multimap<Attribute, AttributeModifier> mods = stack.getAttributeModifiers(SLOTS[i]);
            player.getAttributes().addTransientAttributeModifiers(mods);
            applied.put(SLOTS[i], mods);
        }
    }

    private void wearSet(String set) {
        Item h = Items.AIR, c = Items.AIR, l = Items.AIR, b = Items.AIR;
        switch (set) {
            case "chainmail" -> { h = Items.CHAINMAIL_HELMET; c = Items.CHAINMAIL_CHESTPLATE; l = Items.CHAINMAIL_LEGGINGS; b = Items.CHAINMAIL_BOOTS; }
            case "iron" -> { h = Items.IRON_HELMET; c = Items.IRON_CHESTPLATE; l = Items.IRON_LEGGINGS; b = Items.IRON_BOOTS; }
            case "diamond" -> { h = Items.DIAMOND_HELMET; c = Items.DIAMOND_CHESTPLATE; l = Items.DIAMOND_LEGGINGS; b = Items.DIAMOND_BOOTS; }
            case "leather" -> { h = Items.LEATHER_HELMET; c = Items.LEATHER_CHESTPLATE; l = Items.LEATHER_LEGGINGS; b = Items.LEATHER_BOOTS; }
            case "netherite" -> { h = Items.NETHERITE_HELMET; c = Items.NETHERITE_CHESTPLATE; l = Items.NETHERITE_LEGGINGS; b = Items.NETHERITE_BOOTS; }
            default -> { }
        }
        wear(h == Items.AIR ? null : h, c == Items.AIR ? null : c, l == Items.AIR ? null : l, b == Items.AIR ? null : b);
    }

    /**
     * LSO's own accumulation loop over the REAL dynamic-modifier registry with a chosen incoming sum S, then the bridge's target shift on that
     * final value (what LsoArmourTargetMixin does at the return of getPlayerTargetTemperature). The real function itself is exercised in
     * {@link #realPathChecks()}.
     */
    private float finalTarget(float s) {
        float dyn = 0.0f;
        for (DynamicModifierBase m : TemperatureModifierRegistry.DYNAMIC_MODIFIERS_REGISTRY.get().getValues()) {
            dyn += m.applyDynamicPlayerInfluence(player, s, dyn);
        }
        float t0 = s + dyn;
        return t0 + com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTargetShift.shiftFor(player, t0);
    }

    private MinecraftServer server;

    private static float round1(float v) {
        return Math.round(v * 10.0f) / 10.0f;
    }

    private static boolean nearR(float a, float b) {
        return Math.abs(a - b) < 0.11f;
    }

    private static final UUID PIN_ID = UUID.fromString("5b7d3e1a-0c4f-4f6e-9a21-bb0a2c0e0002");

    /** Pins a player's LSO target with a transient heating_temperature attribute (every biome, nothing saved): the starting point of a test is then known. */
    private static void pinHeating(ServerPlayer p, double amount) {
        net.minecraft.world.entity.ai.attributes.AttributeInstance inst = p.getAttribute(AttributeRegistry.HEATING_TEMPERATURE.get());
        inst.removeModifier(PIN_ID);
        if (amount != 0.0) {
            inst.addTransientModifier(new AttributeModifier(PIN_ID, "bb-test-pin", amount, AttributeModifier.Operation.ADDITION));
        }
    }

    private static float realTarget(ServerPlayer p) {
        return sfiomn.legendarysurvivaloverhaul.api.temperature.TemperatureUtil.getPlayerTargetTemperature(p);
    }

    /**
     * The REAL LSO function {@code TemperatureUtil.getPlayerTargetTemperature} (not a replay of its loop). Cold checks use the End and Overworld of the lab
     * server as they are; hot checks and the Block Heat Ceiling check use an Overworld player whose target is PINNED, so they never depend on the lab Nether
     * (whose value varied between runs). With LSO Lite installed ({@code lite}) the ceiling must still cap a warm-armoured player beside a lit campfire: this is
     * the interaction a RETURN-cancelling shift would break (the first cancelling handler at the return makes the other one never run).
     */
    private void realPathChecks(boolean lite) throws Exception {
        ServerPlayer home = player;
        StringBuilder dims = new StringBuilder();
        for (net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> key : List.of(net.minecraft.world.level.Level.END, net.minecraft.world.level.Level.OVERWORLD)) {
            ServerLevel lvl = server.getLevel(key);
            if (lvl == null) {
                continue;
            }
            String id = key.location().getPath();
            ServerPlayer p = FakePlayerFactory.get(lvl, new GameProfile(UUID.nameUUIDFromBytes(("bb-real-" + id).getBytes()), "bb-real-" + id));
            pinHeating(p, 0.0);
            wear(null, null, null, null);
            player = p;
            float bare = realTarget(p);
            dims.append(id).append('=').append(bare).append(' ');
            if (bare < 11.0f) {
                wearSet("iron");
                float iron = realTarget(p);
                float expectIron = round1(bare + ArmourTemperatureMath.shift(bare, 0.0f, 1.0f, 5.0f, 3.0f));
                check("REAL target in the " + id + " (bare " + bare + "): cool metal lowers it by its shift (expected " + expectIron + ", got " + iron + ")", nearR(iron, expectIron) && iron < bare - 0.2f);
                info.append("realColdChecked ");
            }
            wear(null, null, null, null);
        }
        // ---- pinned hot target on the Overworld player ----
        ServerLevel over = server.overworld();
        ServerPlayer p = FakePlayerFactory.get(over, new GameProfile(UUID.nameUUIDFromBytes("bb-real-pin".getBytes()), "bb-real-pin"));
        net.minecraft.core.BlockPos spawn = over.getSharedSpawnPos();
        p.setPos(spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5);
        player = p;
        wear(null, null, null, null);
        pinHeating(p, 0.0);
        float base = realTarget(p);
        pinHeating(p, 31.0 - base); // bare target 31.0: a hot place (heat stroke band), the same every run
        float bare = realTarget(p);
        check("pinned target reads about 31.0 (got " + bare + ")", nearR(bare, 31.0f));
        wearSet("leather");
        float worn = realTarget(p);
        float expectShift = ArmourTemperatureMath.shift(bare, 4.0f / 3.0f, 0.0f, 5.0f, 3.0f);
        check("REAL pinned hot (bare " + bare + "): warm leather adds its shift " + expectShift + " (got " + worn + ")", nearR(worn, round1(bare + expectShift)) && worn > bare + 1.0f);
        wearSet("iron");
        float iron = realTarget(p);
        check("REAL pinned hot: iron = bare - LSO's own heat resistance 3.0, no shift in the heat (got " + iron + ")", nearR(iron, round1(bare - 3.0f)));
        LsoArmourTemperatureConfig.runtimeOff = true;
        wearSet("leather");
        float off = realTarget(p);
        LsoArmourTemperatureConfig.runtimeOff = false;
        check("REAL pinned hot: bridge off gives the bare value again (got " + off + ", bare " + bare + ")", nearR(off, bare));
        // ---- Block Heat Ceiling: a lit campfire and a magma block beside the player, others pinned at 24.0 (comfortable) ----
        pinHeating(p, 24.0 - base);
        wear(null, null, null, null);
        float others = realTarget(p);
        net.minecraft.core.BlockPos at = p.blockPosition();
        net.minecraft.world.level.block.state.BlockState prevA = over.getBlockState(at.east());
        net.minecraft.world.level.block.state.BlockState prevB = over.getBlockState(at.west());
        try {
            over.setBlock(at.east(), net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState(), 3);
            over.setBlock(at.west(), net.minecraft.world.level.block.Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
            float fireBare = realTarget(p);
            wearSet("leather");
            float fireWarm = realTarget(p);
            double ceiling = 30.0;
            if (lite) {
                ceiling = (Double) Class.forName("com.temog.legendarysurvivallite.config.LsoLiteConfig").getField("blockHeatCeiling").get(null);
            }
            float cap = (float) Math.max(ceiling, others + 2.5f);
            info.append("ceiling[others=").append(others).append(" fireBare=").append(fireBare).append(" fireWarm=").append(fireWarm).append(" cap=").append(cap).append("] ");
            if (lite) {
                check("CEILING (Lite): campfire + magma, no armour: capped at " + cap + " (got " + fireBare + ")", nearR(fireBare, cap));
                check("CEILING (Lite): warm leather beside the same fire is STILL capped at " + cap + ", not uncapped (got " + fireWarm + ")", fireWarm <= cap + 0.11f);
            } else {
                check("no Lite: the fire pushes the target past the would-be cap " + cap + " (precondition of the ceiling test, got " + fireBare + ")", fireBare > cap + 1.0f);
                check("no Lite: warm leather beside the fire adds its shift on top (bare " + fireBare + ", worn " + fireWarm + ")", fireWarm > fireBare + 0.5f);
            }
        } finally {
            over.setBlock(at.east(), prevA, 3);
            over.setBlock(at.west(), prevB, 3);
            pinHeating(p, 0.0);
            wear(null, null, null, null);
        }
        player = home;
        info.append("realTargets=[").append(dims.toString().trim()).append(" pinned=").append(bare).append("] ");
    }

    private float step(TemperatureCapability cap, float before, float dest) throws Exception {
        Method m = TemperatureCapability.class.getDeclaredMethod("tickTemperature", float.class, float.class);
        m.setAccessible(true);
        cap.setTemperatureLevel(before);
        cap.tickUpdate(player, player.level(), TickEvent.Phase.START); // lets the mixin capture the player; returns at once
        m.invoke(cap, before, dest);
        return cap.getTemperatureLevel();
    }

    private static float lsoStep(float cur, float dest) {
        double min = Config.Baked.minTemperatureModification, max = Config.Baked.maxTemperatureModification;
        float diff = Math.abs(dest - cur);
        float st = (float) Math.min(diff * (max - min) / 40.0 + min, diff);
        return cur > dest ? cur - st : cur + st;
    }

    private void all(boolean lite) throws Exception {
        // ---- A. table, LSO data, registry order ----
        check("table loaded", ArmourTemperatureTable.table().size() > 0);
        boolean tinkersLoaded = net.minecraftforge.fml.ModList.get().isLoaded("tconstruct") && net.minecraftforge.fml.ModList.get().isLoaded("tinkers_temog_core");
        check("the Tinkers add-on is installed exactly when Tinkers' Construct and Tinkers Temog Core are both loaded (addOn "
                + (ArmourTemperatureState.addOn != null) + ", expected " + tinkersLoaded + ")", (ArmourTemperatureState.addOn != null) == tinkersLoaded);
        ArmourLsoProbe.run(server);
        check("startup probe saw both mixins act (shift " + ArmourTemperatureState.shiftHookApplied + ", speed " + ArmourTemperatureState.speedHookApplied + ")",
                ArmourTemperatureState.shiftHookApplied && ArmourTemperatureState.speedHookApplied);
        float[] ironLso = ArmourTemperatureState.lsoResistance(new net.minecraft.resources.ResourceLocation("minecraft", "iron_chestplate"));
        float[] leatherLso = ArmourTemperatureState.lsoResistance(new net.minecraft.resources.ResourceLocation("minecraft", "leather_chestplate"));
        check("LSO data via TemperatureDataManager (iron heat 1.0, leather cold 1.5)", near(ironLso[1], 1.0f) && near(leatherLso[0], 1.5f));
        info.append("tableEntries=").append(ArmourTemperatureTable.table().size()).append(' ');

        // ---- B. protection through LSO's own attribute path ----
        Attribute heatRes = AttributeRegistry.HEAT_RESISTANCE.get();
        Attribute coldRes = AttributeRegistry.COLD_RESISTANCE.get();
        wearSet("chainmail");
        float chainHeat = (float) player.getAttributeValue(heatRes);
        check("chainmail protection = heat resistance 2.0 via LSO attributes (got " + chainHeat + ")", near(chainHeat, 2.0f));
        LsoArmourTemperatureConfig.runtimeOff = true;
        wearSet("chainmail");
        check("runtimeOff: no protection after re-equip", near((float) player.getAttributeValue(heatRes), 0.0f));
        LsoArmourTemperatureConfig.runtimeOff = false;
        // the shift_log diagnostics path (config keys + per-player state) must run without an error, with the log switched on
        try {
            LsoArmourTemperatureConfig.TEST.put("shift_log", Boolean.TRUE);
            LsoArmourTemperatureConfig.TEST.put("shift_log_interval_seconds", 0);
            float before = com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTargetShift.shiftFor(player, 7.0f);
            float again = com.temog.notminelegacy.buildingbridges.compat.lso.armour.ArmourTargetShift.shiftFor(player, 7.0f);
            check("shift_log path runs and is stable (" + before + " / " + again + ")", before == again);
        } catch (Throwable t) {
            check("shift_log path threw " + t, false);
        } finally {
            LsoArmourTemperatureConfig.TEST.remove("shift_log");
            LsoArmourTemperatureConfig.TEST.remove("shift_log_interval_seconds");
        }
        LsoArmourTemperatureConfig.TEST.put("mod:minecraft", Boolean.FALSE);
        wearSet("chainmail");
        check("mod switch off: no protection after re-equip", near((float) player.getAttributeValue(heatRes), 0.0f));
        LsoArmourTemperatureConfig.TEST.remove("mod:minecraft");
        wearSet("iron");
        check("iron adds no bridge protection (LSO's own heat 3.0 only; got " + player.getAttributeValue(heatRes) + ")", near((float) player.getAttributeValue(heatRes), 3.0f));
        wearSet("leather");
        check("leather: LSO's own cold 4.0 only (got " + player.getAttributeValue(coldRes) + ")", near((float) player.getAttributeValue(coldRes), 4.0f));

        // ---- C. outfit penalties and caps from real worn armour ----
        wearSet("chainmail");
        ArmourOutfit o = ArmourOutfit.of(player);
        check("chainmail full set: cool penalty 2/3, cold speed x1.1 (got " + o + ")", near(o.coolPenalty(), 2.0f / 3.0f) && near(o.warmPenalty(), 0.0f) && near(o.coldSpeed(), 1.1f) && near(o.heatSpeed(), 1.0f));
        wearSet("iron");
        o = ArmourOutfit.of(player);
        check("iron (group on): cool penalty 1.0, cold speed x1.1 (got " + o + ")", near(o.coolPenalty(), 1.0f) && near(o.coldSpeed(), 1.1f));
        wearSet("diamond");
        o = ArmourOutfit.of(player);
        check("diamond heat 4 -> 1.33 raw, metal cap 1.0 (got " + o + ")", near(o.coolPenalty(), 1.0f));
        wearSet("leather");
        o = ArmourOutfit.of(player);
        check("leather (group on): warm penalty 1.33 (cold 4/3), heat speed x1.3 (got " + o + ")", near(o.warmPenalty(), 4.0f / 3.0f) && near(o.heatSpeed(), 1.3f) && near(o.coolPenalty(), 0.0f));
        wearSet("netherite");
        o = ArmourOutfit.of(player);
        check("netherite cold 6 -> warm penalty 2.0 (cap), heat speed x1.3 (got " + o + ")", near(o.warmPenalty(), 2.0f) && near(o.heatSpeed(), 1.3f));
        wear(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS);
        o = ArmourOutfit.of(player);
        check("warm + cool worn together: both sides present (got " + o + ")", o.warmPenalty() > 0.0f && o.coolPenalty() > 0.0f && o.heatSpeed() > 1.0f && o.coldSpeed() > 1.0f);
        wear(null, Items.LEATHER_CHESTPLATE, null, null);
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        o = ArmourOutfit.of(player);
        check("a chestplate in the head slot counts for nothing (got " + o + ")", o == ArmourOutfit.NONE || (near(o.warmPenalty(), 0.0f) && near(o.coolPenalty(), 0.0f)));
        wear(null, null, null, null);
        check("nothing worn: no effect", ArmourOutfit.of(player).equals(ArmourOutfit.NONE));

        // double-count guard: LSO data for a bridge item (the staged datapack installed next to the bridge) must not add up with the bridge's share
        {
            java.util.function.Function<net.minecraft.resources.ResourceLocation, float[]> saved = ArmourTemperatureState.lsoData;
            try {
                ArmourTemperatureState.lsoData = id -> id.getPath().startsWith("chainmail") ? new float[] {0.0f, 1.5f} : saved.apply(id);
                wear(null, Items.CHAINMAIL_CHESTPLATE, null, null);
                check("LSO data 1.5 on a chainmail chestplate: the bridge adds none (attribute " + player.getAttributeValue(heatRes) + ")", near((float) player.getAttributeValue(heatRes), 0.0f));
                ArmourOutfit g = ArmourOutfit.of(player);
                check("penalty uses max(LSO, bridge) = 1.5/3 = 0.5, not the sum 0.67 (got " + g.coolPenalty() + ")", near(g.coolPenalty(), 0.5f));
            } finally {
                ArmourTemperatureState.lsoData = saved;
            }
            LsoArmourTemperatureConfig.TEST.put("protection_multiplier", 0.0f);
            wearSet("chainmail");
            check("protection_multiplier 0: no protection and no penalty (attr " + player.getAttributeValue(heatRes) + ", penalty " + ArmourOutfit.of(player).coolPenalty() + ")",
                    near((float) player.getAttributeValue(heatRes), 0.0f) && near(ArmourOutfit.of(player).coolPenalty(), 0.0f));
            LsoArmourTemperatureConfig.TEST.remove("protection_multiplier");
            wearSet("chainmail");
            check("protection_multiplier back to 1: protection 2.0 again", near((float) player.getAttributeValue(heatRes), 2.0f));
        }

        // replace mode (the jade case): the bridge's numbers REPLACE LSO's shipped ones for the item, through LSO's real attribute path.
        // Golden armour ships cold resistance (0.5/1/1/0.5 = 3.0, no heat); declare it a cool set with heat 3.0 that replaces the data.
        {
            Map<Item, ArmourTemperatureTable.Entry> original = tableField(null);
            try {
                Map<Item, ArmourTemperatureTable.Entry> copy = new java.util.HashMap<>(original);
                Item[] gold = {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS};
                float[] heat = {0.5f, 1.0f, 1.0f, 0.5f};
                for (int i = 0; i < 4; i++) {
                    copy.put(gold[i], new ArmourTemperatureTable.Entry(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(gold[i]),
                            ArmourTemperatureTable.Lean.COOL, ArmourTemperatureTable.Kind.THEMED, "minecraft", "lso_shipped", SLOTS[i], heat[i], true));
                }
                tableField(copy);
                wear(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS);
                check("replace mode: LSO's shipped golden cold 3.0 is cancelled (cold attr " + player.getAttributeValue(coldRes) + ")", near((float) player.getAttributeValue(coldRes), 0.0f));
                check("replace mode: heat resistance is exactly the bridge's 3.0 (got " + player.getAttributeValue(heatRes) + ")", near((float) player.getAttributeValue(heatRes), 3.0f));
                ArmourOutfit r = ArmourOutfit.of(player);
                check("replace mode: cool penalty = bridge heat 3.0 / 3 = 1.0 (got " + r + ")", near(r.coolPenalty(), 1.0f) && near(r.warmPenalty(), 0.0f));
                LsoArmourTemperatureConfig.TEST.put("enabled", Boolean.FALSE);
                wear(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS);
                check("replace mode, bridge off: LSO's own golden cold 3.0 again, no heat (cold " + player.getAttributeValue(coldRes) + ", heat " + player.getAttributeValue(heatRes) + ")",
                        near((float) player.getAttributeValue(coldRes), 3.0f) && near((float) player.getAttributeValue(heatRes), 0.0f));
                LsoArmourTemperatureConfig.TEST.remove("enabled");
            } finally {
                tableField(original);
                wear(null, null, null, null);
            }
        }

        // ---- D. target shift through the real registry order ----
        wear(null, null, null, null);
        check("no armour: target untouched at 30 and 6.3", near(finalTarget(30.0f), 30.0f) && near(finalTarget(6.3f), 6.3f));
        wearSet("leather");
        float hotLeather = finalTarget(30.0f);
        check("warm leather at S=30 adds 1.33 AFTER LSO's resistance (got " + hotLeather + "; 30.0 would mean the modifier ran too early)", near(hotLeather, 30.0f + 4.0f / 3.0f));
        check("warm leather comfortable (S=22) untouched (got " + finalTarget(22.0f) + ")", near(finalTarget(22.0f), 22.0f));
        float coldLeather = finalTarget(10.0f);
        check("warm leather in the cold: LSO's own resistance only, no penalty (got " + coldLeather + ")", near(coldLeather, 14.0f));
        wearSet("iron");
        float coldIron = finalTarget(6.3f);
        check("cool iron at S=6.3 -> 5.3, still above frostbite damage (got " + coldIron + ")", near(coldIron, 5.3f));
        check("cool iron comfortable (S=18) untouched (got " + finalTarget(18.0f) + ")", near(finalTarget(18.0f), 18.0f));
        wearSet("chainmail");
        float chainHot = finalTarget(30.0f);
        check("chainmail at S=30: protection via LSO heat resistance 2.0 -> 28.0, no shift in the heat (got " + chainHot + ")", near(chainHot, 28.0f));
        wearSet("iron");
        LsoArmourTemperatureConfig.runtimeOff = true;
        check("runtimeOff: iron shift gone (got " + finalTarget(6.3f) + ")", near(finalTarget(6.3f), 6.3f));
        LsoArmourTemperatureConfig.runtimeOff = false;
        LsoArmourTemperatureConfig.TEST.put("vanilla_metals", Boolean.FALSE);
        check("group off: iron shift gone (got " + finalTarget(6.3f) + ")", near(finalTarget(6.3f), 6.3f));
        LsoArmourTemperatureConfig.TEST.put("vanilla_metals", Boolean.TRUE);
        LsoArmourTemperatureConfig.TEST.put("target_shift_enabled", Boolean.FALSE);
        check("target_shift_enabled=false: iron shift gone", near(finalTarget(6.3f), 6.3f));
        LsoArmourTemperatureConfig.TEST.remove("target_shift_enabled");
        // a campfire always warms: monotonic over the real chain
        wearSet("leather");
        boolean mono = true;
        float prev = Float.NEGATIVE_INFINITY;
        for (float s = -20.0f; s <= 45.0f; s += 0.5f) {
            float v = finalTarget(s);
            mono &= v >= prev - 1e-3f;
            prev = v;
        }
        check("real chain monotonic (leather)", mono);

        // ---- E. speed through the real capability and mixin ----
        TemperatureCapability cap = CapabilityUtil.getTempCapability(player);
        wear(null, null, null, null);
        float base12 = step(cap, 12.0f, 0.0f);
        float base28 = step(cap, 28.0f, 36.0f);
        float upstream12 = lsoStep(12.0f, 0.0f);
        float upstream28 = lsoStep(28.0f, 36.0f);
        if (lite) {
            check("Cold Damping present: unarmoured cold step is damped (" + base12 + " vs LSO " + upstream12 + ")", base12 > upstream12 + 1e-3f);
        } else {
            check("LSO only: unarmoured step equals LSO's (" + base12 + " vs " + upstream12 + ")", near(base12, upstream12));
        }
        check("heat step unarmoured equals LSO's", near(base28, upstream28));
        info.append("coldStep12=").append(String.format("%.3f", base12)).append("(lso ").append(String.format("%.3f", upstream12)).append(") ");

        wearSet("iron");
        float iron12 = step(cap, 12.0f, 0.0f);
        float expected = ArmourTemperatureMath.adjustStep(12.0f, base12, 0.0f, 1.0f, 1.1f);
        check("cool metal at body 12 stepping down is x1.1 of the baseline step (got " + iron12 + ", expected " + expected + ")", near(iron12, expected) && iron12 < base12);
        check("cool metal at body 16 (comfortable) untouched", near(step(cap, 16.0f, 0.0f), step2(cap, 16.0f, 0.0f)));
        check("cool metal recovery (body 10 -> 20) untouched", near(step(cap, 10.0f, 20.0f), lsoStep(10.0f, 20.0f)));
        check("cool metal does not speed the heat side (body 30 -> 40)", near(step(cap, 30.0f, 40.0f), lsoStep(30.0f, 40.0f)));
        wearSet("leather");
        float lea28 = step(cap, 28.0f, 36.0f);
        float expectedHeat = ArmourTemperatureMath.adjustStep(28.0f, base28, 36.0f, 1.3f, 1.0f);
        check("warm leather at body 28 stepping up is x1.3 (got " + lea28 + ", expected " + expectedHeat + ")", near(lea28, expectedHeat) && lea28 > base28);
        check("warm leather at body 24 (comfortable) untouched", near(step(cap, 24.0f, 36.0f), lsoStep(24.0f, 36.0f)));
        check("warm leather recovery (body 30 -> 20) untouched", near(step(cap, 30.0f, 20.0f), lsoStep(30.0f, 20.0f)));
        check("warm leather does not speed the cold side (body 10 -> 0)", near(step(cap, 10.0f, 0.0f), step2(cap, 10.0f, 0.0f)));
        LsoArmourTemperatureConfig.runtimeOff = true;
        check("runtimeOff: speed back to the baseline", near(step(cap, 28.0f, 36.0f), base28));
        LsoArmourTemperatureConfig.runtimeOff = false;
        LsoArmourTemperatureConfig.TEST.put("speed_enabled", Boolean.FALSE);
        check("speed_enabled=false: speed back to the baseline", near(step(cap, 28.0f, 36.0f), base28));
        LsoArmourTemperatureConfig.TEST.remove("speed_enabled");
        // landing: cool metal walking 12 -> 0 reaches damaging Frostbite and never overshoots
        wearSet("iron");
        float t = 12.0f;
        int steps = 0;
        boolean below = false;
        while (t > 5.0f && steps < 3000) {
            t = step(cap, t, 0.0f);
            below |= t < 0.0f - 1e-4f;
            steps++;
        }
        check("cool metal reaches Frostbite damage (<= 5) toward target 0 (steps " + steps + ", t " + t + ")", t <= 5.0f && steps < 3000 && !below);
        float land = t;
        for (int i = 0; i < 200 && land > 0.0f; i++) {
            land = step(cap, land, 0.0f);
            below |= land < -1e-4f;
        }
        check("and lands on the target without overshoot (" + land + ")", land <= 0.001f && !below);
        wear(null, null, null, null);
        swapChecks();
        wear(null, null, null, null);
        realPathChecks(lite);
        wear(null, null, null, null);
    }

    // ---- F. putting armour ON while already in heat stroke / frostbite: the rule is warm never lowers, cool never raises ----

    private static Item reg(String ns, String path) {
        return net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(new net.minecraft.resources.ResourceLocation(ns, path));
    }

    private void wearRegistered(String ns, String set) {
        wear(reg(ns, set + "_helmet"), reg(ns, set + "_chestplate"), reg(ns, set + "_leggings"), reg(ns, set + "_boots"));
    }

    @SuppressWarnings("unchecked")
    private Map<Item, ArmourTemperatureTable.Entry> tableField(Map<Item, ArmourTemperatureTable.Entry> replacement) throws Exception {
        java.lang.reflect.Field f = ArmourTemperatureTable.class.getDeclaredField("table");
        f.setAccessible(true);
        Map<Item, ArmourTemperatureTable.Entry> old = (Map<Item, ArmourTemperatureTable.Entry>) f.get(null);
        if (replacement != null) {
            f.set(null, replacement);
        }
        return old;
    }

    /** Chainmail re-declared as a BRIDGE set (no LSO data for it): stand-in for cindrite / phoenix (warm) or rimerite (cool). */
    private void declareChainmail(ArmourTemperatureTable.Lean lean, float c, float ch, float l, float b, float[] unused) throws Exception {
        Map<Item, ArmourTemperatureTable.Entry> copy = new java.util.HashMap<>(tableField(null));
        Item[] items = {Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS};
        float[] prot = {c, ch, l, b};
        for (int i = 0; i < 4; i++) {
            copy.put(items[i], new ArmourTemperatureTable.Entry(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(items[i]), lean,
                    ArmourTemperatureTable.Kind.THEMED, "minecraft", null, SLOTS[i], prot[i]));
        }
        tableField(copy);
    }

    private float[] trajectory(TemperatureCapability cap, float body, float env, int steps) throws Exception {
        float[] out = new float[steps];
        float b = body;
        for (int i = 0; i < steps; i++) {
            b = step(cap, b, finalTarget(env));
            out[i] = b;
        }
        return out;
    }

    private void swapChecks() throws Exception {
        TemperatureCapability cap = CapabilityUtil.getTempCapability(player);
        Map<Item, ArmourTemperatureTable.Entry> original = tableField(null);
        try {
            // warm sets: a bridge-data set (chainmail declared warm, cold 6 like cindrite) and LSO's own snow set (lso_shipped on)
            String[] warmNames = {"warm bridge set (chainmail as cindrite stand-in)", "LSO snow set (LSO data, lso_shipped)"};
            for (int w = 0; w < 2; w++) {
                for (float[] sc : new float[][] {{36.0f, 42.0f}, {36.0f, 34.0f}, {38.0f, 45.0f}}) {
                    float start = sc[0], env = sc[1];
                    tableField(new java.util.HashMap<>(original));
                    wear(null, null, null, null);
                    float[] naked = trajectory(cap, start, env, 12);
                    if (w == 0) {
                        declareChainmail(ArmourTemperatureTable.Lean.WARM, 1.5f, 2.5f, 1.5f, 0.5f, null);
                    }
                    // body already in heat stroke, then the set goes on, with NO reset of the body temperature
                    cap.setTemperatureLevel(start);
                    if (w == 0) {
                        wearSet("chainmail");
                    } else {
                        wearRegistered("legendarysurvivaloverhaul", "snow");
                    }
                    check(warmNames[w] + ": wearing it does not change the body temperature (start " + start + ", env " + env + ")", near(cap.getTemperatureLevel(), start));
                    float[] worn = trajectory(cap, start, env, 12);
                    boolean never = true;
                    for (int i = 0; i < naked.length; i++) {
                        never &= worn[i] >= naked[i] - 1e-3f;
                    }
                    check(warmNames[w] + " in heat stroke (body " + start + ", env " + env + "): never cooler than bare at any step (worn " + worn[11] + " vs bare " + naked[11] + ")", never);
                    if (env > start) {
                        check(warmNames[w] + " in heat stroke rising (env " + env + "): hotter than bare after 12 steps (" + worn[11] + " vs " + naked[11] + ")", worn[11] > naked[11] + 0.01f);
                    }
                }
                // frostbite: the warm set must not be colder than bare, and must not reset the body
                for (float[] sc : new float[][] {{4.0f, -10.0f}, {4.0f, 10.0f}}) {
                    tableField(new java.util.HashMap<>(original));
                    wear(null, null, null, null);
                    float[] naked = trajectory(cap, sc[0], sc[1], 12);
                    if (w == 0) {
                        declareChainmail(ArmourTemperatureTable.Lean.WARM, 1.5f, 2.5f, 1.5f, 0.5f, null);
                    }
                    cap.setTemperatureLevel(sc[0]);
                    if (w == 0) {
                        wearSet("chainmail");
                    } else {
                        wearRegistered("legendarysurvivaloverhaul", "snow");
                    }
                    check(warmNames[w] + ": wearing at frostbite does not change the body temperature", near(cap.getTemperatureLevel(), sc[0]));
                    float[] worn = trajectory(cap, sc[0], sc[1], 12);
                    check(warmNames[w] + " at frostbite (body " + sc[0] + ", env " + sc[1] + "): never colder than bare (worn " + worn[11] + " vs bare " + naked[11] + ")", worn[11] >= naked[11] - 1e-3f);
                }
            }
            // cool sets: mirror image. Bridge cool set (chainmail as rimerite stand-in), LSO desert set (lso_shipped), iron (vanilla_metals)
            String[] coolNames = {"cool bridge set (chainmail as rimerite stand-in)", "LSO desert set (LSO data, lso_shipped)", "iron (vanilla_metals)"};
            for (int c = 0; c < 3; c++) {
                for (float[] sc : new float[][] {{4.0f, -10.0f}, {4.0f, 2.0f}, {2.0f, -20.0f}}) {
                    float start = sc[0], env = sc[1];
                    tableField(new java.util.HashMap<>(original));
                    wear(null, null, null, null);
                    float[] naked = trajectory(cap, start, env, 12);
                    if (c == 0) {
                        declareChainmail(ArmourTemperatureTable.Lean.COOL, 1.0f, 2.0f, 1.5f, 0.5f, null);
                    }
                    cap.setTemperatureLevel(start);
                    if (c == 0) {
                        wearSet("chainmail");
                    } else if (c == 1) {
                        wearRegistered("legendarysurvivaloverhaul", "desert");
                    } else {
                        wearSet("iron");
                    }
                    check(coolNames[c] + ": wearing it at frostbite does not change the body temperature", near(cap.getTemperatureLevel(), start));
                    float[] worn = trajectory(cap, start, env, 12);
                    boolean never = true;
                    for (int i = 0; i < naked.length; i++) {
                        never &= worn[i] <= naked[i] + 1e-3f;
                    }
                    check(coolNames[c] + " at frostbite (body " + start + ", env " + env + "): never warmer than bare at any step (worn " + worn[11] + " vs bare " + naked[11] + ")", never);
                }
                // heat: a cool set is allowed to be cooler than bare (that is its protection) and must never be hotter
                for (float[] sc : new float[][] {{36.0f, 42.0f}, {36.0f, 34.0f}}) {
                    tableField(new java.util.HashMap<>(original));
                    wear(null, null, null, null);
                    float[] naked = trajectory(cap, sc[0], sc[1], 12);
                    if (c == 0) {
                        declareChainmail(ArmourTemperatureTable.Lean.COOL, 1.0f, 2.0f, 1.5f, 0.5f, null);
                    }
                    cap.setTemperatureLevel(sc[0]);
                    if (c == 0) {
                        wearSet("chainmail");
                    } else if (c == 1) {
                        wearRegistered("legendarysurvivaloverhaul", "desert");
                    } else {
                        wearSet("iron");
                    }
                    float[] worn = trajectory(cap, sc[0], sc[1], 12);
                    boolean never = true;
                    for (int i = 0; i < naked.length; i++) {
                        never &= worn[i] <= naked[i] + 1e-3f;
                    }
                    check(coolNames[c] + " in heat stroke (body " + sc[0] + ", env " + sc[1] + "): never hotter than bare (cool protection; worn " + worn[11] + " vs bare " + naked[11] + ")", never);
                }
            }
            info.append("swapChecks=ok ");
        } finally {
            tableField(original);
            wear(null, null, null, null);
        }
    }

    /** Baseline of the same call with the bridge switched off, for comparisons that must not change. */
    private float step2(TemperatureCapability cap, float before, float dest) throws Exception {
        boolean off = LsoArmourTemperatureConfig.runtimeOff;
        LsoArmourTemperatureConfig.runtimeOff = true;
        try {
            return step(cap, before, dest);
        } finally {
            LsoArmourTemperatureConfig.runtimeOff = off;
        }
    }
}
