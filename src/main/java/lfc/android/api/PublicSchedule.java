package lfc.android.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.HashSet;
import java.util.Arrays;
import java.time.Instant;
import java.io.IOException;

/** Typed allowlisted Staff public projection. No attendee or staff authentication. */
public final class PublicSchedule {
    public static final class Entry {
        public final String id,title,summary,room,startsAt,endsAt;
        private Entry(Map<?,?> m){
            keys(m,"id","title","summary","room","starts_at","ends_at");
            id=id(m.get("id"));title=str(m.get("title"),100);summary=str(m.get("summary"),500);room=str(m.get("room"),100);
            startsAt=stamp(m.get("starts_at"));endsAt=stamp(m.get("ends_at"));
            if(!Instant.parse(startsAt).isBefore(Instant.parse(endsAt)))throw bad();
        }
    }
    public final String eventId,eventLabel,startsAt,endsAt;
    public final List<Entry> entries;
    private PublicSchedule(Map<?,?> m,String expected){
        keys(m,"event_id","event_label","starts_at","ends_at","items");eventId=id(m.get("event_id"));
        if(!eventId.equals(expected))throw bad();
        eventLabel=str(m.get("event_label"),100);startsAt=stamp(m.get("starts_at"));endsAt=stamp(m.get("ends_at"));
        if(!Instant.parse(startsAt).isBefore(Instant.parse(endsAt)))throw bad();
        Object values=m.get("items");if(!(values instanceof List)||((List<?>)values).size()>500)throw bad();
        List<Entry> list=new ArrayList<>();
        for(Object entry:(List<?>)values){if(!(entry instanceof Map))throw bad();list.add(new Entry((Map<?,?>)entry));}
        entries=Collections.unmodifiableList(list);
    }
    public static PublicSchedule fetch(PublicTransport transport,String event) throws IOException {
        String expected=id(event);Object result=transport.get("/public/v1/events/"+expected+"/program");
        return fromValue(result,expected);
    }
    public static PublicSchedule fromBytes(byte[] raw,String event){return fromValue(Json.parse(raw),id(event));}
    private static PublicSchedule fromValue(Object result,String expected){
        if(!(result instanceof Map))throw bad();return new PublicSchedule((Map<?,?>)result,expected);
    }
    static void keys(Map<?,?> map,String... keys){
        if(!map.keySet().equals(new HashSet<String>(Arrays.asList(keys))))throw bad();
    }
    static String str(Object value,int max){if(!(value instanceof String)||((String)value).isEmpty()||((String)value).length()>max)throw bad();return (String)value;}
    static String id(Object value){String text=str(value,36);if(!text.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))throw bad();return text;}
    static String stamp(Object value){String text=str(value,24);if(!text.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z"))throw bad();Instant.parse(text);return text;}
    static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid public schedule projection");}
}
