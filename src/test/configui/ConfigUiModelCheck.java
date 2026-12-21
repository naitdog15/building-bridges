package configui;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
public final class ConfigUiModelCheck {
    private static void check(boolean ok) {
        if(!ok)throw new AssertionError();
    }
    private static void rejects(Runnable r) {
        try {
            r.run();
        }
        catch(IllegalArgumentException|IllegalStateException e) {
            return;
        }
        throw new AssertionError("Expected rejection");
    }
    private static KeyRef k(String store,String path) {
        return KeyRef.of(store,path);
    }
    private static ConfigNode number(KeyRef key,int def,int max) {
        return ConfigNode.builder(NodeType.INT,key).defaultValue(def).range(0,max).build();
    }
    private static BridgeDef bridge(MasterSpec m) {
        return BridgeDef.builder("test").name("Test bridge").summary("A useful summary").group(BridgeGroup.FIXES).requires("partner").alias("old").master(m).build();
    }
    public static void main(String[] args) {
        for(Object v:List.of(true,5,5L,1.5,"", "a|b,c\u2603",List.of(),List.of("|",",","","\u2603")))check(ConfigValues.same(v,ConfigValues.decode(ConfigValues.encode(v))));
        check(ConfigValues.decode("u:")==null);
        rejects(()->ConfigValues.decode("L:513|",512,16384));
        rejects(()->ConfigValues.decode("s:long",512,3));
        rejects(()->ConfigValues.decode("L:1|5:abc"));
        rejects(()->ConfigValues.decode("L:1|"));
        rejects(()->ConfigValues.decode("L:1|2x"));
        rejects(()->ConfigValues.decode("b:yes"));
        rejects(()->ConfigValues.encode(Double.NaN));
        rejects(()->ConfigValues.decode("d:Infinity"));
        rejects(()->ConfigValues.decode("L:-1|"));
        check(ConfigValues.same(5,5L));
        check(!ConfigValues.same(Long.MAX_VALUE,Long.MAX_VALUE-1));
        check(ConfigValues.same(2.0,2L));
        check(!ConfigValues.same(2.5,2L));
        check(!ConfigValues.same((double)Long.MAX_VALUE,Long.MAX_VALUE));
        check(!ConfigValues.same(9007199254740992d,9007199254740993L));
        KeyRef a=k("s","a"),b=k("s","b");
        ConfigNode n=number(a,2,10);
        check(n.coerce(2.5)==null);
        check(n.coerce(2147483648L)==null);
        check(n.coerce(" 3 ").equals(3));
        check(n.coerce(Double.NaN)==null);
        check(n.validate(11).args().equals(List.of(0,10)));
        check(n.validate(3)==null);
        check(n.validate(3L)!=null);
        ConfigNode lng=ConfigNode.builder(NodeType.LONG,a).defaultValue(Long.MAX_VALUE).range(Long.MIN_VALUE,Long.MAX_VALUE).build();
        check(lng.coerce("9223372036854775807").equals(Long.MAX_VALUE));
        check(lng.coerce(0x1.0p63)==null);
        ConfigNode dbl=ConfigNode.builder(NodeType.DOUBLE,a).defaultValue(0d).build();
        check(dbl.coerce("Infinity")==null);
        check(dbl.coerce(2).equals(2d));
        ConfigNode en=ConfigNode.builder(NodeType.ENUM,a).defaultValue("ONE").choices(List.of("ONE","Two")).build();
        check(en.coerce("one").equals("ONE"));
        check(en.validate("other")!=null);
        ConfigNode ambiguous=ConfigNode.builder(NodeType.ENUM,a).defaultValue("FOO").choices(List.of("FOO","foo")).build();
        check(ambiguous.coerce("Foo")==null);
        check(ambiguous.coerce("FOO").equals("FOO"));
        ConfigNode list=ConfigNode.builder(NodeType.LIST,a).defaultValue(List.of()).elementValidator(s->!s.isEmpty()).build();
        check(list.validate(List.of("ok","")).args().get(0).equals(2));
        check(list.coerce(List.of(1))==null);
        check(list.coerce(Collections.nCopies(513,"a"))==null);
        ConfigNode throwing=n.toBuilder().validator(v-> {
            throw new IllegalStateException();
        }).build();
        check(throwing.validate(3).langKey().endsWith("validator"));
        check(list.toBuilder().elementValidator(s-> {
            throw new IllegalStateException();
        }).build().validateElement(0,"ok").langKey().endsWith("validator"));
        check(n.schemaHash()!=number(a,2,11).schemaHash());
        check(n.schemaHash()!=number(a,3,10).schemaHash());
        check(n.schemaHash()==n.toBuilder().comment("Different comment").build().schemaHash());
        check(en.schemaHash()!=en.toBuilder().choices(List.of("ONE","THREE")).build().schemaHash());
        KeyRef dotted=new KeyRef("s",List.of("has.dot"));
        check(!dotted.equals(k("s","has.dot")));
        ConfigNode root=ConfigNode.builder(NodeType.SECTION,k("s","")).child(n).child(number(b,4,10)).build();
        check(root.find(List.of("a")).orElseThrow()==n);
        check(root.leaves().count()==2);
        check(root.toBuilder().hidden(true).build().leaves().count()==0);
        check(PathNames.humanise("enableCorpseFeeding").equals("Enable corpse feeding"));
        check(PathNames.humanise("max_spawn_distance").equals("Max spawn distance"));
        check(PathNames.humanise("Illusionist Necklace").equals("Illusionist Necklace"));
        String[] phrases= {
            "restart","next start","game start","next server start","/reload","datapack","world load","rejoin","new chunks","F3+T","resource reload","newly spawned","new mobs"
        };
        ApplyTiming[] timings= {
            ApplyTiming.RESTART,ApplyTiming.RESTART,ApplyTiming.RESTART,ApplyTiming.RESTART,ApplyTiming.DATAPACK_RELOAD,ApplyTiming.DATAPACK_RELOAD,ApplyTiming.WORLD_RELOAD,ApplyTiming.WORLD_RELOAD,ApplyTiming.NEW_CHUNKS,ApplyTiming.RESOURCE_RELOAD,ApplyTiming.RESOURCE_RELOAD,ApplyTiming.NEXT_SPAWN,ApplyTiming.NEXT_SPAWN
        };
        for(int i=0;i<phrases.length;i++)check(RestartHeuristic.fromComment(phrases[i],ApplyTiming.LIVE)==timings[i]);
        MapValueSource base=new MapValueSource(Map.of(a,1,b,3));
        ConfigDraft d=new ConfigDraft(key->root.find(key.path()).orElse(null),base);
        check(d.set(a,"5"));
        check(d.toEdits().get(0).expected().equals(1));
        d.setRaw(a,"bad");
        check(d.isDirty()&&d.invalid().containsKey(a));
        rejects(d::toEdits);
        check(d.undo()&&d.raw(a)==null&&d.get(a).equals(5));
        check(d.redo()&&d.raw(a).equals("bad"));
        check(d.set(a,6));
        check(d.set(b,7));
        d.resetAll(List.of(a,b));
        check(d.get(a).equals(2)&&d.get(b).equals(4));
        check(d.undo()&&d.get(a).equals(6)&&d.get(b).equals(7));
        d.setRaw(a,"broken");
        d.rebase(new MapValueSource(Map.of(a,6,b,7)));
        check(d.raw(a).equals("broken")&&d.dirtyCount()==1);
        d.discard();
        check(!d.isDirty());
        BridgeDef single=bridge(MasterSpec.single(a,ApplyTiming.LIVE));
        MapValueSource values=new MapValueSource(Map.of(a,true,b,false));
        check(BridgeSwitch.state(single,values)==MasterState.ON);
        check(BridgeSwitch.setEdits(single,false,values).get(0).expected().equals(true));
        values.put(a,false);
        check(BridgeSwitch.state(single,values)==MasterState.OFF);
        BridgeDef all=bridge(MasterSpec.allOf(ApplyTiming.LIVE,MasterKey.bool(a),MasterKey.bool(b)));
        check(BridgeSwitch.state(all,values)==MasterState.OFF);
        values.put(a,true);
        check(BridgeSwitch.state(all,values)==MasterState.MIXED);
        values.put(b,true);
        check(BridgeSwitch.state(all,values)==MasterState.ON);
        values.put(b,null);
        check(BridgeSwitch.state(all,values)==MasterState.UNAVAILABLE);
        check(BridgeSwitch.state(bridge(MasterSpec.none("Always")),values)==MasterState.NONE);
        BridgeDef latched=BridgeDef.builder("latched").name("Latch").group(BridgeGroup.FIXES).master(single.master()).latch("latched").lasting("Generated terrain",true,null).build();
        MasterView view=BridgeSwitch.view(latched,values,Optional.of(false),Set.of());
        check(view.configured()==MasterState.ON&&view.effective()==MasterState.OFF&&view.awaitingAction()&&view.lastingEffects());
        check(BridgeSwitch.view(single,values,Optional.empty(),Set.of(new PendingAction(a,ApplyTiming.RESTART,ActionScope.GAME))).effective()==MasterState.OFF);
        for(SessionMode mode:SessionMode.values())for(StoreSide side:StoreSide.values())for(ApplyTiming t:ApplyTiming.values()) {
            PendingAction p=PendingAction.of(a,t,side,mode);
            if(t.ordinal()<ApplyTiming.RESOURCE_RELOAD.ordinal())check(p==null);
            else check(p!=null);
            if(t==ApplyTiming.RESTART)check(p.scope()==(side==StoreSide.CLIENT||mode!=SessionMode.REMOTE?ActionScope.GAME:ActionScope.SERVER));
        }
        for(SubmitStatus x:SubmitStatus.values())for(SubmitStatus y:SubmitStatus.values()) {
            EditResult left=new EditResult(x,List.of(),List.of(),Set.of(),ApplyTiming.LIVE),right=new EditResult(y,List.of(),List.of(),Set.of(),ApplyTiming.RESTART);
            check(EditResult.merge(left,right).status()==(x==y?x:SubmitStatus.PARTIAL));
        }
        check(BridgeFilter.filter(List.of(single),"PARTNER",null,BridgeDef::displayName).size()==1);
        check(BridgeFilter.filter(List.of(single),"old",null,BridgeDef::displayName).size()==1);
        check(BridgeFilter.filter(List.of(single),"",BridgeGroup.ITEMS,BridgeDef::displayName).isEmpty());
        check(single.side(s->StoreSide.CLIENT)==StoreSide.CLIENT);
        faults();
        System.out.println("ok");
    }
    private static final class Fake implements WritableStore {
        final String id;
        final Map<List<String>,Object> values=new HashMap<>();
        int calls;
        int fail;
        boolean leave,rollbackFail;
        Fake(String id) {
            this.id=id;
            values.put(List.of("x"),false);
        }
        public String id() {
            return id;
        }
        public Object read(List<String> p) {
            return values.get(p);
        }
        public void write(LinkedHashMap<List<String>,Object> changes)throws ConfigWriteException {
            calls++;
            if(calls==fail||rollbackFail&&calls>1) {
                if(leave)values.putAll(changes);
                throw new ConfigWriteException("Injected",null,leave?List.copyOf(changes.keySet()):List.of());
            }
            values.putAll(changes);
        }
    }
    private static void faults() {
        KeyRef a=k("a","x"),b=k("b","x");
        List<PreparedEdit> edits=List.of(new PreparedEdit(a,true,false),new PreparedEdit(b,true,false));
        Fake x=new Fake("a"),y=new Fake("b");
        x.fail=1;
        Map<String,WritableStore> stores=Map.of("a",x,"b",y);
        EditApplier.Outcome out=EditApplier.apply(edits,stores::get);
        check(out.status()==SubmitStatus.REJECTED&&out.applied().isEmpty()&&y.calls==0);
        x=new Fake("a");
        y=new Fake("b");
        y.fail=1;
        stores=Map.of("a",x,"b",y);
        out=EditApplier.apply(edits,stores::get);
        check(out.status()==SubmitStatus.REJECTED&&out.applied().isEmpty()&&x.calls==2);
        x=new Fake("a");
        y=new Fake("b");
        x.rollbackFail=true;
        y.fail=1;
        stores=Map.of("a",x,"b",y);
        out=EditApplier.apply(edits,stores::get);
        check(out.status()==SubmitStatus.PARTIAL&&out.applied().equals(List.of(a)));
        check(out.errors().stream().anyMatch(e->e.key()!=null&&e.key().equals(a)&&e.code()==EditError.Code.ROLLBACK_FAILED));
        x=new Fake("a");
        x.fail=1;
        x.leave=true;
        stores=Map.of("a",x);
        out=EditApplier.apply(List.of(edits.get(0)),stores::get);
        check(out.status()==SubmitStatus.PARTIAL&&out.applied().equals(List.of(a)));
    }
}
