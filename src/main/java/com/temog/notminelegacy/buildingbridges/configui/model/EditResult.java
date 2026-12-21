package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public record EditResult(SubmitStatus status,List<EditError> errors,List<KeyRef> applied,Set<PendingAction> actions,ApplyTiming worstTiming) {
    public EditResult {
        Objects.requireNonNull(status);
        errors=List.copyOf(errors);
        applied=List.copyOf(applied);
        actions=Collections.unmodifiableSet(new LinkedHashSet<>(actions));
        Objects.requireNonNull(worstTiming);
    }
    public boolean ok() {
        return status==SubmitStatus.APPLIED;
    }
    public static EditResult rejected(EditError.Code c,String detail) {
        return rejected(List.of(new EditError(null,c,detail)));
    }
    public static EditResult rejected(List<EditError> errors) {
        return new EditResult(SubmitStatus.REJECTED,errors,List.of(),Set.of(),ApplyTiming.LIVE);
    }
    public static EditResult merge(EditResult local,EditResult remote) {
        List<EditError> e=new ArrayList<>(local.errors);
        e.addAll(remote.errors);
        List<KeyRef> a=new ArrayList<>(local.applied);
        a.addAll(remote.applied);
        Set<PendingAction> p=new LinkedHashSet<>(local.actions);
        p.addAll(remote.actions);
        SubmitStatus s=local.status==remote.status?local.status:SubmitStatus.PARTIAL;
        return new EditResult(s,e,a,p,ApplyTiming.worst(local.worstTiming,remote.worstTiming));
    }
}
