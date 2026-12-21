package configui;
import com.temog.notminelegacy.buildingbridges.configui.store.PropertiesCodec;
import com.temog.notminelegacy.buildingbridges.configui.model.ConfigWriteException;
import java.util.*;
import java.nio.charset.StandardCharsets;
public final class PropertiesCodecCheck {
    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }
    private static String edit(String s,String key,String value)throws Exception {
        return new String(PropertiesCodec.rewrite(bytes(s),new LinkedHashMap<>(Map.of(key,value))),StandardCharsets.ISO_8859_1);
    }
    private static void check(boolean b) {
        if(!b)throw new AssertionError();
    }
    public static void main(String[] args)throws Exception {
        try {
            edit("a=1\na:2\n","a","3");
            throw new AssertionError();
        }
        catch(ConfigWriteException expected) {
        }
        check(edit("# comment\r\na: one\\\r\n two\r\nunknown = untouched\r\n","a","new").equals("# comment\r\na: new\r\nunknown = untouched\r\n"));
        check(edit("a old\n","a","new").equals("a new\n"));
        check(edit("a\t old\n","a","new").equals("a\t new\n"));
        String unicode="\u2603\ud83c\udf09";
        String out=edit("#keep\na=old\n","a",unicode);
        check(out.contains("\\u2603"));
        check(PropertiesCodec.read(bytes(out)).get("a").equals(unicode));
        String key="a:b =c";
        out=edit("# keep exactly\r\nunknown:  yes\r\n",key," x:y\n");
        check(out.startsWith("# keep exactly\r\nunknown:  yes\r\n"));
        check(PropertiesCodec.read(bytes(out)).get(key).equals(" x:y\n"));
        check(edit("a=1","b","2").equals("a=1\nb=2\n"));
        try {
            edit("a=\\uZZZZ\n","a","new");
            throw new AssertionError();
        }
        catch(ConfigWriteException expected) {
        }
        check(PropertiesCodec.read(bytes("a=one\\\n  two\n")).get("a").equals("onetwo"));
        check(edit("# comment\\\na=old\n","a","new").equals("# comment\\\na=new\n"));
        check(PropertiesCodec.validateListElement("a,b")!=null);
        check(PropertiesCodec.validateListElement("")!=null);
        check(PropertiesCodec.validateListElement("valid")==null);
        System.out.println("ok");
    }
}
