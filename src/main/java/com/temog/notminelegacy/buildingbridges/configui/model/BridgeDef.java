package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
import java.util.function.Function;
public final class BridgeDef {
    private final String id,name,summary,icon,latch;
    private final BridgeGroup group;
    private final MasterSpec master;
    private final ApplyTiming timing;
    private final boolean info;
    private final List<String> aliases,required,optional,notes;
    private final List<ScopeRef> scopes;
    private final List<KeyOverride> overrides;
    private final List<CrossFieldRule> rules;
    private final List<KeyRef> mirror;
    private final List<LastingEffect> lasting;
    private BridgeDef(Builder b) {
        if(b.name==null||b.name.isBlank()||b.group==null||b.master==null)throw new IllegalStateException("Missing bridge name, group or master: "+b.id);
        if(b.info&&(!b.scopes.isEmpty()||b.master.mode()!=MasterMode.NONE))throw new IllegalStateException("Info bridge has settings");
        id=b.id;
        name=b.name;
        summary=b.summary;
        icon=b.icon;
        latch=b.latch;
        group=b.group;
        master=b.master;
        ApplyTiming t=ApplyTiming.worst(b.timing,master.timing());
        for(KeyOverride o:b.overrides)if(o.timingOrNull()!=null)t=ApplyTiming.worst(t,o.timingOrNull());
        timing=t;
        info=b.info;
        aliases=List.copyOf(b.aliases);
        required=List.copyOf(b.required);
        optional=List.copyOf(b.optional);
        notes=List.copyOf(b.notes);
        scopes=List.copyOf(b.scopes);
        overrides=b.overrides.stream().map(KeyOverride::immutableCopy).toList();
        rules=List.copyOf(b.rules);
        LinkedHashSet<KeyRef> m=new LinkedHashSet<>(b.mirror);
        if(b.mirrorMaster)master.keys().forEach(k->m.add(k.key()));
        mirror=List.copyOf(m);
        lasting=List.copyOf(b.lasting);
    }
    private BridgeDef(BridgeDef d,ApplyTiming t) {
        id=d.id;
        name=d.name;
        summary=d.summary;
        icon=d.icon;
        latch=d.latch;
        group=d.group;
        master=d.master;
        timing=ApplyTiming.worst(d.timing,Objects.requireNonNull(t));
        info=d.info;
        aliases=d.aliases;
        required=d.required;
        optional=d.optional;
        notes=d.notes;
        scopes=d.scopes;
        overrides=d.overrides;
        rules=d.rules;
        mirror=d.mirror;
        lasting=d.lasting;
    }
    public BridgeDef withTiming(ApplyTiming t) {
        return new BridgeDef(this,t);
    }
    public String id() {
        return id;
    }
    public String displayName() {
        return name;
    }
    public String summary() {
        return summary;
    }
    public String nameKey() {
        return "buildingbridges.configui.bridge."+id+".name";
    }
    public String summaryKey() {
        return "buildingbridges.configui.bridge."+id+".summary";
    }
    public BridgeGroup group() {
        return group;
    }
    public List<String> aliases() {
        return aliases;
    }
    public List<String> requiredMods() {
        return required;
    }
    public List<String> optionalMods() {
        return optional;
    }
    public List<String> notes() {
        return notes;
    }
    public List<ScopeRef> scopes() {
        return scopes;
    }
    public MasterSpec master() {
        return master;
    }
    public ApplyTiming timing() {
        return timing;
    }
    public List<KeyOverride> overrides() {
        return overrides;
    }
    public List<CrossFieldRule> rules() {
        return rules;
    }
    public String iconItem() {
        return icon;
    }
    public List<KeyRef> mirrorKeys() {
        return mirror;
    }
    public List<LastingEffect> lastingEffects() {
        return lasting;
    }
    public String latchId() {
        return latch;
    }
    public boolean isInfoOnly() {
        return info;
    }
    public StoreSide side(Function<String,StoreSide> storeSides) {
        Set<String> ids=new LinkedHashSet<>();
        scopes.forEach(s->ids.add(s.storeId()));
        master.keys().forEach(k->ids.add(k.key().storeId()));
        mirror.forEach(k->ids.add(k.storeId()));
        return !ids.isEmpty()&&ids.stream().allMatch(s->storeSides.apply(s)==StoreSide.CLIENT)?StoreSide.CLIENT:StoreSide.COMMON;
    }
    public static Builder builder(String id) {
        return new Builder(id);
    }
    public static final class Builder {
        private final String id;
        private String name,summary="",icon="minecraft:book",latch;
        private BridgeGroup group;
        private MasterSpec master;
        private ApplyTiming timing=ApplyTiming.LIVE;
        private boolean info,mirrorMaster;
        private final List<String> aliases=new ArrayList<>(),required=new ArrayList<>(),optional=new ArrayList<>(),notes=new ArrayList<>();
        private final List<ScopeRef> scopes=new ArrayList<>();
        private final List<KeyOverride> overrides=new ArrayList<>();
        private final List<CrossFieldRule> rules=new ArrayList<>();
        private final List<KeyRef> mirror=new ArrayList<>();
        private final List<LastingEffect> lasting=new ArrayList<>();
        public Builder(String id) {
            this.id=Objects.requireNonNull(id);
            if(id.isBlank())throw new IllegalArgumentException("Empty bridge id");
        }
        public Builder name(String s) {
            name=Objects.requireNonNull(s);
            return this;
        }
        public Builder summary(String s) {
            summary=Objects.requireNonNull(s);
            return this;
        }
        public Builder group(BridgeGroup g) {
            group=Objects.requireNonNull(g);
            return this;
        }
        public Builder requires(String...v) {
            required.addAll(List.of(v));
            return this;
        }
        public Builder optional(String...v) {
            optional.addAll(List.of(v));
            return this;
        }
        public Builder scope(String store) {
            return scope(store,"");
        }
        public Builder scope(String store,String prefix) {
            scopes.add(new ScopeRef(store,KeyRef.of(store,prefix).path()));
            return this;
        }
        public Builder master(MasterSpec m) {
            master=Objects.requireNonNull(m);
            return this;
        }
        public Builder timing(ApplyTiming t) {
            timing=Objects.requireNonNull(t);
            return this;
        }
        public Builder override(KeyOverride o) {
            overrides.add(Objects.requireNonNull(o));
            return this;
        }
        public Builder rule(CrossFieldRule r) {
            rules.add(Objects.requireNonNull(r));
            return this;
        }
        public Builder icon(String s) {
            icon=Objects.requireNonNull(s);
            return this;
        }
        public Builder note(String s) {
            notes.add(Objects.requireNonNull(s));
            return this;
        }
        public Builder mirrorToClients() {
            mirrorMaster=true;
            return this;
        }
        public Builder mirror(KeyRef k) {
            mirror.add(Objects.requireNonNull(k));
            return this;
        }
        public Builder lasting(String s,boolean p,ApplyTiming t) {
            lasting.add(new LastingEffect(s,p,t));
            return this;
        }
        public Builder latch(String s) {
            latch=Objects.requireNonNull(s);
            return this;
        }
        public Builder alias(String s) {
            aliases.add(Objects.requireNonNull(s));
            return this;
        }
        public Builder infoOnly() {
            info=true;
            return this;
        }
        public BridgeDef build() {
            return new BridgeDef(this);
        }
    }
}
