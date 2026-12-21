package com.temog.notminelegacy.buildingbridges.configui;
import com.temog.notminelegacy.buildingbridges.configui.catalog.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import java.util.*;
public final class ConfigUiBootstrap {
    private static boolean registered;
    private ConfigUiBootstrap() {
    }
    public static synchronized void onModConstruct(IEventBus modBus) {
        Objects.requireNonNull(modBus);
        if(registered)return;
        Set<String> files=new HashSet<>();
        for(BridgeCatalogPart part:BridgeCatalog.parts())for(NewSpec spec:part.newSpecs()) {
            if(!files.add(spec.fileName()))throw new IllegalStateException("Duplicate new config spec: "+spec.fileName());
            ModLoadingContext.get().registerConfig(spec.type(),spec.spec(),spec.fileName());
        }
        registered=true;
    }
}
