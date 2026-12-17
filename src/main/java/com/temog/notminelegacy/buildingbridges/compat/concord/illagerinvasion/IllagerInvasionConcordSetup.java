package com.temog.notminelegacy.buildingbridges.compat.concord.illagerinvasion;

import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;

/** Registers the Illager Invasion illagers when both Concord and that mod are present. */
@Mod.EventBusSubscriber(modid = "buildingbridges", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class IllagerInvasionConcordSetup {

    private IllagerInvasionConcordSetup() {
    }

    @SubscribeEvent
    public static void onCommonSetup(FMLCommonSetupEvent event) {
        ModList mods = ModList.get();
        if (mods.isLoaded("nml_concord") && mods.isLoaded("illagerinvasion")) {
            // The bridge is the only class touching Concord, so it is never loaded without it.
            event.enqueueWork(() -> IllagerInvasionConcordBridge.register());
        }
    }
}
