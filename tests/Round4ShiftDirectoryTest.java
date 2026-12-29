package lfc.android.api;

import java.util.*;

public final class Round4ShiftDirectoryTest {
    static String id(int n){return String.format(Locale.ROOT,"00000000-0000-4000-8000-%012x",n);}
    static Map<String,Object> row(int n,int department,String start,String end){
        Map<String,Object> m=new LinkedHashMap<>();
        m.put("id",id(n));m.put("department_id",id(department));m.put("name","Registration desk");
        m.put("starts_at",start);m.put("ends_at",end);m.put("capacity",10L);return m;
    }
    static StaffShifts.View view(List<?> rows)throws Exception{
        return StaffShifts.parse(Collections.singletonMap("items",rows));
    }
    static Map<String,Object> early(int n,int d){
        return row(n,d,"2027-01-02T23:00:00.000Z","2027-01-03T01:00:00.000Z");
    }
    static Map<String,Object> later(int n,int d){
        return row(n,d,"2027-01-03T03:00:00.000Z","2027-01-03T05:00:00.000Z");
    }
    static StaffShifts.View sample()throws Exception{return view(Arrays.asList(later(12,20),early(11,21),early(10,20)));}
    static void expect(boolean b,String s){if(!b)throw new AssertionError(s);}
    interface Check{void run()throws Exception;}
    public static void main(String[] args)throws Exception{
        List<Check> checks=Arrays.asList(
            ()->{StaffShifts.View v=sample();expect(v.shifts.get(0).id.equals(id(10))&&v.shifts.get(1).id.equals(id(11))&&v.shifts.get(2).id.equals(id(12)),"Chronological, exact ID ties");},
            ()->{StaffShifts.View v=sample();String a=v.current(id(10)).toString(),b=v.current(id(11)).toString();expect(!a.equals(b)&&a.contains(id(10))&&b.contains(id(11)),"Identical shifts disambiguated");},
            ()->{String s=sample().current(id(11)).detail();expect(s.contains(id(21))&&s.contains(id(11)),"Exact department and shift references");},
            ()->{String s=sample().current(id(10)).detail();expect(s.contains("2027-01-03T01:00:00.000Z")&&s.contains("not open places"),"Exact midnight end, capacity advisory");},
            ()->{StaffShifts.View v=sample();expect(v.matches(v.current(id(11))),"Same selection remains usable");},
            ()->{List<Object> rows=new ArrayList<>();for(int n=0;n<101;n++)rows.add(early(n+100,20));StaffShifts.View v=view(rows);expect(v.limited&&v.shifts.size()==100&&v.current(id(200))==null&&!v.matches(v.shifts.get(0)),"Original bounded subset and incomplete hold");},
            ()->{expect(view(Collections.emptyList()).shifts.isEmpty(),"Empty list");},
            ()->{expect(sample().directoryStatus().contains("Shifts shown: 3")&&view(Collections.emptyList()).directoryStatus().contains("Shifts shown: 0"),"Visible returned counts");}
        );
        int pass=0;for(int i=0;i<checks.size();i++)try{checks.get(i).run();pass++;}catch(AssertionError e){System.err.println((i+1)+": "+e.getMessage());}
        System.out.println(pass+"/"+checks.size()+" checks");if(pass!=checks.size())System.exit(1);
    }
}
