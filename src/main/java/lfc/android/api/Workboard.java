package lfc.android.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Typed owning Staff workboard projection; no local authority or persisted state. */
public final class Workboard {
    private Workboard(){}
    public static final class Task {
        public final String id,title,state;public final long revision;
        private Task(Map<?,?> r){id=id(r.get("id"));title=text(r.get("title"),100,false);state=choice(r.get("state"),"assigned","in-progress","completed","cancelled");revision=number(r.get("revision"),0,9007199254740991L);}
        @Override public String toString(){return title+" · "+state+" · rev "+revision+" · "+id;}
        public boolean permits(String target,boolean manager){
            if("assigned".equals(state))return "in-progress".equals(target)||manager&&"cancelled".equals(target);
            if("in-progress".equals(state))return "completed".equals(target)||manager&&"cancelled".equals(target);
            return false;
        }
    }
    public static final class Notice {
        public final String id,title,body;
        private Notice(Map<?,?> r){id=id(r.get("id"));title=text(r.get("title"),100,false);body=text(r.get("body"),1000,true);}
    }
    public static final class Stock {
        public final String id,name;public final long total,available;
        private Stock(Map<?,?> r){id=id(r.get("id"));name=text(r.get("name"),100,false);total=number(r.get("total"),0,9007199254740991L);available=number(r.get("available"),0,total);}
    }
    public static final class View {
        public final List<Task> tasks;public final List<Notice> announcements;public final List<Stock> inventory;public final boolean limited;
        private View(List<Task> tasks,List<Notice> notices,List<Stock> stock,boolean limited){this.tasks=Collections.unmodifiableList(tasks);announcements=Collections.unmodifiableList(notices);inventory=Collections.unmodifiableList(stock);this.limited=limited;}
        public boolean matches(Task reviewed){
            if(limited||reviewed==null)return false;
            for(Task row:tasks)if(row.id.equals(reviewed.id))return row.title.equals(reviewed.title)&&row.state.equals(reviewed.state)&&row.revision==reviewed.revision;
            return false;
        }
    }
    private static IllegalArgumentException bad(){return new IllegalArgumentException("Invalid scoped Staff workboard");}
    private static Map<?,?> object(Object raw,String... keys){
        if(!(raw instanceof Map))throw bad();Map<?,?> row=(Map<?,?>)raw;
        if(!row.keySet().equals(new HashSet<String>(Arrays.asList(keys))))throw bad();return row;
    }
    private static List<?> rows(Object raw){if(!(raw instanceof List)||((List<?>)raw).size()>100)throw bad();return (List<?>)raw;}
    private static String text(Object raw,int max,boolean multiline){
        if(!(raw instanceof String))throw bad();String s=(String)raw;
        if(s.isEmpty()||s.codePointCount(0,s.length())>max)throw bad();
        for(int i=0;i<s.length();){int c=s.codePointAt(i);if(Character.getType(c)==Character.FORMAT||Character.isISOControl(c)&&!(multiline&&(c==10||c==13||c==9)))throw bad();i+=Character.charCount(c);}
        return s;
    }
    private static String id(Object raw){String s=text(raw,36,false);if(!s.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}"))throw bad();return s;}
    private static String choice(Object raw,String... values){String s=text(raw,32,false);if(!Arrays.asList(values).contains(s))throw bad();return s;}
    private static long number(Object raw,long low,long high){if(!(raw instanceof Long))throw bad();long n=(Long)raw;if(n<low||n>high)throw bad();return n;}
    private static void unique(Set<String> ids,String id){if(!ids.add(id))throw bad();}
    public static View parse(Object raw,String event)throws IOException{
        try{
            Map<?,?> root=object(raw,"event_id","tasks","announcements","inventory","truncated");
            if(!id(root.get("event_id")).equals(event)||!(root.get("truncated") instanceof Boolean))throw bad();
            List<Task> tasks=new ArrayList<>();List<Notice> notices=new ArrayList<>();List<Stock> stock=new ArrayList<>();
            Set<String> taskIds=new HashSet<>(),noticeIds=new HashSet<>(),stockIds=new HashSet<>();
            for(Object r:rows(root.get("tasks"))){Task x=new Task(object(r,"id","title","state","revision"));unique(taskIds,x.id);tasks.add(x);}
            for(Object r:rows(root.get("announcements"))){Notice x=new Notice(object(r,"id","title","body"));unique(noticeIds,x.id);notices.add(x);}
            for(Object r:rows(root.get("inventory"))){Stock x=new Stock(object(r,"id","name","total","available"));unique(stockIds,x.id);stock.add(x);}
            return new View(tasks,notices,stock,(Boolean)root.get("truncated"));
        }catch(RuntimeException invalid){throw new IOException("Invalid scoped Staff workboard");}
    }
    public static String confirmed(Object raw,String target)throws IOException{
        try{Map<?,?> row=object(raw,"state");String actual=choice(row.get("state"),"in-progress","completed","cancelled");if(!actual.equals(target))throw bad();return actual;}
        catch(RuntimeException e){throw new IOException("Unconfirmed task transition");}
    }
}
