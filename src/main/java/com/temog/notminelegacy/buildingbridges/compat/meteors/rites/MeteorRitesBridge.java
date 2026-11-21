package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.InterModComms;
import net.minecraftforge.fml.event.lifecycle.InterModEnqueueEvent;

import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/**
 * Registers the meteor rite handler with Remnant Stars through InterModComms. Only JDK, Minecraft and Forge
 * types cross the boundary, so BB needs no Remnant Stars classes. Always registers when the gate is open; a
 * switched-off config is reported by the check function (so the player sees a reason, not a silent miss).
 */
public final class MeteorRitesBridge {
    private MeteorRitesBridge() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(MeteorRitesBridge::onInterModEnqueue);
        MinecraftForge.EVENT_BUS.register(MeteorRiteQueue.class);
        MeteorRiteOnmmAck.registerIfPresent();
    }

    private static void onInterModEnqueue(InterModEnqueueEvent event) {
        BiConsumer<ServerLevel, CompoundTag> handler = MeteorRiteEvents::onPayout;
        BiFunction<ServerLevel, CompoundTag, String> check = MeteorRiteEvents::check;
        InterModComms.sendTo("remnantstars", "register_ritual_event",
                () -> Map.entry(MeteorRitesGate.HANDLER_ID, handler));
        InterModComms.sendTo("remnantstars", "register_ritual_event_check",
                () -> Map.entry(MeteorRitesGate.HANDLER_ID, check));
    }
}
