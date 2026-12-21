package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
import java.util.function.Function;
/** A screen-owned draft; all calls belong to the screen thread. */
public final class ConfigDraft implements ValueSource {
    private final Function<KeyRef,ConfigNode> schema;
    private ValueSource base;
    private final LinkedHashMap<KeyRef,Object> pending=new LinkedHashMap<>();
    private final LinkedHashMap<KeyRef,String> raw=new LinkedHashMap<>();
    private final Deque<State> undo=new ArrayDeque<>(),redo=new ArrayDeque<>();
    /** Committed value of each edited key when it was first edited: the expected value sent on save. */
    private final LinkedHashMap<KeyRef,Object> originals=new LinkedHashMap<>();
    /** Key whose typing is being coalesced into one undo step; null after any other operation. */
    private KeyRef rawRun;
    public static final int MAX_UNDO=100;
    private record State(Map<KeyRef,Object> values,Map<KeyRef,String> text) {
    }
    public ConfigDraft(Function<KeyRef,ConfigNode> schema,ValueSource base) {
        this.schema=Objects.requireNonNull(schema);
        this.base=Objects.requireNonNull(base);
    }
    public Object get(KeyRef k) {
        return pending.containsKey(k)?pending.get(k):base(k);
    }
    public Object base(KeyRef k) {
        return base.get(k);
    }
    private State state() {
        return new State(new LinkedHashMap<>(pending),new LinkedHashMap<>(raw));
    }
    private void checkpoint() {
        rawRun=null;
        undo.push(state());
        while(undo.size()>MAX_UNDO)undo.pollLast();
        redo.clear();
    }
    private void remember(KeyRef k) {
        if(!originals.containsKey(k))originals.put(k,base(k));
    }
    private void restore(State s) {
        rawRun=null;
        pending.clear();
        pending.putAll(s.values);
        raw.clear();
        raw.putAll(s.text);
        prune();
        pending.keySet().forEach(this::remember);
        raw.keySet().forEach(this::remember);
    }
    private void prune() {
        pending.entrySet().removeIf(e->ConfigValues.same(e.getValue(),base(e.getKey())));
    }
    private void dropCleanOriginals() {
        originals.keySet().removeIf(k->!pending.containsKey(k)&&!raw.containsKey(k));
    }
    private void value(KeyRef k,Object v) {
        if(ConfigValues.same(v,base(k)))pending.remove(k);
        else {
            remember(k);
            pending.put(k,v);
        }
        raw.remove(k);
    }
    public boolean set(KeyRef k,Object v) {
        ConfigNode n=schema.apply(k);
        if(n==null||!n.isEditable())return false;
        Object normal=n.coerce(v);
        if(normal==null)return false;
        if(!raw.containsKey(k)&&ConfigValues.same(get(k),normal))return true;
        checkpoint();
        value(k,normal);
        return true;
    }
    /**
     * As {@link #set} for a value typed into a text box: consecutive keystrokes in the same box (valid or not)
     * form one undo step together with {@link #setRaw}.
     */
    public boolean setTyped(KeyRef k,Object v) {
        ConfigNode n=schema.apply(k);
        if(n==null||!n.isEditable())return false;
        Object normal=n.coerce(v);
        if(normal==null)return false;
        if(!raw.containsKey(k)&&ConfigValues.same(get(k),normal))return true;
        if(!k.equals(rawRun)) {
            checkpoint();
            rawRun=k;
        }
        value(k,normal);
        return true;
    }
    public void setRaw(KeyRef k,String text) {
        Objects.requireNonNull(text);
        ConfigNode n=schema.apply(k);
        if(n==null||!n.isEditable())return;
        if(Objects.equals(raw.get(k),text))return;
        // Consecutive keystrokes in one box are a single undo step.
        if(!k.equals(rawRun)) {
            checkpoint();
            rawRun=k;
        }
        remember(k);
        raw.put(k,text);
    }
    public String raw(KeyRef k) {
        return raw.get(k);
    }
    public void resetToDefault(KeyRef k) {
        resetAll(List.of(k));
    }
    public void resetAll(Collection<KeyRef> ks) {
        LinkedHashMap<KeyRef,Object> defaults=new LinkedHashMap<>();
        for(KeyRef k:ks) {
            ConfigNode n=schema.apply(k);
            if(n!=null&&n.isEditable()&&n.defaultValue()!=null)defaults.put(k,n.defaultValue());
        }
        if(defaults.isEmpty())return;
        checkpoint();
        defaults.forEach(this::value);
    }
    public void revert(KeyRef k) {
        if(isDirty(k)) {
            checkpoint();
            pending.remove(k);
            raw.remove(k);
            originals.remove(k);
        }
    }
    public boolean undo() {
        if(undo.isEmpty())return false;
        redo.push(state());
        restore(undo.pop());
        return true;
    }
    public boolean redo() {
        if(redo.isEmpty())return false;
        undo.push(state());
        while(undo.size()>MAX_UNDO)undo.pollLast();
        restore(redo.pop());
        return true;
    }
    public boolean canUndo() {
        return !undo.isEmpty();
    }
    public boolean canRedo() {
        return !redo.isEmpty();
    }
    public boolean isDirty() {
        return !pending.isEmpty()||!raw.isEmpty();
    }
    public boolean isDirty(KeyRef k) {
        return pending.containsKey(k)||raw.containsKey(k);
    }
    public int dirtyCount() {
        Set<KeyRef> keys=new HashSet<>(pending.keySet());
        keys.addAll(raw.keySet());
        return keys.size();
    }
    public Map<KeyRef,Invalid> invalid() {
        Map<KeyRef,Invalid> out=new LinkedHashMap<>();
        pending.forEach((k,v)-> {
            ConfigNode n=schema.apply(k);Invalid e=n==null?Invalid.of("buildingbridges.configui.invalid.type"):n.validate(v);if(e!=null)out.put(k,e);
        });
        raw.forEach((k,v)-> {
            ConfigNode n=schema.apply(k);boolean numeric=n!=null&&(n.type()==NodeType.INT||n.type()==NodeType.LONG||n.type()==NodeType.DOUBLE);out.put(k,Invalid.of("buildingbridges.configui.invalid."+(numeric?"number":"type")));
        });
        return Collections.unmodifiableMap(out);
    }
    public List<ConfigEdit> toEdits() {
        if(!invalid().isEmpty())throw new IllegalStateException("Draft contains invalid values");
        // Expected = the value the edit started from, so a change made elsewhere meanwhile is a CONFLICT.
        return pending.entrySet().stream().map(e->new ConfigEdit(e.getKey(),e.getValue(),
                originals.containsKey(e.getKey())?originals.get(e.getKey()):base(e.getKey()))).toList();
    }
    /** Original committed value of a dirty key, or the current base if none was recorded. */
    public Object original(KeyRef k) {
        return originals.containsKey(k)?originals.get(k):base(k);
    }
    /** Keeps originals of still-dirty keys, so a background refresh cannot hide a concurrent change. */
    public void rebase(ValueSource newBase) {
        base=Objects.requireNonNull(newBase);
        rawRun=null;
        prune();
        dropCleanOriginals();
        undo.clear();
        redo.clear();
    }
    /** The user has seen a conflict: the current committed values become the new expected values. */
    public void acceptBase(Collection<KeyRef> ks) {
        for(KeyRef k:ks)if(originals.containsKey(k))originals.put(k,base(k));
    }
    /** As {@link #acceptBase(Collection)} for every edited key. */
    public void acceptBase() {
        acceptBase(List.copyOf(originals.keySet()));
    }
    public void discard() {
        rawRun=null;
        pending.clear();
        raw.clear();
        originals.clear();
        undo.clear();
        redo.clear();
    }
}
