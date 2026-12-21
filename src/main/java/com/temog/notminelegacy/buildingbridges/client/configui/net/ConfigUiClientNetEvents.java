package com.temog.notminelegacy.buildingbridges.client.configui.net;
import com.temog.notminelegacy.buildingbridges.configui.ServerValueMirror;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid = "buildingbridges", bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ConfigUiClientNetEvents {
    private ConfigUiClientNetEvents() {}
    @SubscribeEvent public static void login(ClientPlayerNetworkEvent.LoggingIn event) {
        if (!Minecraft.getInstance().isLocalServer()) ServerValueMirror.awaitRemote();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { ServerValueMirror.clear(); ClientConfigNet.disconnect(); }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) { if (event.phase == TickEvent.Phase.END) ClientConfigNet.tick(); }
}
