package com.temog.notminelegacy.buildingbridges.configui.model;
import java.util.*;
public final class ConfigValues {
    private ConfigValues() {
    }
    /** Largest encoded value the wire carries; validation keeps every saved value within it. */
    public static final int MAX_ENCODED_CHARS = 16_384;
    /** Encoded length without building the string; -1 if the value cannot be encoded. */
    public static long encodedLength(Object v) {
        if (v instanceof List<?> l) {
            long n = 2 + String.valueOf(l.size()).length() + 1;
            for (Object e : l) {
                if (!(e instanceof String s)) return -1;
                n += String.valueOf(s.length()).length() + 1 + s.length();
            }
            return n;
        }
        try {
            return encode(v).length();
        } catch (RuntimeException e) {
            return -1;
        }
    }
    /** True when the value encodes within {@link #MAX_ENCODED_CHARS}. */
    public static boolean encodable(Object v) {
        long n = encodedLength(v);
        return n >= 0 && n <= MAX_ENCODED_CHARS;
    }
    public static String encode(Object v) {
        if (v == null) return "u:";
        if (v instanceof Boolean) return "b:" + v;
        if (v instanceof Integer) return "i:" + v;
        if (v instanceof Long) return "l:" + v;
        if (v instanceof Double d && Double.isFinite(d)) return "d:" + d;
        if (v instanceof String) return "s:" + v;
        if (v instanceof List<?> l) {
            StringBuilder b=new StringBuilder("L:"+l.size()+"|");
            for(Object e:l) {
                if (!(e instanceof String s)) throw new IllegalArgumentException("Not a string list");
                b.append(s.length()).append(':').append(s);
            }
            return b.toString();
        }
        throw new IllegalArgumentException("Unsupported value");
    }
    public static Object decode(String s) {
        return decode(s,512,Integer.MAX_VALUE);
    }
    public static Object decode(String s,int maxListElements,int maxTotalChars) {
        if (s==null || maxListElements<0 || maxTotalChars<0 || s.length()>maxTotalChars || s.length()<2 || s.charAt(1)!=':') throw new IllegalArgumentException("Invalid value");
        String p=s.substring(2);
        try {
            return switch(s.charAt(0)) {
                case 'u' -> {
                    if(!p.isEmpty()) throw new IllegalArgumentException("Unknown payload");
                    yield null;
                }
                case 'b' -> {
                    if(!p.equals("true")&&!p.equals("false")) throw new IllegalArgumentException("Boolean");
                    yield Boolean.valueOf(p);
                }
                case 'i' -> Integer.valueOf(p);
                case 'l' -> Long.valueOf(p);
                case 'd' -> {
                    double d=Double.parseDouble(p);
                    if(!Double.isFinite(d)) throw new IllegalArgumentException("Non-finite");
                    yield d;
                }
                case 's' -> p;
                case 'L' -> {
                    int bar=p.indexOf('|');
                    if(bar<1) throw new IllegalArgumentException("List count");
                    int n=count(p.substring(0,bar));
                    if(n>maxListElements || n>(p.length()-bar-1)/2) throw new IllegalArgumentException("List too large");
                    List<String> out=new ArrayList<>(n);
                    int at=bar+1;
                    for(int i=0;i<n;i++) {
                        int colon=p.indexOf(':',at);
                        if(colon<at) throw new IllegalArgumentException("List length");
                        int len=count(p.substring(at,colon));
                        at=colon+1;
                        if(len>p.length()-at) throw new IllegalArgumentException("Truncated list");
                        out.add(p.substring(at,at+len));
                        at+=len;
                    }
                    if(at!=p.length()) throw new IllegalArgumentException("Trailing list data");
                    yield List.copyOf(out);
                }
                default -> throw new IllegalArgumentException("Unknown tag");
            };
        }
        catch(NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number",e);
        }
    }
    private static int count(String s) {
        if(s.isEmpty() || !s.chars().allMatch(c->c>='0'&&c<='9')) throw new IllegalArgumentException("Invalid count");
        return Integer.parseInt(s);
    }
    public static boolean same(Object a,Object b) {
        if(a==null||b==null) return a==b;
        if(a instanceof List<?> x && b instanceof List<?> y) {
            if(x.size()!=y.size()) return false;
            for(int i=0;i<x.size();i++) if(!same(x.get(i),y.get(i))) return false;
            return true;
        }
        if(a instanceof Number x && b instanceof Number y) {
            boolean xd=x instanceof Double, yd=y instanceof Double;
            // == treats 0.0 and -0.0 as equal; NaN never passes validation.
            if(xd&&yd) return x.doubleValue()==y.doubleValue();
            if(!xd&&!yd) return x.longValue()==y.longValue();
            double d=xd?x.doubleValue():y.doubleValue();
            long l=xd?y.longValue():x.longValue();
            return Double.isFinite(d) && d>=-0x1.0p63 && d<0x1.0p63 && d==Math.rint(d) && (long)d==l;
        }
        return a.equals(b);
    }
    public static String display(Object v) {
        return v==null ? "Unknown" : String.valueOf(v);
    }
}
