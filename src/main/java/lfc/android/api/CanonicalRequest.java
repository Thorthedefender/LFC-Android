package lfc.android.api;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;

/** Canonical scalar request body for the owning LFC command API, not a general serializer. */
final class CanonicalRequest {
    private CanonicalRequest(){}
    static byte[] encode(Map<String,Object> values) {
        if(values==null||values.size()>16)throw new IllegalArgumentException("Invalid request");
        StringBuilder out=new StringBuilder("{");
        for(Map.Entry<String,Object> item:new TreeMap<>(values).entrySet()){
            if(out.length()>1)out.append(',');
            if(!item.getKey().matches("[a-z_]{1,40}"))throw new IllegalArgumentException("Invalid request field");
            quote(out,item.getKey());out.append(':');
            Object value=item.getValue();
            if(value==null)out.append("null");
            else if(value instanceof String)quote(out,(String)value);
            else if(value instanceof Integer||value instanceof Long){
                long n=((Number)value).longValue();
                if(n< -9007199254740991L||n>9007199254740991L)throw new IllegalArgumentException("Invalid integer");
                out.append(n);
            }else if(value instanceof Boolean)out.append(value.toString());
            else throw new IllegalArgumentException("Invalid request value");
        }
        out.append('}');byte[] raw=out.toString().getBytes(StandardCharsets.UTF_8);
        if(raw.length>8192)throw new IllegalArgumentException("Request too large");
        return raw;
    }
    private static void quote(StringBuilder out,String value){
        if(value.length()>4096)throw new IllegalArgumentException("Invalid request string");
        out.append('"');
        for(int i=0;i<value.length();i++){
            char c=value.charAt(i);
            if(c=='"'||c=='\\')out.append('\\').append(c);
            else if(c=='\n')out.append("\\n");
            else if(c=='\r')out.append("\\r");
            else if(c=='\t')out.append("\\t");
            else if(c=='\b')out.append("\\b");
            else if(c=='\f')out.append("\\f");
            else if(c<32){out.append("\\u00");out.append(Character.forDigit(c>>4,16)).append(Character.forDigit(c&15,16));}
            else if(Character.isHighSurrogate(c)){
                if(i+1>=value.length()||!Character.isLowSurrogate(value.charAt(i+1)))throw new IllegalArgumentException("Invalid unicode");
                out.append(c).append(value.charAt(++i));
            }else if(Character.isLowSurrogate(c))throw new IllegalArgumentException("Invalid unicode");
            else out.append(c);
        }
        out.append('"');
    }
}
