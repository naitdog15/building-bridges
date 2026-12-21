package com.temog.notminelegacy.buildingbridges.configui.net;

import com.temog.notminelegacy.buildingbridges.client.configui.net.ClientConfigNet;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

public record ConfigMirrorPacket(Map<KeyRef, Object> values, Map<String, Boolean> latches) {
    public ConfigMirrorPacket { values = Map.copyOf(values); latches = Map.copyOf(latches); }
    public static void encode(ConfigMirrorPacket p, FriendlyByteBuf b) {
        ConfigUiNetwork.encode(b, out -> {
            WireCodec.writeVarInt(out, p.values.size());
            for (var entry : p.values.entrySet()) {
                ConfigUiNetwork.key(out, WireKey.of(entry.getKey())); ConfigUiNetwork.string(out, ConfigValues.encode(entry.getValue()), WireLimits.VALUE_CHARS);
            }
            ConfigUiNetwork.flags(out, p.latches);
        });
    }
    public static ConfigMirrorPacket decode(FriendlyByteBuf b) {
        return ConfigUiNetwork.decode(b, false, (in, lim) -> {
            int n = ConfigUiNetwork.count(in, WireLimits.MAX_VALUES, lim); Map<KeyRef, Object> values = new LinkedHashMap<>(); Set<KeyRef> seen = new HashSet<>();
            for (int i = 0; i < n; i++) {
                KeyRef key = ConfigUiNetwork.key(in, lim).toKeyRef(); WireCodec.requireUnique(seen, key);
                Object value = ConfigValues.decode(ConfigUiNetwork.string(in, WireLimits.VALUE_CHARS, lim), WireLimits.MAX_LIST, WireLimits.VALUE_CHARS);
                if (value != null) values.put(key, value);
            }
            return new ConfigMirrorPacket(values, ConfigUiNetwork.flags(in, lim));
        });
    }
    public static void handle(ConfigMirrorPacket p, Supplier<NetworkEvent.Context> supplier) {
        // Immutable volatile publication; the client helper skips it on the integrated server's own player.
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientConfigNet.onMirror(p));
        supplier.get().setPacketHandled(true);
    }
}
