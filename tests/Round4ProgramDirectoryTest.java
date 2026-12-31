package lfc.android;

import java.util.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import lfc.android.api.StaffOperations;
import lfc.android.api.Json;

public final class Round4ProgramDirectoryTest {
    static String id(int n){return String.format(Locale.ROOT,"00000000-0000-4000-8000-%012x",n);}
    static Map<String,Object> row(Object... values){Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<values.length;i+=2)m.put((String)values[i],values[i+1]);return m;}
    static Map<String,Object> room(int n,String name){return row("id",id(n),"name",name,"capacity",45L);}
    static Map<String,Object> panel(int n,String title,String state){return row("id",id(n),"title",title,"state",state,"minutes",60L);}
    static Map<String,Object> item(int n,int app,int room,String start,String end,String state){return row("id",id(n),"application_id",id(app),"room_id",id(room),"starts_at",start,"ends_at",end,"state",state,"revision",3L);}
    static StaffOperations.Program sample(boolean limited)throws Exception{
        return StaffOperations.program(row("rooms",limited?Collections.emptyList():Arrays.asList(room(11,"Actual room"),room(2,"Actual room")),"applications",Arrays.asList(panel(11,"Actual panel","approved"),panel(12,"Actual panel","approved"),panel(13,"Actual panel","approved"),panel(14,"Review panel","pending")),"items",Arrays.asList(item(23,13,2,"2027-01-16T09:00:00.000Z","2027-01-16T10:00:00.000Z","cancelled"),item(21,11,11,"2027-01-15T23:30:00.000Z","2027-01-16T00:30:00.000Z","published")),"truncated",limited));
    }
    static StaffOperations.Vendors vendors(boolean limited)throws Exception{return StaffOperations.vendors(row("applications",Arrays.asList(row("id",id(31),"name","Same vendor","kind","dealer","review_state","approved","allocation_state","allocated","fee_minor",2500L),row("id",id(32),"name","Same vendor","kind","dealer","review_state","pending","allocation_state",null,"fee_minor",null)),"truncated",limited));}
    static void expect(boolean condition,String label){if(!condition)throw new AssertionError(label);}
    interface Check{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        if(args.length==2){String p=StaffOperationsContent.program(StaffOperations.program(Json.parse(Files.readAllBytes(Paths.get(args[0]))))),v=StaffOperationsContent.vendors(StaffOperations.vendors(Json.parse(Files.readAllBytes(Paths.get(args[1])))));expect(p.contains("Approved awaiting scheduling: 2")&&p.contains("Pending review: 1")&&p.contains("Fixture room")&&p.contains("item reference:"),"Actual Staff program projection");expect(v.contains("Pending review: 1")&&v.contains("Allocated awaiting publication: 1")&&v.contains("application reference:"),"Actual Staff vendor projection");System.out.println("2/2 actual Staff provider checks");return;}
        List<Check> checks=Arrays.asList(
            ()->{String s=StaffOperationsContent.program(sample(false));expect(s.contains("Actual room • capacity 45\nroom reference: "+id(11))&&s.contains("application reference: "+id(12)),"Exact room and application references");},
            ()->{String s=StaffOperationsContent.program(sample(false));expect(s.contains("Actual panel • published")&&s.contains("Actual room\n2027-01-15"),"Separate typed room and panel namespaces");},
            ()->{String s=StaffOperationsContent.program(sample(false));expect(s.contains("2027-01-15 UTC (1 shown)")&&s.contains("2027-01-16 UTC (1 shown)")&&s.indexOf("item reference: "+id(21))<s.indexOf("item reference: "+id(23)),"Chronological schedule groups");},
            ()->{String s=StaffOperationsContent.program(sample(false));expect(s.contains("2027-01-16T00:30:00.000Z")&&s.contains("published • revision 3")&&s.contains("item reference: "+id(21)),"Exact end, revision, item identity");},
            ()->{String s=StaffOperationsContent.program(sample(false));expect(s.contains("Pending review: 1")&&s.contains("Approved awaiting scheduling: 1"),"Cancelled item still occupies application; complete queue counts");},
            ()->{String s=StaffOperationsContent.program(sample(true));expect(s.contains("Room label unavailable")&&s.contains("Limited provider projection")&&!s.contains("Approved awaiting scheduling:"),"Limited projection does not infer unscheduled counts");},
            ()->{String s=StaffOperationsContent.vendors(vendors(false));expect(s.contains("application reference: "+id(31))&&s.contains("application reference: "+id(32))&&s.contains("USD 25.00 (not a payment status)")&&s.contains("Pending review: 1")&&s.contains("Allocated awaiting publication: 1"),"Exact vendor identities and queue/fee meaning");},
            ()->{String s=StaffOperationsContent.vendors(vendors(true));expect(s.contains("Limited provider projection")&&!s.contains("Allocated awaiting publication:"),"Partial vendor totals omitted");},
            ()->{String s=StaffOperationsContent.program(StaffOperations.program(row("rooms",Collections.emptyList(),"applications",Collections.emptyList(),"items",Collections.emptyList(),"truncated",false)));expect(s.contains("No rooms returned")&&s.contains("No applications returned")&&s.contains("No schedule items returned"),"Explicit empty projection");},
            ()->{StaffOperations.Program p=sample(false);StaffOperationsContent.program(p);expect(p.items.get(0).id.equals(id(23))&&p.items.get(1).id.equals(id(21)),"Original provider order unchanged");}
        );int pass=0;for(int i=0;i<checks.size();i++)try{checks.get(i).run();pass++;}catch(AssertionError e){System.err.println((i+1)+": "+e.getMessage());}System.out.println(pass+"/"+checks.size()+" checks");if(pass!=checks.size())System.exit(1);
    }
}
