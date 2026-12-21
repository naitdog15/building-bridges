package com.temog.notminelegacy.buildingbridges.configui.net;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
@Mod.EventBusSubscriber(modid = "buildingbridges", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ConfigUiModEvents {
    private static final java.util.concurrent.atomic.AtomicInteger SELF_WRITES = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile long selfWriteUntil;
    private ConfigUiModEvents() {}
    /** Marks that our own config write is in progress; its file-watcher reload echo is ignored. Thread-safe. */
    public static void beginSelfWrite() { SELF_WRITES.incrementAndGet(); }
    public static void endSelfWrite() { selfWriteUntil = System.currentTimeMillis() + 2000L; SELF_WRITES.decrementAndGet(); }
    private static boolean isSelfEcho() { return SELF_WRITES.get() > 0 || System.currentTimeMillis() < selfWriteUntil; }
    @SubscribeEvent public static void reloaded(ModConfigEvent.Reloading event) {
        // Watcher-thread callback: defer catalog inspection and all network work to the server tick.
        if ("buildingbridges".equals(event.getConfig().getModId()) && !isSelfEcho()) ConfigUiServerEvents.markMirrorDirty();
    }
}
