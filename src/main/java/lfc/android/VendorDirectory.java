package lfc.android;

import lfc.android.api.PublicVendors;

/** Current public directory only: no private applications, fees or cached publication. */
public final class VendorDirectory {
    public static final int MAX_QUERY=100;
    private static final int MAX_BODY=60000;
    public final String eventId,body,status;
    private final PublicVendors source;

    public VendorDirectory(PublicVendors source){this(source,"","");}
    public VendorDirectory filter(String query,String kind){return new VendorDirectory(source,query,kind);}

    private VendorDirectory(PublicVendors source,String query,String kind){
        if(source==null||query==null||query.length()>MAX_QUERY||kind==null||
           !(kind.isEmpty()||"artist".equals(kind)||"dealer".equals(kind)))throw new IllegalArgumentException("Invalid vendor filter");
        this.source=source;eventId=source.eventId;
        String normalized=ScheduleSearchFold.fold(query).replaceAll("[\\s\\p{Z}]+"," ").trim();
        String[] terms=normalized.isEmpty()?new String[0]:normalized.split(" ");
        java.util.Map<String,Integer> counts=new java.util.HashMap<>();
        for(PublicVendors.Entry row:source.entries){
            String name=ScheduleSearchFold.fold(row.name);
            counts.put(name,counts.containsKey(name)?counts.get(name)+1:1);
        }
        StringBuilder b=new StringBuilder();
        int artists=0,dealers=0,matched=0,shown=0;
        boolean limited=false;
        for(PublicVendors.Entry row:source.entries){
            if("artist".equals(row.kind))artists++;else dealers++;
            if(!kind.isEmpty()&&!kind.equals(row.kind))continue;
            String name=ScheduleSearchFold.fold(row.name);
            boolean matches=true;
            for(String term:terms)if(!name.contains(term)){matches=false;break;}
            if(!matches)continue;
            matched++;
            String line=row.name+" ("+("artist".equals(row.kind)?"Artist":"Dealer")+")"+
                (counts.get(name)>1?" · Ref "+row.id:"")+"\n";
            if(limited||b.length()+line.length()>MAX_BODY){limited=true;continue;}
            b.append(line);shown++;
        }
        body=source.entries.isEmpty()?"No published vendors.":matched==0?"No published vendors match your filters.":b.toString();
        status="Verified Staff-System directory at last fetch · "+shown+" of "+matched+" matching vendors ("+
            source.entries.size()+" published total; "+artists+" artists, "+dealers+" dealers)"+
            (limited?" (preview limited; narrow your search).":".")+" Refresh to check publication changes.";
    }
}
