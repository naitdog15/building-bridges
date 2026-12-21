package com.temog.notminelegacy.buildingbridges.configui.store;
import com.temog.notminelegacy.buildingbridges.configui.model.*;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
public final class PropertiesCodec {
    private PropertiesCodec() {
    }
    public static Invalid validateListElement(String element) {
        if(element==null)return Invalid.of("buildingbridges.configui.invalid.type");
        return element.isEmpty()||element.indexOf(',')>=0 ? Invalid.of("buildingbridges.configui.invalid.delimiter",",") : null;
    }
    public static Map<String,String> read(byte[] file) {
        Properties p=new Properties();
        try {
            p.load(new ByteArrayInputStream(file));
        }
        catch(IOException e) {
            throw new IllegalArgumentException("Malformed properties",e);
        }
        Map<String,String> out=new LinkedHashMap<>();
        p.stringPropertyNames().forEach(k->out.put(k,p.getProperty(k)));
        return Collections.unmodifiableMap(out);
    }
    private record Line(int start,int end,String key,String separator) {
    }
    private static boolean white(char c) {
        return c==' '||c=='\t'||c=='\f';
    }
    private static List<Line> lines(String s) {
        List<Line> out=new ArrayList<>();
        int pos=0;
        while(pos<s.length()) {
            int start=pos;
            StringBuilder logical=new StringBuilder();
            boolean more;
            boolean first=true;
            do {
                int end=pos;
                while(end<s.length()&&s.charAt(end)!='\n'&&s.charAt(end)!='\r')end++;
                String part=s.substring(pos,end);
                int next=end;
                if(next<s.length()&&s.charAt(next)=='\r')next++;
                if(next<s.length()&&s.charAt(next)=='\n')next++;
                if(!first) {
                    int skip=0;
                    while(skip<part.length()&&white(part.charAt(skip)))skip++;
                    part=part.substring(skip);
                }
                String trim=part.stripLeading();
                boolean comment=first&&(trim.startsWith("#")||trim.startsWith("!"));
                int slash=0;
                for(int i=part.length()-1;i>=0&&part.charAt(i)=='\\';i--)slash++;
                more=!comment&&(slash%2==1)&&next<s.length();
                logical.append(more?part.substring(0,part.length()-1):part);
                pos=next;
                first=false;
            }
            while(more);
            String text=logical.toString();
            Map<String,String> parsed=read(text.getBytes(StandardCharsets.ISO_8859_1));
            if(parsed.isEmpty()) {
                out.add(new Line(start,pos,null,"="));
                continue;
            }
            int at=0;
            while(at<text.length()&&white(text.charAt(at)))at++;
            boolean escaped=false;
            int keyEnd=at;
            for(;keyEnd<text.length();keyEnd++) {
                char c=text.charAt(keyEnd);
                if(!escaped&&(c=='='||c==':'||white(c)))break;
                if(c=='\\')escaped=!escaped;
                else escaped=false;
            }
            int value=keyEnd;
            while(value<text.length()&&white(text.charAt(value)))value++;
            if(value<text.length()&&(text.charAt(value)=='='||text.charAt(value)==':'))value++;
            while(value<text.length()&&white(text.charAt(value)))value++;
            String sep=text.substring(keyEnd,value);
            if(sep.isEmpty())sep="=";
            out.add(new Line(start,pos,parsed.keySet().iterator().next(),sep));
        }
        return out;
    }
    public static byte[] rewrite(byte[] original,LinkedHashMap<String,String> edits)throws ConfigWriteException {
        try {
            read(original);
            String s=new String(original,StandardCharsets.ISO_8859_1);
            List<Line> lines=lines(s);
            Map<String,Integer> count=new HashMap<>();
            for(Line l:lines)if(l.key!=null)count.merge(l.key,1,Integer::sum);
            for(String k:edits.keySet())if(count.getOrDefault(k,0)>1)throw new ConfigWriteException("duplicate key "+k,null,List.of());
            int crlf=0,lf=0;
            for(int i=0;i<s.length();i++)if(s.charAt(i)=='\n') {
                if(i>0&&s.charAt(i-1)=='\r')crlf++;
                else lf++;
            }
            String ending=crlf>lf?"\r\n":"\n";
            StringBuilder out=new StringBuilder();
            Set<String> done=new HashSet<>();
            for(Line l:lines) {
                if(l.key==null||!edits.containsKey(l.key))out.append(s,l.start,l.end);
                else {
                    String old=s.substring(l.start,l.end);
                    String eol=old.endsWith("\r\n")?"\r\n":old.endsWith("\n")?"\n":old.endsWith("\r")?"\r":"";
                    out.append(escapeKey(l.key)).append(l.separator).append(escapeValue(edits.get(l.key))).append(eol);
                    done.add(l.key);
                }
            }
            for(var e:edits.entrySet())if(!done.contains(e.getKey())) {
                if(out.length()>0&&out.charAt(out.length()-1)!='\n'&&out.charAt(out.length()-1)!='\r')out.append(ending);
                out.append(escapeKey(e.getKey())).append('=').append(escapeValue(e.getValue())).append(ending);
            }
            return out.toString().getBytes(StandardCharsets.ISO_8859_1);
        }
        catch(IllegalArgumentException ex) {
            throw new ConfigWriteException("file is malformed; fix it by hand",ex,List.of());
        }
    }
    public static String escapeKey(String s) {
        return escape(s,true);
    }
    public static String escapeValue(String s) {
        return escape(s,false);
    }
    private static String escape(String s,boolean key) {
        Objects.requireNonNull(s);
        StringBuilder b=new StringBuilder();
        for(int i=0;i<s.length();i++) {
            char c=s.charAt(i);
            switch(c) {
                case '\\'->b.append("\\\\");
                case '\t'->b.append("\\t");
                case '\n'->b.append("\\n");
                case '\r'->b.append("\\r");
                case '\f'->b.append("\\f");
                case ' '-> {
                    if(key||i==0)b.append('\\');
                    b.append(c);
                }
                case '=',':','#','!'->b.append('\\').append(c);
                default-> {
                    if(c<0x20||c>0x7e)b.append(String.format(Locale.ROOT,"\\u%04X",(int)c));
                    else b.append(c);
                }
            }
        }
        return b.toString();
    }
}
