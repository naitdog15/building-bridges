package com.temog.notminelegacy.buildingbridges.compat.wildscapes;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.config.NecklaceDrainConfig;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.server.ServerStartedEvent;

import org.slf4j.Logger;

/**
 * Dev self-test, inert unless the environment variable BB_NECKLACE_SELFTEST is set. Runs once the dedicated server has
 * started: fake players hold a real Illusionist Necklace and sneak, every tick calls Wildscapes' own onPlayerTick (by
 * reflection) and then this module's tick, and the durability that results is checked. Prints one "BBNECKLACE-RESULT" line
 * and stops the server. Never active in a normal install.
 */
public final class NecklaceSelfTest {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX = 432;

    private final MinecraftServer server;
    private final NecklaceDrainBridge bridge = new NecklaceDrainBridge();
    private final List<String> fails = new ArrayList<>();
    private final StringBuilder notes = new StringBuilder();
    private Method wildscapesTick;
    private Item necklaceItem;

    private NecklaceSelfTest(MinecraftServer server) {
        this.server = server;
    }

    /** Called from BuildingBridges' constructor when Wildscapes is loaded. */
    public static void register() {
        String mode = System.getenv("BB_NECKLACE_SELFTEST");
        if (mode == null || mode.isBlank()) return;
        LOGGER.warn("[BuildingBridges] NECKLACE SELF-TEST ACTIVE: {}", mode);
        MinecraftForge.EVENT_BUS.addListener((ServerStartedEvent e) -> new NecklaceSelfTest(e.getServer()).run(mode.trim()));
    }

    private void run(String mode) {
        String result;
        try {
            result = execute();
        } catch (Throwable t) {
            LOGGER.error("necklace self-test crashed", t);
            result = "FAIL crashed " + t;
        }
        LOGGER.warn("BBNECKLACE-RESULT {} {}", mode, result);
        server.halt(false);
    }

