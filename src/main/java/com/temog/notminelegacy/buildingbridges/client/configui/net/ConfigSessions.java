package com.temog.notminelegacy.buildingbridges.client.configui.net;
import com.temog.notminelegacy.buildingbridges.configui.ConfigSession;
import com.temog.notminelegacy.buildingbridges.configui.model.SessionMode;
import net.minecraft.client.Minecraft;
public final class ConfigSessions {
    private ConfigSessions() {}
    public static ConfigSession open() {
        var mc = Minecraft.getInstance();
        SessionMode mode = mc.level == null && mc.getConnection() == null ? SessionMode.DIRECT
                : mc.hasSingleplayerServer() ? SessionMode.INTEGRATED : SessionMode.REMOTE;
        return new ClientConfigSession(mode);
    }
}
