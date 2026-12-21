package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
import java.util.function.Function;
public final class EditApplier {
    private EditApplier() {
    }
    public record Outcome(SubmitStatus status,List<KeyRef> applied,List<EditError> errors) {
        public Outcome {
            Objects.requireNonNull(status);
            applied=List.copyOf(applied);
            errors=List.copyOf(errors);
        }
    }
    public static Outcome apply(List<PreparedEdit> edits,Function<String,WritableStore> stores) {
        LinkedHashMap<String,List<PreparedEdit>> grouped=new LinkedHashMap<>();
        Set<KeyRef> seen=new HashSet<>();
        for(PreparedEdit e:edits) {
            if(!seen.add(e.key()))return new Outcome(SubmitStatus.REJECTED,List.of(),List.of(new EditError(e.key(),EditError.Code.DUPLICATE_KEY,null)));
            grouped.computeIfAbsent(e.key().storeId(),s->new ArrayList<>()).add(e);
        }
        Map<String,WritableStore> resolved=new LinkedHashMap<>();
        for(String id:grouped.keySet()) {
            WritableStore s=stores.apply(id);
            if(s==null)return new Outcome(SubmitStatus.REJECTED,List.of(),List.of(new EditError(null,EditError.Code.UNKNOWN_STORE,id)));
            resolved.put(id,s);
        }
        List<String> written=new ArrayList<>();
        List<EditError> errors=new ArrayList<>();
        for(var group:grouped.entrySet()) {
            try {
                resolved.get(group.getKey()).write(values(group.getValue(),false));
                written.add(group.getKey());
            }
            catch(ConfigWriteException|RuntimeException failure) {
                errors.add(new EditError(null,EditError.Code.SAVE_FAILED,failure.getMessage()));
                // Paths a store reports as left changed count as applied even if a read says otherwise
                // (for example, restored in memory but the autosave failed).
                LinkedHashSet<KeyRef> left=new LinkedHashSet<>(leftChanged(group.getKey(),failure));
                Collections.reverse(written);
                for(String id:written)try {
                    resolved.get(id).write(values(grouped.get(id),true));
                }
                catch(ConfigWriteException|RuntimeException rollback) {
                    left.addAll(leftChanged(id,rollback));
                }
                LinkedHashSet<KeyRef> union=new LinkedHashSet<>();
                for(PreparedEdit e:edits)if(left.contains(e.key()))union.add(e.key());
                union.addAll(differences(edits,resolved));
                List<KeyRef> applied=List.copyOf(union);
                for(KeyRef k:applied)errors.add(new EditError(k,EditError.Code.ROLLBACK_FAILED,"Value could not be restored"));
                return new Outcome(applied.isEmpty()?SubmitStatus.REJECTED:SubmitStatus.PARTIAL,applied,errors);
            }
        }
        return new Outcome(SubmitStatus.APPLIED,differences(edits,resolved),List.of());
    }
    private static List<KeyRef> leftChanged(String storeId,Throwable failure) {
        if(!(failure instanceof ConfigWriteException w))return List.of();
        List<KeyRef> out=new ArrayList<>();
        for(List<String> path:w.leftChanged())out.add(new KeyRef(storeId,path));
        return out;
    }
    private static LinkedHashMap<List<String>,Object> values(List<PreparedEdit> edits,boolean old) {
        LinkedHashMap<List<String>,Object> m=new LinkedHashMap<>();
        for(PreparedEdit e:edits)m.put(e.key().path(),old?e.oldValue():e.newValue());
        return m;
    }
    private static List<KeyRef> differences(List<PreparedEdit> edits,Map<String,WritableStore> stores) {
        List<KeyRef> out=new ArrayList<>();
        for(PreparedEdit e:edits) {
            boolean changed;
            try {
                changed=!ConfigValues.same(e.oldValue(),stores.get(e.key().storeId()).read(e.key().path()));
            }
            catch(RuntimeException ex) {
                changed=true;
            }
            if(changed)out.add(e.key());
        }
        return List.copyOf(out);
    }
}