    private String execute() throws Exception {
        necklaceItem = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(NecklaceDrainBridge.NECKLACE_ID);
        if (necklaceItem == null || necklaceItem == net.minecraft.world.item.Items.AIR) return "FAIL necklace item missing";
        Class<?> intangibility = Class.forName("com.wildscapes.effect.Intangibility");
        wildscapesTick = intangibility.getMethod("onPlayerTick", Entity.class);
        ItemStack probe = new ItemStack(necklaceItem);
        if (probe.getMaxDamage() != MAX) fails.add("necklace max damage " + probe.getMaxDamage() + " (expected " + MAX + ")");

        curve();
        breaks();
        gameModes();
        hands();
        floor();
        unbreaking();
        disabled();

        return (fails.isEmpty() ? "PASS" : "FAIL " + fails) + " " + notes.toString().trim();
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private ServerPlayer fake(String name) {
        ServerPlayer p = FakePlayerFactory.get(server.overworld(), new GameProfile(UUID.nameUUIDFromBytes(("bbn-" + name).getBytes()), "bbn-" + name));
        p.setShiftKeyDown(false);
        return p;
    }

    private ItemStack fresh(int damage) {
        ItemStack s = new ItemStack(necklaceItem);
        s.setDamageValue(damage);
        return s;
    }

    /** One server tick: Wildscapes' own handler first, then this module's. */
    private void tick(ServerPlayer p, boolean sneak) throws Exception {
        p.setShiftKeyDown(sneak);
        wildscapesTick.invoke(null, p);
        bridge.tick(p);
    }

    private void ticks(ServerPlayer p, boolean sneak, int n) throws Exception {
        for (int i = 0; i < n; i++) tick(p, sneak);
    }

    private static int seconds(int s) { return s * 20; }

    private void expect(String name, long actual, long expected) {
        if (actual != expected) fails.add(name + " got " + actual + " want " + expected);
    }

    // ---- scenarios --------------------------------------------------------------------------------------------

    /** Cumulative cost from a fresh necklace: owner's table. */
    private void curve() throws Exception {
        ServerPlayer p = fake("curve");
        p.setItemInHand(InteractionHand.MAIN_HAND, fresh(0));
        ItemStack n = p.getMainHandItem();
        int[][] table = {{1, 8}, {8, 24}, {16, 48}, {24, 80}, {32, 120}, {40, 168}, {48, 224}, {56, 288}, {60, 320}};
        int done = 0;
        for (int[] row : table) {
            int target = row[0] == 1 ? 1 : seconds(row[0]);
            ticks(p, true, target - done);
            done = target;
            expect("cumulative at " + (row[0] == 1 ? "tick 1" : row[0] + "s"), n.getDamageValue(), row[1]);
        }
        // keep going to the floor: a necklace runs out by about 74 s and then stops (never breaks)
        int guard = 0;
        while (n.getDamageValue() < MAX - 1 && guard++ < seconds(200)) tick(p, true);
        int total = done + guard;
        notes.append("floorSeconds=").append(total / 20.0).append(' ');
        expect("reaches max-1", n.getDamageValue(), MAX - 1);
        if (p.getMainHandItem().isEmpty()) fails.add("necklace broke");
        int before = n.getDamageValue();
        ticks(p, true, seconds(10));
        expect("stays at max-1 once spent", n.getDamageValue(), before);
        if (total < seconds(72) || total > seconds(76)) fails.add("floor reached at " + total / 20.0 + " s (expected about 74)");
    }

    /** A 6 s break resets the streak; a 4 s break keeps it but pays the activation cost again. */
    private void breaks() throws Exception {
        ServerPlayer p = fake("break6");
        p.setItemInHand(InteractionHand.MAIN_HAND, fresh(0));
        ItemStack n = p.getMainHandItem();
        ticks(p, true, seconds(20));
        int atBreak = n.getDamageValue();
        ticks(p, false, seconds(6));
        expect("no drain while not sneaking", n.getDamageValue(), atBreak);
        if (p.getPersistentData().contains(NecklaceDrainBridge.KEY)) fails.add("state not cleared after a 6 s break");
        ticks(p, true, seconds(1));
        expect("after a 6 s break: activation 8 + 1 extra + 1 own", n.getDamageValue() - atBreak, 10);

        ServerPlayer q = fake("break4");
        q.setItemInHand(InteractionHand.MAIN_HAND, fresh(0));
        ItemStack m = q.getMainHandItem();
        ticks(q, true, seconds(20));
        int before = m.getDamageValue();
        ticks(q, false, seconds(4));
        ticks(q, true, seconds(1));
        expect("after a 4 s break: activation 8 + 3 extra (second 21) + 1 own", m.getDamageValue() - before, 12);
    }

    private void gameModes() throws Exception {
        ServerPlayer c = fake("creative");
        c.setItemInHand(InteractionHand.MAIN_HAND, fresh(0));
        c.getAbilities().instabuild = true;
        ticks(c, true, seconds(60));
        expect("creative takes no drain at all", c.getMainHandItem().getDamageValue(), 0);
        c.getAbilities().instabuild = false;

        ServerPlayer s = fake("spectator");
        s.setItemInHand(InteractionHand.MAIN_HAND, fresh(0));
        boolean switched;
        try {
            s.gameMode.changeGameModeForPlayer(GameType.SPECTATOR);
            switched = s.isSpectator();
        } catch (Throwable t) {
            switched = false;
        }
        if (!switched) {
            notes.append("spectator=SKIPPED ");
            return;
        }
        // only this module's handler: Wildscapes itself does charge a spectator, this module must not add to it
        for (int i = 0; i < seconds(30); i++) {
            s.setShiftKeyDown(true);
            bridge.tick(s);
        }
        expect("spectator takes no extra drain", s.getMainHandItem().getDamageValue(), 0);
        s.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
    }

    /** Main vs off hand: this module drains the stack Wildscapes drains. */
    private void hands() throws Exception {
        ServerPlayer off = fake("offhand");
        off.setItemInHand(InteractionHand.OFF_HAND, fresh(0));
        ticks(off, true, seconds(8));
        expect("off hand only: off hand drained", off.getOffhandItem().getDamageValue(), 24);

        ServerPlayer both = fake("bothhands");
        both.setItemInHand(InteractionHand.MAIN_HAND, fresh(0));
        both.setItemInHand(InteractionHand.OFF_HAND, fresh(0));
        ticks(both, true, seconds(8));
        expect("both hands: main drained", both.getMainHandItem().getDamageValue(), 24);
        expect("both hands: off hand untouched", both.getOffhandItem().getDamageValue(), 0);

        ServerPlayer spent = fake("spentmain");
        spent.setItemInHand(InteractionHand.MAIN_HAND, fresh(MAX - 1));
        spent.setItemInHand(InteractionHand.OFF_HAND, fresh(0));
        ticks(spent, true, seconds(8));
        expect("spent main: main untouched", spent.getMainHandItem().getDamageValue(), MAX - 1);
        expect("spent main: off hand drained", spent.getOffhandItem().getDamageValue(), 24);
    }

    /** Never below max-1, never breaks, from any starting wear. */
    private void floor() throws Exception {
        ServerPlayer p = fake("floor");
        p.setItemInHand(InteractionHand.MAIN_HAND, fresh(MAX - 6));
        ticks(p, true, seconds(30));
        ItemStack n = p.getMainHandItem();
        if (n.isEmpty()) {
            fails.add("necklace broke near the floor");
            return;
        }
        expect("near the floor stops at max-1", n.getDamageValue(), MAX - 1);
    }

    /** The extra damage goes through hurtAndBreak, so Unbreaking applies. */
    private void unbreaking() throws Exception {
        ServerPlayer p = fake("unbreaking");
        ItemStack n = fresh(0);
        n.enchant(Enchantments.UNBREAKING, 3);
        p.setItemInHand(InteractionHand.MAIN_HAND, n);
        ticks(p, true, seconds(60));
        int d = p.getMainHandItem().getDamageValue();
        notes.append("unbreaking3_60s=").append(d).append(' ');
        if (d < 40 || d > 200) fails.add("Unbreaking III took " + d + " in 60 s (plain is 320)");
    }

    /** Enabled = false leaves only Wildscapes' own 1 per second. */
    private void disabled() throws Exception {
        boolean was = NecklaceDrainConfig.ENABLED.get();
        try {
            NecklaceDrainConfig.ENABLED.set(false);
        } catch (Throwable t) {
            notes.append("disabled=SKIPPED ");
            return;
        }
        try {
            ServerPlayer p = fake("disabled");
            p.setItemInHand(InteractionHand.MAIN_HAND, fresh(0));
            ticks(p, true, seconds(10));
            expect("disabled: Wildscapes' own 1/s only", p.getMainHandItem().getDamageValue(), 10);
        } finally {
            NecklaceDrainConfig.ENABLED.set(was);
        }
    }
}
