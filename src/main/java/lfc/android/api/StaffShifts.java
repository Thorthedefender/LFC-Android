package lfc.android.api;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Bounded typed owning shift view. Request references come from Staff only. */
public final class StaffShifts {
    private StaffShifts(){}
    public static final class Shift {
        public final String id,department,name,starts,ends;public final long capacity;
        private Shift(Map<?,?> row){
            exact(row,"id","department_id","name","starts_at","ends_at","capacity");
            id=id(row.get("id"));department=id(row.get("department_id"));name=text(row.get("name"),100);
            starts=timestamp(row.get("starts_at"));ends=timestamp(row.get("ends_at"));
            if(starts.compareTo(ends)>=0||!(row.get("capacity") instanceof Long))throw denied();
            capacity=(Long)row.get("capacity");if(capacity<1||capacity>100)throw denied();
        }
        @Override public String toString(){return name+" • "+starts.substring(0,10)+" "+starts.substring(11,16)+" UTC · "+id;}
        public String detail(){return name+"\n"+starts+" to "+ends+" UTC\nCapacity maximum: "+capacity+" (not open places)\nDepartment reference: "+department+"\nShift reference: "+id;}
        public boolean same(Shift other){return other!=null&&id.equals(other.id)&&department.equals(other.department)&&name.equals(other.name)&&starts.equals(other.starts)&&ends.equals(other.ends)&&capacity==other.capacity;}
    }
    public static final class View{
        public final List<Shift> shifts;public final boolean limited;
        private View(List<Shift> rows,boolean limited){shifts=Collections.unmodifiableList(rows);this.limited=limited;}
        public String directoryStatus(){return "Shifts shown: "+shifts.size()+". "+(limited?"Limited owning shift projection. Requests disabled.":shifts.isEmpty()?"No accessible shifts.":"Current scoped shifts loaded; select a shift for review.");}
        public Shift current(String id){for(Shift row:shifts)if(row.id.equals(id))return row;return null;}
        public boolean matches(Shift selected){return !limited&&selected!=null&&selected.same(current(selected.id));}
    }
    public static final class Request{
        public final String id,state;
        private Request(Map<?,?> row){exact(row,"id","state");id=id(row.get("id"));state=text(row.get("state"),16);if(!state.matches("pending|approved|rejected"))throw denied();}
        public String detail(){return "Owning Staff request: "+state+"\nRequest reference: "+id+"\nA request is not an assignment unless the owning state confirms it.";}
    }
    private static IllegalArgumentException denied(){return new IllegalArgumentException("Invalid scoped shift report");}
    private static void exact(Map<?,?> row,String... keys){if(!row.keySet().equals(new HashSet<String>(Arrays.asList(keys))))throw denied();}
    private static Map<?,?> object(Object raw){if(!(raw instanceof Map))throw denied();return (Map<?,?>)raw;}
    private static String text(Object value,int max){
        if(!(value instanceof String))throw denied();String s=(String)value;if(s.isEmpty()||s.codePointCount(0,s.length())>max)throw denied();
        for(int i=0;i<s.length();){int c=s.codePointAt(i);if(Character.isISOControl(c)||Character.getType(c)==Character.FORMAT)throw denied();i+=Character.charCount(c);}return s;
    }
    private static String id(Object value){String s=text(value,36);if(!s.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}"))throw denied();return s;}
    private static String timestamp(Object v){
        String s=text(v,24);if(!s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}\\.[0-9]{3}Z")||s.startsWith("0000"))throw denied();
        try{LocalDateTime.parse(s.substring(0,s.length()-1));}catch(java.time.DateTimeException invalid){throw denied();}return s;
    }
    public static View parse(Object raw)throws IOException{
        try{
            Map<?,?> root=object(raw);exact(root,"items");Object rows=root.get("items");if(!(rows instanceof List))throw denied();
            List<?> values=(List<?>)rows;List<Shift> out=new ArrayList<>();Set<String> ids=new HashSet<>();
            for(int i=0;i<Math.min(values.size(),100);i++){Shift row=new Shift(object(values.get(i)));if(!ids.add(row.id))throw denied();out.add(row);}
            // Sort only the already retained subset; the completeness hold is unchanged.
            Collections.sort(out,(a,b)->{int byStart=a.starts.compareTo(b.starts);return byStart!=0?byStart:a.id.compareTo(b.id);});
            return new View(out,values.size()>100);
        }catch(RuntimeException invalid){throw new IOException("Invalid current shift projection");}
    }
    public static Request confirmed(Object raw)throws IOException{
        try{return new Request(object(raw));}catch(RuntimeException invalid){throw new IOException("Unconfirmed owning shift request");}
    }
}
