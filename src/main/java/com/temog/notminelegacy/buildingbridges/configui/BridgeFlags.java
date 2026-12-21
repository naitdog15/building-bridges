package com.temog.notminelegacy.buildingbridges.configui;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import net.minecraftforge.common.ForgeConfigSpec;
import java.util.function.Supplier;
public final class BridgeFlags {
    private BridgeFlags() {
    }
    public static boolean isOn(ForgeConfigSpec spec,ForgeConfigSpec.BooleanValue v) {
        return isOn(spec,v,true);
    }
    public static boolean isOn(ForgeConfigSpec spec,ForgeConfigSpec.BooleanValue v,boolean whenNotLoaded) {
        try {
            return spec!=null&&spec.isLoaded()?v.get():whenNotLoaded;
        }
        catch(RuntimeException ex) {
            return whenNotLoaded;
        }
    }
    public static boolean isOnMirrored(String fileName,ForgeConfigSpec spec,ForgeConfigSpec.BooleanValue v) {
        try {
            Object value=mirrored(new KeyRef("spec:"+fileName,v.getPath()),()->isOn(spec,v),v.getDefault());
            return value instanceof Boolean b?b:v.getDefault();
        }
        catch(RuntimeException ex) {
            return true;
        }
    }
    public static Object mirrored(KeyRef key,Supplier<Object> local,Object def) {
        return switch(ServerValueMirror.readiness()) {
            case LOCAL->local.get();
            case AWAITING->def;
            case READY->ServerValueMirror.get(key).orElse(def);
        };
    }
    public static boolean latchedOrMirrored(String latchId,String fileName,ForgeConfigSpec spec,ForgeConfigSpec.BooleanValue v) {
        if(ServerValueMirror.readiness()==ServerValueMirror.Readiness.LOCAL)return BridgeLatches.active(latchId).orElseGet(()->isOn(spec,v));
        return ServerValueMirror.latch(latchId).orElseGet(()->isOnMirrored(fileName,spec,v));
    }
}
