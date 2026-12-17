package com.temog.notminelegacy.buildingbridges.compat.nuclear.weave;

import java.util.function.Consumer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;

/**
 * Subscribes to Oh No, More Meteors!' events without a compile dependency: the classes are looked up by name and the
 * listeners registered on the Forge bus by class. They count the events and pass them to {@link VeyriteGear}.
 */
final class OnmmEvents {
    private static final Logger LOGGER = LogManager.getLogger("BuildingBridges/Weave");
    private static final String PKG = "com.temog.notminelegacy.ohnomoremeteors.veyrite.";
    static volatile int shellProcsSeen;
    static volatile int woundStacksSeen;
    private static boolean done;

    private OnmmEvents() {}

    static synchronized void subscribe() {
        if (done) {
            return;
        }
        done = true;
        listen(PKG + "RadiationShellProcEvent", e -> {
            shellProcsSeen++;
            VeyriteGear.onShellProc(e);
        });
        listen(PKG + "RadiantWoundStackEvent", e -> {
            woundStacksSeen++;
            VeyriteGear.onWoundStack(e);
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void listen(String className, Consumer<Event> consumer) {
        try {
            Class<?> type = Class.forName(className);
            MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, (Class) type, (Consumer) consumer);
        } catch (Throwable t) {
            LOGGER.info("{} not found in this Oh No, More Meteors! build; its listener is skipped", className);
        }
    }
}
