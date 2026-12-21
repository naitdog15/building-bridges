package com.temog.notminelegacy.buildingbridges.configui.net;

import com.temog.notminelegacy.buildingbridges.configui.model.KeyRef;
import net.minecraft.network.FriendlyByteBuf;
import io.netty.buffer.ByteBufInputStream;
import io.netty.buffer.ByteBufOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

public record WireKey(String storeId, List<String> path) {
    public WireKey { Objects.requireNonNull(storeId); path = List.copyOf(path); }
    public KeyRef toKeyRef() { return new KeyRef(storeId, path); }
    public static WireKey of(KeyRef key) { return new WireKey(key.storeId(), key.path()); }
    public void write(FriendlyByteBuf b) {
        try { WireCodec.writeKey(new ByteBufOutputStream(b), storeId, path); }
        catch (IOException e) { throw new IllegalArgumentException(e); }
    }
    public static WireKey read(FriendlyByteBuf b, WireLimits lim) {
        try { var key = WireCodec.readKey(new ByteBufInputStream(b), lim); return new WireKey(key.getKey(), key.getValue()); }
        catch (IOException e) { throw new IllegalArgumentException(e); }
    }
}
