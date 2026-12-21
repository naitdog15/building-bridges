package com.temog.notminelegacy.buildingbridges.client.configui;

import com.mojang.logging.LogUtils;
import com.temog.notminelegacy.buildingbridges.BuildingBridges;
import com.temog.notminelegacy.buildingbridges.client.configui.widget.IconButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.List;

/**
 * Adds the Building Bridges icon button to the title and pause screens, and opens the bridge list on the key
 * mapping. FORGE bus, client only.
 */
@Mod.EventBusSubscriber(modid = BuildingBridges.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ConfigUiScreenButtons {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String ICON_ITEM = "minecraft:scaffolding";
    private static final int SIZE = 20, STEP = 24, MAX_SHIFTS = 3;

    private ConfigUiScreenButtons() {}

    @SubscribeEvent
    public static void onScreenInit(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();
        try {
            if (screen instanceof TitleScreen) {
                place(event, screen, "menu.singleplayer", true);
            } else if (screen instanceof PauseScreen) {
                // 1.20.1 has no public "shows pause menu" accessor. The F3+Esc pause variant has no
                // "Return to game" button, so a missing anchor means "do not add the button".
                place(event, screen, "menu.returnToGame", false);
            }
        } catch (RuntimeException e) {
            LOG.warn("[BuildingBridges] could not add the config button to {}", screen.getClass().getSimpleName(), e);
        }
    }

    private static void place(ScreenEvent.Init.Post event, Screen screen, String anchorKey, boolean cornerFallback) {
        List<GuiEventListener> listeners = event.getListenersList();
        AbstractWidget anchor = findByKey(listeners, anchorKey);
        int x, y;
        if (anchor != null) {
            x = anchor.getX() - STEP;
            y = anchor.getY();
            // Another mod may already sit left of the anchor; step further left, else use the corner.
            int shifts = 0;
            while (occupied(listeners, x, y) && shifts < MAX_SHIFTS) {
                x -= STEP;
                shifts++;
            }
            if (x < 0 || occupied(listeners, x, y)) {
                x = 4;
                y = 4;
            }
        } else if (cornerFallback) {
            x = 4;
            y = 4;
        } else {
            return;
        }
        Component tip = ConfigUiText.tr("buildingbridges.configui.list.title", "Building Bridges");
        event.addListener(IconButton.item(x, y, ICON_ITEM, tip,
                b -> Minecraft.getInstance().setScreen(new BridgeListScreen(screen))));
    }

    private static AbstractWidget findByKey(List<GuiEventListener> listeners, String key) {
        for (GuiEventListener l : listeners) {
            if (l instanceof Button w && w.getMessage() != null
                    && w.getMessage().getContents() instanceof TranslatableContents tc && key.equals(tc.getKey())) {
                return w;
            }
        }
        return null;
    }

    private static boolean occupied(List<GuiEventListener> listeners, int x, int y) {
        for (GuiEventListener l : listeners) {
            if (l instanceof AbstractWidget w && w.visible) {
                boolean overlapX = x < w.getX() + w.getWidth() && x + SIZE > w.getX();
                boolean overlapY = y < w.getY() + w.getHeight() && y + SIZE > w.getY();
                if (overlapX && overlapY) return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (ConfigUiKeys.OPEN.consumeClick()) {
            if (mc.screen == null) mc.setScreen(new BridgeListScreen(null));
        }
    }
}
