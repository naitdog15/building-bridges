package com.temog.notminelegacy.buildingbridges.compat.meteors.rites;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Confirms a paid ONMM variant rite from Oh No, More Meteors!'s CraterBuiltEvent (posted after its crater is built,
 * inside the impact call). Without that event class (ONMM absent or older), {@link #LIVE} stays false and the queue
 * keeps its older rule: a finished takeover counts as the result. BB has no compile
 * dependency on ONMM, so the event is reached by reflection.
 */
public final class MeteorRiteOnmmAck {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final String EVENT_CLASS = "com.temog.notminelegacy.ohnomoremeteors.meteor.CraterBuiltEvent";

    /** True once the listener is registered: an ONMM variant impact must then be confirmed by the event. */
    static volatile boolean LIVE;

    private MeteorRiteOnmmAck() {}

    static void registerIfPresent() {
        try {
            if (!ModList.get().isLoaded("ohnomoremeteors")) return;
            Class<?> type = Class.forName(EVENT_CLASS, false, MeteorRiteOnmmAck.class.getClassLoader());
            if (!Event.class.isAssignableFrom(type)) return;
            Method level = type.getMethod("level");
            Method meteor = type.getMethod("meteor");
            Method centre = type.getMethod("centre");
            Method variantId = type.getMethod("variantId");
            Method blocks = type.getMethod("blocksWritten");
            register(type.asSubclass(Event.class), e -> onCraterBuilt(e, level, meteor, centre, variantId, blocks));
            LIVE = true;
        } catch (ClassNotFoundException | NoSuchMethodException e) {
            LOGGER.info("[BuildingBridges] meteor rites: ONMM has no CraterBuiltEvent; variant rites count a finished impact as delivered");
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rites: could not listen for ONMM CraterBuiltEvent", t);
        }
    }

    private static <T extends Event> void register(Class<T> type, Consumer<Event> handler) {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, type, handler::accept);
    }

    private static void onCraterBuilt(Event event, Method level, Method meteor, Method centre, Method variantId, Method blocks) {
        try {
            if (!(level.invoke(event) instanceof ServerLevel lvl)) return;
            if (!(meteor.invoke(event) instanceof Entity m)) return;
            MeteorRiteProvenance prov = MeteorRiteProvenance.read(m);
            if (prov == null) return;
            MeteorRiteDeliveryData data = MeteorRiteDeliveryData.get(lvl.getServer());
            MeteorRiteDelivery d = data.byId(prov.delivery());
            if (d == null || d.isSkyStone()) return;
            if (d.state != MeteorRiteDelivery.State.IMPACT && d.state != MeteorRiteDelivery.State.SPAWNED) return;
            d.awaitCrater = false;
            Object at = centre.invoke(event);
            String where = at instanceof BlockPos p ? p.toShortString() : String.valueOf(at);
            MeteorRiteQueue.delivered(lvl, d.id, variantId.invoke(event) + " crater built at " + where
                    + " (" + blocks.invoke(event) + " blocks)");
        } catch (Throwable t) {
            LOGGER.warn("[BuildingBridges] meteor rite: CraterBuiltEvent handling failed", t);
        }
    }
}
