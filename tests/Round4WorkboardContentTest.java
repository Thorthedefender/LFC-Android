package lfc.android;

import java.util.*;
import lfc.android.api.Workboard;

public final class Round4WorkboardContentTest {
    static final String EVENT="00000000-0000-4000-8000-000000000001";
    static String id(int n){return String.format(java.util.Locale.ROOT,"00000000-0000-4000-8000-%012x",n);}
    static Map<String,Object> row(Object... values){
        Map<String,Object> map=new LinkedHashMap<>();
        for(int i=0;i<values.length;i+=2)map.put((String)values[i],values[i+1]);
        return map;
    }
    static Map<String,Object> task(int n,String state){return row("id",id(n),"state",state,"title","Same fixture task","revision",0L);}
    static Workboard.View view(boolean limited,List<?> tasks,List<?> notices,List<?> inventory)throws Exception{
        return Workboard.parse(row("event_id",EVENT,"tasks",tasks,"announcements",notices,"inventory",inventory,"truncated",limited),EVENT);
    }
    static Workboard.View sample(boolean limited)throws Exception{
        return view(limited,Arrays.asList(task(10,"completed"),task(11,"assigned"),task(12,"in-progress"),task(13,"cancelled"),task(14,"in-progress")),
                    Arrays.asList(row("id",id(20),"title","Fixture notice","body","Read this notice")),
                    Arrays.asList(row("id",id(30),"name","Fixture stock","available",2L,"total",3L)));
    }
    static void expect(boolean b,String s){if(!b)throw new AssertionError(s);}
    interface Check{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        List<Check> checks=Arrays.asList(
          ()->{String s=WorkboardContent.render(sample(false));expect(s.contains("In progress (2)")&&s.contains("Assigned (1)")&&s.contains("History (2)"),"Grouped counts");},
          ()->{String s=WorkboardContent.render(sample(false));expect(s.indexOf(id(12))>=0&&s.indexOf(id(12))<s.indexOf(id(14))&&s.indexOf(id(14))<s.indexOf(id(11))&&s.indexOf(id(11))<s.indexOf(id(10))&&s.indexOf(id(10))<s.indexOf(id(13)),"Stable presentation order");},
          ()->{Workboard.View v=sample(false);String first=v.tasks.get(0).toString(),second=v.tasks.get(1).toString();expect(first.contains(id(10))&&second.contains(id(11)),"Exact task labels");},
          ()->{String s=WorkboardContent.render(sample(true));expect(s.contains("Limited owning projection")&&s.contains("task transitions disabled")&&s.contains("Tasks shown: 5"),"Explicit limited returned count");},
          ()->{String s=WorkboardContent.render(view(false,Collections.emptyList(),Collections.emptyList(),Collections.emptyList()));expect(s.contains("No tasks returned")&&s.contains("No published notices returned")&&s.contains("No listed inventory may mean no grant or no rows"),"Empty states");},
          ()->{String s=WorkboardContent.render(sample(false));expect(s.contains("Fixture notice\nRead this notice")&&s.contains("Fixture stock · 2 / 3 available"),"Notice and inventory continuity");},
          ()->{Workboard.View v=sample(false);WorkboardContent.render(v);expect(v.tasks.get(0).id.equals(id(10))&&v.tasks.get(1).id.equals(id(11))&&v.tasks.get(2).id.equals(id(12)),"Original provider order unchanged");}
        );
        int pass=0;for(int i=0;i<checks.size();i++)try{checks.get(i).run();pass++;}catch(AssertionError e){System.err.println((i+1)+": "+e.getMessage());}
        System.out.println(pass+"/"+checks.size()+" checks");if(pass!=checks.size())System.exit(1);
    }
}
