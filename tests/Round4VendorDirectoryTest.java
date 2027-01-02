package lfc.android;

import java.nio.charset.StandardCharsets;
import lfc.android.api.PublicVendors;

public final class Round4VendorDirectoryTest {
    private static final String EVENT="00000000-0000-4000-8000-000000000001";
    private static int checks;
    private static String id(int n){return String.format("00000000-0000-4000-8000-%012x",n);}
    private static String row(int n,String name,String kind){return "{\"id\":\""+id(n)+"\",\"name\":\""+name+"\",\"kind\":\""+kind+"\"}";}
    private static VendorDirectory directory(String event,String entries){return new VendorDirectory(PublicVendors.fromBytes(
        ("{\"event_id\":\""+event+"\",\"vendors\":["+entries+"]}").getBytes(StandardCharsets.UTF_8),EVENT));}
    private static void check(String label,boolean ok){if(!ok)throw new AssertionError(label);checks++;System.out.println("PASS "+label);}
    private static void deny(String label,Runnable action){try{action.run();throw new AssertionError(label);}catch(IllegalArgumentException expected){checks++;System.out.println("PASS "+label);}}
    public static void main(String[] args){
        VendorDirectory d=directory(EVENT,row(2,"Éclair Works","artist")+","+row(3,"ÉCLAIR WORKS","dealer")+","+row(4,"Straße Crafts","dealer"));
        check("exact event",EVENT.equals(d.eventId));
        check("full directory counts",d.status.contains("3 of 3 matching vendors (3 published total; 1 artists, 2 dealers)"));
        check("name normalization and exact categories",d.filter("éclair works","artist").body.contains("Éclair Works")&&!d.filter("éclair works","artist").body.contains("ÉCLAIR WORKS"));
        check("full Unicode case-fold",d.filter("STRASSE","dealer").body.contains("Straße Crafts"));
        check("duplicate display names retain exact public references",d.body.contains(id(2))&&d.body.contains(id(3)));
        check("kind filter and total count",d.filter("","dealer").status.contains("2 of 2 matching vendors (3 published total"));
        check("no matches distinct from empty publication",d.filter("not listed","").body.equals("No published vendors match your filters."));
        check("clear restores original rows",d.filter("","").body.equals(d.body));
        check("empty publication distinct",directory(EVENT,"").filter("x","artist").body.equals("No published vendors."));
        deny("wrong convention",()->directory(id(99),row(2,"Other","artist")));
        deny("duplicate exact reference",()->directory(EVENT,row(2,"One","artist")+","+row(2,"Two","dealer")));
        deny("unsupported category",()->d.filter("","staff"));
        deny("overlong query",()->d.filter(new String(new char[101]),""));
        StringBuilder rows=new StringBuilder();String name=String.format("%0100d",1);
        for(int i=0;i<500;i++){if(i>0)rows.append(",");rows.append(row(i+10,name,"artist"));}
        VendorDirectory large=directory(EVENT,rows.toString());
        check("explicit whole-row bound",large.body.length()<=60000&&large.body.endsWith("\n")&&large.status.contains("preview limited"));
        check("full source retained beyond display bound",large.status.contains("500 matching vendors (500 published total"));
        System.out.println(checks+" vendor directory checks passed");
    }
}
