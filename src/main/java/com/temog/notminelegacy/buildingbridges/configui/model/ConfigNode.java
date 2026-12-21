package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.nio.charset.StandardCharsets;
public final class ConfigNode {
    private final NodeType type;
    private final KeyRef key;
    private final List<ConfigNode> children;
    private final String comment;
    private final Object defaultValue;
    private final Number min,max;
    private final List<String> choices;
    private final ApplyTiming timing;
    private final boolean editable,hidden;
    private final Double step;
    private final Predicate<Object> validator;
    private final Predicate<String> elementValidator;
    private ConfigNode(Builder b) {
        type=b.type;
        key=b.key;
        children=List.copyOf(b.children);
        comment=b.comment;
        min=b.min;
        max=b.max;
        choices=List.copyOf(b.choices);
        timing=b.timing;
        editable=b.editable && type!=NodeType.READ_ONLY && type!=NodeType.SECTION;
        hidden=b.hidden;
        step=b.step;
        validator=b.validator;
        elementValidator=b.elementValidator;
        defaultValue=type==NodeType.SECTION ? null : type==NodeType.READ_ONLY ? String.valueOf(b.def) : coerce(b.def);
        if(type!=NodeType.SECTION&&key.path().isEmpty())throw new IllegalStateException("Only sections can have an empty path");
        if(type!=NodeType.SECTION && defaultValue==null) throw new IllegalStateException("Invalid default for "+key.display());
        if(type!=NodeType.SECTION&&!children.isEmpty()) throw new IllegalStateException("Leaf has children");
        if((min==null)!=(max==null)) throw new IllegalStateException("Incomplete range");
        if(min!=null) {
            if(type!=NodeType.INT && type!=NodeType.LONG && type!=NodeType.DOUBLE) throw new IllegalStateException("Non numeric range");
            if(!rangeType(min)||!rangeType(max)||(type==NodeType.DOUBLE ? min.doubleValue()>max.doubleValue() : min.longValue()>max.longValue())) throw new IllegalStateException("Invalid range");
            if(type==NodeType.DOUBLE && (!Double.isFinite(min.doubleValue())||!Double.isFinite(max.doubleValue()))) throw new IllegalStateException("Non-finite range");
        }
        if(step!=null&&(!Double.isFinite(step)||step<=0)) throw new IllegalStateException("Invalid step");
        if(!choices.isEmpty() && type!=NodeType.ENUM && type!=NodeType.STRING) throw new IllegalStateException("Invalid choices");
        if(type==NodeType.ENUM&&choices.isEmpty()) throw new IllegalStateException("Empty enum");
        if(defaultValue!=null&&min!=null) {
            Number value=(Number)defaultValue;
            boolean outside=type==NodeType.DOUBLE ? value.doubleValue()<min.doubleValue()||value.doubleValue()>max.doubleValue() : value.longValue()<min.longValue()||value.longValue()>max.longValue();
            if(outside)throw new IllegalStateException("Default is outside the range");
        }
        if(!choices.isEmpty()&&!choices.contains(defaultValue))throw new IllegalStateException("Default is not a choice");
        Set<KeyRef> seen=new HashSet<>();
        for(ConfigNode c:children) if(!c.key.startsWith(key.storeId(),key.path())||c.key.path().size()!=key.path().size()+1||!seen.add(c.key)) throw new IllegalStateException("Invalid child");
    }
    private boolean rangeType(Number n) {
        return switch(type) {
            case INT -> n instanceof Integer;
            case LONG -> n instanceof Long;
            case DOUBLE -> n instanceof Double;
            default -> false;
        };
    }
    public NodeType type() {
        return type;
    }
    public KeyRef key() {
        return key;
    }
    public String name() {
        return key.path().isEmpty()?"":key.path().get(key.path().size()-1);
    }
    public List<ConfigNode> children() {
        return children;
    }
    public String comment() {
        return comment;
    }
    public Object defaultValue() {
        return defaultValue;
    }
    public Number min() {
        return min;
    }
    public Number max() {
        return max;
    }
    public List<String> choices() {
        return choices;
    }
    public ApplyTiming timing() {
        return timing;
    }
    public boolean isEditable() {
        return editable;
    }
    public boolean isHidden() {
        return hidden;
    }
    public Double step() {
        return step;
    }
    public Object coerce(Object raw) {
        if(raw==null) return null;
        try {
            return switch(type) {
                case BOOL -> raw instanceof Boolean ? raw : raw instanceof String s && (s.equalsIgnoreCase("true")||s.equalsIgnoreCase("false")) ? Boolean.valueOf(s) : null;
                case INT, LONG -> {
                    Long n=null;
                    if(raw instanceof String s) n=Long.parseLong(s.trim());
                    else if(raw instanceof Integer||raw instanceof Long||raw instanceof Short||raw instanceof Byte) n=((Number)raw).longValue();
                    else if(raw instanceof Double||raw instanceof Float) {
                        double d=((Number)raw).doubleValue();
                        if(Double.isFinite(d)&&d==Math.rint(d)&&Math.abs(d)<=0x1.0p53) n=(long)d;
                    }
                    if(n==null) yield null;
                    if(type==NodeType.INT) {
                        if(n<Integer.MIN_VALUE||n>Integer.MAX_VALUE) yield null;
                        yield Integer.valueOf(n.intValue());
                    }
                    yield n;
                }
                case DOUBLE -> {
                    double d=raw instanceof Number n?n.doubleValue():raw instanceof String s?Double.parseDouble(s.trim()):Double.NaN;
                    yield Double.isFinite(d)?Double.valueOf(d):null;
                }
                case STRING -> raw instanceof String s && validString(s) ? s : null;
                case ENUM -> {
                    if(!(raw instanceof String s)) yield null;
                    if(choices.contains(s)) yield s;
                    List<String> found=choices.stream().filter(c->c.equalsIgnoreCase(s)).toList();
                    yield found.size()==1?found.get(0):null;
                }
                case LIST -> {
                    if(!(raw instanceof List<?> l)||l.size()>512) yield null;
                    List<String> out=new ArrayList<>();
                    boolean ok=true;
                    for(Object e:l) {
                        if(!(e instanceof String s)||!validString(s)) {
                            ok=false;
                            break;
                        }
                        out.add(s);
                    }
                    yield ok?List.copyOf(out):null;
                }
                default -> null;
            };
        }
        catch(NumberFormatException ex) {
            return null;
        }
    }
    private static boolean validString(String s) {
        return s.length()<=1024 && s.indexOf('\0')<0;
    }
    private static Invalid bad(String key,Object...args) {
        return Invalid.of("buildingbridges.configui.invalid."+key,args);
    }
    public Invalid validate(Object v) {
        if(!editable) return bad("read_only");
        boolean correct=switch(type) {
            case BOOL->v instanceof Boolean;
            case INT->v instanceof Integer;
            case LONG->v instanceof Long;
            case DOUBLE->v instanceof Double;
            case ENUM,STRING->v instanceof String;
            case LIST->v instanceof List<?>;
            default->false;
        };
        if(!correct) return bad("type");
        if(v instanceof Double d&&!Double.isFinite(d))return bad("number");
        if(v instanceof String s) {
            if(s.length()>1024)return bad("too_long",1024);
            if(s.indexOf('\0')>=0)return bad("type");
        }
        if(min!=null) {
            Number n=(Number)v;
            boolean outside=type==NodeType.DOUBLE?n.doubleValue()<min.doubleValue()||n.doubleValue()>max.doubleValue():n.longValue()<min.longValue()||n.longValue()>max.longValue();
            if(outside)return bad("range",min,max);
        }
        if(!choices.isEmpty()&&!choices.contains(v))return bad("choice");
        if(v instanceof List<?> l) {
            if(l.size()>512)return bad("list_size",512);
            for(int i=0;i<l.size();i++) {
                if(!(l.get(i) instanceof String s))return bad("element",i+1);
                Invalid err=validateElement(i,s);
                if(err!=null)return err;
            }
            // 512 rows of 1024 chars fit the model but not one wire value; cap the whole list too.
            if(!ConfigValues.encodable(v))return bad("too_long",ConfigValues.MAX_ENCODED_CHARS);
        }
        try {
            if(!validator.test(v))return bad("validator");
        }
        catch(RuntimeException ex) {
            return bad("validator");
        }
        return null;
    }
    public Invalid validateElement(int index,String element) {
        if(type!=NodeType.LIST) return bad("type");
        if(element==null||!validString(element))return bad("element",index+1);
        try {
            return elementValidator.test(element)?null:bad("element",index+1);
        }
        catch(RuntimeException ex) {
            return bad("validator");
        }
    }
    public Optional<ConfigNode> find(List<String> relativePath) {
        Objects.requireNonNull(relativePath);
        if(relativePath.isEmpty())return Optional.of(this);
        for(ConfigNode c:children)if(c.name().equals(relativePath.get(0)))return c.find(relativePath.subList(1,relativePath.size()));
        return Optional.empty();
    }
    public Stream<ConfigNode> leaves() {
        return hidden?Stream.empty():type==NodeType.SECTION?children.stream().flatMap(ConfigNode::leaves):Stream.of(this);
    }
    public long schemaHash() {
        StringBuilder b=new StringBuilder();
        canonical(b);
        long hash=0xcbf29ce484222325L;
        for(byte x:b.toString().getBytes(StandardCharsets.UTF_8)) {
            hash^=x&255;
            hash*=0x100000001b3L;
        }
        return hash;
    }
    private static void field(StringBuilder b,String s) {
        b.append(s.length()).append(':').append(s);
    }
    private void canonical(StringBuilder b) {
        field(b,Integer.toString(key.path().size()));
        for(String s:key.path())field(b,s);
        field(b,type.name());
        field(b,ConfigValues.encode(defaultValue));
        field(b,min==null?"":min.toString());
        field(b,max==null?"":max.toString());
        field(b,Integer.toString(choices.size()));
        for(String c:choices)field(b,c);
        field(b,Boolean.toString(editable));
        field(b,Boolean.toString(hidden));
        field(b,timing.name());
        field(b,type==NodeType.LIST?"1024":"");
        field(b,Integer.toString(children.size()));
        for(ConfigNode c:children)c.canonical(b);
    }
    /** Rebuilds presentation properties without losing the native validation predicates. */
    public Builder toBuilder() {
        Builder b=builder(type,key).comment(comment).defaultValue(defaultValue).range(min,max).choices(choices).timing(timing).editable(editable).hidden(hidden).step(step).validator(validator).elementValidator(elementValidator);
        children.forEach(b::child);
        return b;
    }
    public static Builder builder(NodeType type,KeyRef key) {
        return new Builder(type,key);
    }
    public static final class Builder {
        private final NodeType type;
        private final KeyRef key;
        private final List<ConfigNode> children=new ArrayList<>();
        private String comment;
        private Object def;
        private Number min,max;
        private List<String> choices=List.of();
        private ApplyTiming timing=ApplyTiming.LIVE;
        private boolean editable=true,hidden;
        private Double step;
        private Predicate<Object> validator=v->true;
        private Predicate<String> elementValidator=v->true;
        public Builder(NodeType type,KeyRef key) {
            this.type=Objects.requireNonNull(type);
            this.key=Objects.requireNonNull(key);
        }
        public Builder comment(String c) {
            comment=c;
            return this;
        }
        public Builder defaultValue(Object v) {
            def=v;
            return this;
        }
        public Builder range(Number a,Number z) {
            min=a;
            max=z;
            return this;
        }
        public Builder choices(List<String> c) {
            choices=List.copyOf(c);
            return this;
        }
        public Builder timing(ApplyTiming t) {
            timing=Objects.requireNonNull(t);
            return this;
        }
        public Builder editable(boolean e) {
            editable=e;
            return this;
        }
        public Builder hidden(boolean h) {
            hidden=h;
            return this;
        }
        public Builder step(Double s) {
            step=s;
            return this;
        }
        public Builder validator(Predicate<Object> p) {
            validator=Objects.requireNonNull(p);
            return this;
        }
        public Builder elementValidator(Predicate<String> p) {
            elementValidator=Objects.requireNonNull(p);
            return this;
        }
        public Builder child(ConfigNode n) {
            children.add(Objects.requireNonNull(n));
            return this;
        }
        public ConfigNode build() {
            return new ConfigNode(this);
        }
        public Builder clearChildren() {
            children.clear();
            return this;
        }
    }
}
