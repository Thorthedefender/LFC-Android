package lfc.android.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.io.IOException;

/** Current approved public dealer/artist projection, no application or fee records. */
public final class PublicVendors {
    public static final class Entry {
        public final String id,name,kind;
        private Entry(Map<?,?> m){
            PublicSchedule.keys(m,"id","name","kind");
            id=PublicSchedule.id(m.get("id"));name=PublicSchedule.str(m.get("name"),100);kind=PublicSchedule.str(m.get("kind"),20);
            if(!kind.equals("dealer")&&!kind.equals("artist"))throw PublicSchedule.bad();
        }
    }
    public final List<Entry> entries;
    private PublicVendors(Object value,String event){
        if(!(value instanceof Map))throw PublicSchedule.bad();
        Map<?,?> m=(Map<?,?>)value;PublicSchedule.keys(m,"event_id","vendors");
        if(!event.equals(PublicSchedule.id(m.get("event_id"))))throw PublicSchedule.bad();
        Object rows=m.get("vendors");
        if(!(rows instanceof List)||((List<?>)rows).size()>500)throw PublicSchedule.bad();
        List<Entry> list=new ArrayList<>();
        for(Object row:(List<?>)rows){if(!(row instanceof Map))throw PublicSchedule.bad();list.add(new Entry((Map<?,?>)row));}
        entries=Collections.unmodifiableList(list);
    }
    public static PublicVendors fetch(PublicTransport client,String event) throws IOException {
        String id=PublicSchedule.id(event);
        return new PublicVendors(client.get("/public/v1/events/"+id+"/vendors"),id);
    }
}
