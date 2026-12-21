package com.temog.notminelegacy.buildingbridges.configui.net;

import com.temog.notminelegacy.buildingbridges.client.configui.net.ClientConfigNet;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;
import java.util.*;
import java.util.function.Supplier;

public record ConfigEditResultPacket(int requestId, SubmitStatus status, List<EditError> errors, List<WireKey> applied,
        List<WirePending> actions, ApplyTiming worstTiming, List<StoreValuesData> stores) {
    public ConfigEditResultPacket { errors = List.copyOf(errors); applied = List.copyOf(applied); actions = List.copyOf(actions); stores = List.copyOf(stores); }
    public ConfigEditResultPacket(int requestId, EditResult result, List<StoreValuesData> stores) {
        this(requestId, result.status(), result.errors(), result.applied().stream().map(WireKey::of).toList(), ConfigUiNetwork.pending(result.actions()), result.worstTiming(), stores);
    }
    public EditResult result(SessionMode mode) {
        Set<PendingAction> pending = new LinkedHashSet<>();
        for (var action : actions) {
            PendingAction p = PendingAction.of(action.key().toKeyRef(), action.timing(), StoreSide.COMMON, mode); if (p != null) pending.add(p);
        }
        return new EditResult(status, errors, applied.stream().map(WireKey::toKeyRef).toList(), pending, worstTiming);
    }
    public static void encode(ConfigEditResultPacket p, FriendlyByteBuf b) {
        ConfigUiNetwork.encode(b, out -> {
            out.writeInt(p.requestId); WireCodec.writeVarInt(out, p.status.ordinal()); WireCodec.writeVarInt(out, p.errors.size());
            for (var error : p.errors) {
                WireCodec.writeVarInt(out, error.code().ordinal()); out.writeBoolean(error.key() != null);
                if (error.key() != null) ConfigUiNetwork.key(out, WireKey.of(error.key()));
                out.writeBoolean(error.detail() != null); if (error.detail() != null) ConfigUiNetwork.string(out, error.detail(), 256);
            }
            WireCodec.writeVarInt(out, p.applied.size()); for (var key : p.applied) ConfigUiNetwork.key(out, key);
            ConfigUiNetwork.pending(out, p.actions); WireCodec.writeVarInt(out, p.worstTiming.ordinal()); ConfigUiNetwork.stores(out, p.stores);
        });
    }
    public static ConfigEditResultPacket decode(FriendlyByteBuf b) {
        return ConfigUiNetwork.decode(b, false, (in, lim) -> {
            int id = in.readInt(); SubmitStatus status = ConfigUiNetwork.ordinal(in, SubmitStatus.values());
            int n = ConfigUiNetwork.count(in, WireLimits.MAX_VALUES, lim); List<EditError> errors = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                var code = ConfigUiNetwork.ordinal(in, EditError.Code.values()); var key = in.readBoolean() ? ConfigUiNetwork.key(in, lim).toKeyRef() : null;
                errors.add(new EditError(key, code, in.readBoolean() ? ConfigUiNetwork.string(in, 256, lim) : null));
            }
            n = ConfigUiNetwork.count(in, WireLimits.MAX_EDITS, lim); List<WireKey> applied = new ArrayList<>(n);
            for (int i = 0; i < n; i++) applied.add(ConfigUiNetwork.key(in, lim));
            return new ConfigEditResultPacket(id, status, errors, applied, ConfigUiNetwork.pending(in, lim),
                    ConfigUiNetwork.ordinal(in, ApplyTiming.values()), ConfigUiNetwork.stores(in, lim));
        });
    }
    public static void handle(ConfigEditResultPacket p, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get(); context.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientConfigNet.onEditResult(p)));
        context.setPacketHandled(true);
    }
}
