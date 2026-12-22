package lfc.android.api;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Bounded typed projections from owning Staff; no local permission or write authority. */
public final class StaffOperations {
    private StaffOperations(){}
    public static final class Room {
        public final String id,name;public final long capacity;
        private Room(Map<?,?> row){id=id(row.get("id"));name=text(row.get("name"),100);capacity=number(row.get("capacity"),1,10000);}
    }
    public static final class Panel {
        public final String id,title,state;public final long minutes;
        private Panel(Map<?,?> row){id=id(row.get("id"));title=text(row.get("title"),100);state=choice(row.get("state"),"pending","approved","rejected");minutes=number(row.get("minutes"),15,180);}
    }
    public static final class Item {
        public final String id,application,room,starts,ends,state;public final long revision;
        private Item(Map<?,?> row){
            id=id(row.get("id"));application=id(row.get("application_id"));room=id(row.get("room_id"));
            starts=timestamp(row.get("starts_at"));ends=timestamp(row.get("ends_at"));
            if(!Instant.parse(ends).isAfter(Instant.parse(starts)))throw bad();
            state=choice(row.get("state"),"scheduled","published","cancelled");revision=number(row.get("revision"),0,9007199254740991L);
        }
    }
    public static final class Program {
        public final List<Room> rooms;public final List<Panel> panels;public final List<Item> items;public final boolean limited;
        private Program(List<Room> rooms,List<Panel> panels,List<Item> items,boolean limited){
            this.rooms=Collections.unmodifiableList(rooms);this.panels=Collections.unmodifiableList(panels);this.items=Collections.unmodifiableList(items);this.limited=limited;
        }
    }
    public static final class Vendor {
        public final String id,name,kind,review,allocation;public final Long feeMinor;
        private Vendor(Map<?,?> row){
            id=id(row.get("id"));name=text(row.get("name"),100);kind=choice(row.get("kind"),"artist","dealer");
            review=choice(row.get("review_state"),"pending","approved","rejected");
            allocation=row.get("allocation_state")==null?null:choice(row.get("allocation_state"),"allocated","published","cancelled");
            feeMinor=row.get("fee_minor")==null?null:number(row.get("fee_minor"),0,9007199254740991L);
            if((allocation==null)!=(feeMinor==null))throw bad();
        }
    }
    public static final class Vendors {
        public final List<Vendor> applications;public final boolean limited;
        private Vendors(List<Vendor> applications,boolean limited){this.applications=Collections.unmodifiableList(applications);this.limited=limited;}
    }
    private static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid owning Staff projection");}
    private static Map<?,?> object(Object raw,String...keys){
        if(!(raw instanceof Map))throw bad();Map<?,?> row=(Map<?,?>)raw;
        if(!row.keySet().equals(new HashSet<String>(Arrays.asList(keys))))throw bad();return row;
    }
    private static List<?> rows(Object raw){if(!(raw instanceof List)||((List<?>)raw).size()>100)throw bad();return (List<?>)raw;}
    private static boolean flag(Object raw){if(!(raw instanceof Boolean))throw bad();return (Boolean)raw;}
    private static String text(Object raw,int limit){
        if(!(raw instanceof String))throw bad();String s=(String)raw;
        if(s.isEmpty()||s.codePointCount(0,s.length())>limit)throw bad();
        for(int i=0;i<s.length();){int c=s.codePointAt(i);if(Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)throw bad();i+=Character.charCount(c);}
        return s;
    }
    private static String id(Object raw){String s=text(raw,36);if(!s.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}"))throw bad();return s;}
    private static String choice(Object raw,String...choices){String s=text(raw,32);if(!Arrays.asList(choices).contains(s))throw bad();return s;}
    private static long number(Object raw,long min,long max){if(!(raw instanceof Long))throw bad();long n=(Long)raw;if(n<min||n>max)throw bad();return n;}
    private static String timestamp(Object raw){String s=text(raw,24);if(!s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z"))throw bad();Instant.parse(s);return s;}
    private static void unique(Set<String> seen,String id){if(!seen.add(id))throw bad();}
    public static Program program(Object raw)throws IOException{
        try{
            Map<?,?> root=object(raw,"rooms","applications","items","truncated");boolean limited=flag(root.get("truncated"));
            List<Room> rooms=new ArrayList<>();List<Panel> panels=new ArrayList<>();List<Item> items=new ArrayList<>();
            Set<String> roomIds=new HashSet<>(),panelIds=new HashSet<>(),itemIds=new HashSet<>(),scheduled=new HashSet<>();
            for(Object r:rows(root.get("rooms"))){Room x=new Room(object(r,"id","name","capacity"));unique(roomIds,x.id);rooms.add(x);}
            for(Object r:rows(root.get("applications"))){Panel x=new Panel(object(r,"id","title","state","minutes"));unique(panelIds,x.id);panels.add(x);}
            for(Object r:rows(root.get("items"))){Item x=new Item(object(r,"id","application_id","room_id","starts_at","ends_at","state","revision"));unique(itemIds,x.id);unique(scheduled,x.application);
                if(!limited&&(!roomIds.contains(x.room)||!panelIds.contains(x.application)))throw bad();items.add(x);}
            return new Program(rooms,panels,items,limited);
        }catch(RuntimeException invalid){throw new IOException("Invalid Staff program projection");}
    }
    public static Vendors vendors(Object raw)throws IOException{
        try{
            Map<?,?> root=object(raw,"applications","truncated");boolean limited=flag(root.get("truncated"));
            List<Vendor> result=new ArrayList<>();Set<String> ids=new HashSet<>();
            for(Object r:rows(root.get("applications"))){Vendor x=new Vendor(object(r,"id","name","kind","review_state","allocation_state","fee_minor"));unique(ids,x.id);result.add(x);}
            return new Vendors(result,limited);
        }catch(RuntimeException invalid){throw new IOException("Invalid Staff vendor projection");}
    }
    /** Resolve references using only the current returned projection. */
    public static Map<String,String> names(Program program){
        Map<String,String> names=new HashMap<>();for(Room x:program.rooms)names.put(x.id,x.name);for(Panel x:program.panels)names.put(x.id,x.title);return Collections.unmodifiableMap(names);
    }
}
