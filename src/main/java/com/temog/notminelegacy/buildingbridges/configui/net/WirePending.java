package com.temog.notminelegacy.buildingbridges.configui.net;
import com.temog.notminelegacy.buildingbridges.configui.model.ApplyTiming;
import java.util.Objects;
public record WirePending(WireKey key, ApplyTiming timing) {
    public WirePending { Objects.requireNonNull(key); Objects.requireNonNull(timing); }
}
