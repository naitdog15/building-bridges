package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public final class BridgeSwitch {
    private BridgeSwitch() {
    }
    public static boolean canToggle(BridgeDef d) {
        return d.master().mode()!=MasterMode.NONE&&!d.isInfoOnly();
    }
    public static MasterState state(BridgeDef d,ValueSource v) {
        if(!canToggle(d))return MasterState.NONE;
        boolean on=true,off=true;
        for(MasterKey k:d.master().keys()) {
            Object val=v.get(k.key());
            if(val==null)return MasterState.UNAVAILABLE;
            on&=ConfigValues.same(val,k.onValue());
            off&=ConfigValues.same(val,k.offValue());
        }
        return on?MasterState.ON:off?MasterState.OFF:MasterState.MIXED;
    }
    public static List<ConfigEdit> setEdits(BridgeDef d,boolean on,ValueSource current) {
        if(!canToggle(d))return List.of();
        return d.master().keys().stream().map(k->new ConfigEdit(k.key(),on?k.onValue():k.offValue(),current.get(k.key()))).toList();
    }
    public static MasterView view(BridgeDef d,ValueSource configured,Optional<Boolean> effectiveActive,Set<PendingAction> pending) {
        MasterState c=state(d,configured),e=c;
        if(d.latchId()!=null)e=effectiveActive.map(v->v?MasterState.ON:MasterState.OFF).orElse(MasterState.UNAVAILABLE);
        else if(pending.stream().anyMatch(p->d.master().keys().stream().anyMatch(k->k.key().equals(p.key())))) {
            e=d.master().mode()==MasterMode.ALL_OF?MasterState.MIXED:c==MasterState.ON?MasterState.OFF:c==MasterState.OFF?MasterState.ON:c;
        }
        return new MasterView(c,e,c!=e,!d.lastingEffects().isEmpty());
    }
}
