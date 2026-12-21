package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import net.minecraftforge.common.ForgeConfigSpec;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import java.util.*;
final class ForgeSpecWalker {
    private ForgeSpecWalker() {
    }
    static ConfigNode walk(String storeId,ForgeConfigSpec spec) {
        return section(storeId,spec,spec.getSpec(),List.of());
    }
    private static ConfigNode section(String id,ForgeConfigSpec spec,UnmodifiableConfig tree,List<String> path) {
        ConfigNode.Builder b=ConfigNode.builder(NodeType.SECTION,new KeyRef(id,path)).comment(spec.getLevelComment(path));
        for(var e:tree.valueMap().entrySet()) {
            List<String> p=new ArrayList<>(path);
            p.add(e.getKey());
            if(e.getValue() instanceof UnmodifiableConfig sub)b.child(section(id,spec,sub,p));
            else if(e.getValue() instanceof ForgeConfigSpec.ValueSpec vs) {
                Object handle=spec.getValues().get(p);
                b.child(leaf(id,p,vs,handle));
            }
        }
        return b.build();
    }
    private static ConfigNode leaf(String id,List<String> path,ForgeConfigSpec.ValueSpec vs,Object handle) {
        Object def=vs.getDefault();
        NodeType t=handle instanceof ForgeConfigSpec.BooleanValue?NodeType.BOOL:handle instanceof ForgeConfigSpec.IntValue?NodeType.INT:handle instanceof ForgeConfigSpec.LongValue?NodeType.LONG:handle instanceof ForgeConfigSpec.DoubleValue?NodeType.DOUBLE:handle instanceof ForgeConfigSpec.EnumValue<?>?NodeType.ENUM:def instanceof List<?> l&&l.stream().allMatch(String.class::isInstance)?NodeType.LIST:def instanceof String?NodeType.STRING:NodeType.READ_ONLY;
        Object model=def instanceof Enum<?> e?e.name():t==NodeType.READ_ONLY?String.valueOf(def):def;
        ConfigNode.Builder b=ConfigNode.builder(t,new KeyRef(id,path)).defaultValue(model).comment(vs.getComment()).timing(vs.needsWorldRestart()?ApplyTiming.WORLD_RELOAD:RestartHeuristic.fromComment(vs.getComment(),ApplyTiming.LIVE));
        if(t==NodeType.ENUM) {
            Enum<?> e=(Enum<?>)def;
            List<String> choices=new ArrayList<>();
            for(Object c:e.getDeclaringClass().getEnumConstants())try {
                if(vs.test(c))choices.add(((Enum<?>)c).name());
            }
            catch(RuntimeException ignored) {
            }
            b.choices(choices);
        }
        ForgeConfigSpec.Range<?> range=vs.getRange();
        if(range!=null&&(t==NodeType.INT||t==NodeType.LONG||t==NodeType.DOUBLE))b.range(bound(t,(Number)range.getMin()),bound(t,(Number)range.getMax()));
        b.validator(v->vs.test(toForge(v,def))).elementValidator(e->vs.test(List.of(e)));
        return b.build();
    }
    private static Number bound(NodeType t,Number n) {
        return switch(t) {
            case INT->Integer.valueOf(Math.toIntExact(n.longValue()));
            case LONG->Long.valueOf(n.longValue());
            case DOUBLE->Double.valueOf(n.doubleValue());
            default->throw new IllegalArgumentException("Not numeric");
        };
    }
    static Object toForge(Object model,Object def) {
        if(def instanceof Enum<?> e) {
            if(!(model instanceof String s))throw new IllegalArgumentException("Enum name required");
            for(Object c:e.getDeclaringClass().getEnumConstants())if(((Enum<?>)c).name().equals(s))return c;
            throw new IllegalArgumentException("Unknown enum");
        }
        if(def instanceof Integer&&!(model instanceof Integer)||def instanceof Long&&!(model instanceof Long)||def instanceof Double&&!(model instanceof Double))throw new IllegalArgumentException("Numeric class mismatch");
        return model;
    }
}
