package lfc.android.api;

import java.util.*;

/** Pure typed catalog presentation; no session or order operation. */
public final class Round4TicketCatalogTest {
    static String id(int n){return String.format(java.util.Locale.ROOT,"00000000-0000-4000-8000-%012x",n);}
    static Map<String,Object> row(int n,long remaining,long price){
        Map<String,Object> r=new LinkedHashMap<>();
        r.put("tier_id",id(n));r.put("name","Fixture pass");r.put("price_minor",price);r.put("remaining",remaining);
        r.put("currency","USD");r.put("eligibility","verified-attendee");return r;
    }
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);System.out.println("PASS "+label);}
    static boolean rejects(List<?> rows){
        try{AttendeeFlow.catalogRows(rows);return false;}catch(java.io.IOException denied){return true;}
    }
    static Map<String,Object> changed(String key,Object value){
        Map<String,Object> result=row(3,2,2500);
        if(value==null)result.remove(key);else result.put(key,value);
        return result;
    }
    public static void main(String[] args)throws Exception{
        // Each invalid or ambiguous catalog must reject the entire response.
        // This matches the owning six-field contract, not a client eligibility decision.
        List<Boolean> valid=new ArrayList<>();
        valid.add(rejects(Arrays.asList(row(3,2,2500),row(3,2,2500))));
        valid.add(rejects(Arrays.asList(row(3,2,2500),row(3,1,4800))));
        valid.add(rejects(Arrays.asList(changed("eligibility","unknown"))));
        valid.add(rejects(Arrays.asList(changed("eligibility",null))));
        valid.add(rejects(Arrays.asList(changed("extra",true))));
        valid.add(rejects(Arrays.asList(changed("price_minor",9007199254740992L))));
        List<AttendeeFlow.Tier> requirements=AttendeeFlow.catalogRows(Arrays.asList(row(1,1,0),changed("eligibility","terms-v1")));
        valid.add(requirements.get(0).quantityHint().contains("Verified attendee required")&&requirements.get(0).quantityHint().contains("Registration-System checks eligibility"));
        valid.add(requirements.get(1).toString().contains("Registration terms required")&&requirements.get(1).quantityHint().contains("Registration terms required"));
        int failed=0;for(int i=0;i<valid.size();i++){System.out.println((valid.get(i)?"PASS":"FAIL")+" catalog integrity "+(i+1));if(!valid.get(i))failed++;}
        if(failed>0)throw new AssertionError(failed+" catalog integrity checks failed");

        List<AttendeeFlow.Tier> tiers=AttendeeFlow.catalogRows(Arrays.asList(row(1,0,0),row(2,1,0),row(3,7,2500),row(4,100,2500)));
        check(tiers.size()==4&&tiers.get(0).id.equals(id(1))&&tiers.get(3).id.equals(id(4)),"provider order unchanged");
        check(tiers.get(0).displayedLimit()==0&&tiers.get(0).quantityHint().contains("No tickets currently available"),"zero availability");
        check(tiers.get(1).displayedLimit()==1&&tiers.get(1).quantityHint().contains("Up to 1 ticket in"),"single ticket");
        check(tiers.get(2).displayedLimit()==7&&tiers.get(2).quantityHint().contains("Up to 7 tickets"),"displayed remaining bound");
        check(tiers.get(3).displayedLimit()==10&&tiers.get(3).quantityHint().contains("rechecks current availability"),"existing request cap and advisory label");
        check(tiers.get(2).toString().contains(id(3))&&tiers.get(3).toString().contains(id(4))&&tiers.get(2).toString().contains("USD 25.00"),"exact reference and recorded displayed amount");
        check(AttendeeFlow.catalogRows(Collections.emptyList()).isEmpty(),"empty catalog");
        List<Map<String,Object>> full=new ArrayList<>();
        for(int i=1;i<=500;i++)full.add(row(i,1,0));
        check(AttendeeFlow.catalogRows(full).size()==500,"existing 500-row contract");
        AttendeeFlow.CatalogPreview initial=new AttendeeFlow.CatalogPreview(tiers,null);
        check(initial.selectedIndex==0&&initial.choices.get(0) instanceof String&&initial.choices.size()==5,"fresh catalog requires an explicit tier");
        check(initial.summary.contains("4 · 3 with displayed availability"),"returned and available tier counts");
        List<AttendeeFlow.Tier> reordered=AttendeeFlow.catalogRows(Arrays.asList(row(4,3,2500),row(3,0,4800),row(2,1,0)));
        AttendeeFlow.CatalogPreview refresh=new AttendeeFlow.CatalogPreview(reordered,id(3));
        check(refresh.selectedIndex==2&&((AttendeeFlow.Tier)refresh.choices.get(2)).id.equals(id(3)),"refresh retains only exact ID despite reordering");
        check(((AttendeeFlow.Tier)refresh.choices.get(2)).displayedLimit()==0&&((AttendeeFlow.Tier)refresh.choices.get(2)).price==4800,"refreshed price and sold-out state replace previous snapshot");
        AttendeeFlow.CatalogPreview gone=new AttendeeFlow.CatalogPreview(reordered,id(1));
        check(gone.selectedIndex==0&&gone.summary.contains("Previous tier is not uniquely shown"),"removed tier does not silently select next row");
        AttendeeFlow.CatalogPreview empty=new AttendeeFlow.CatalogPreview(Collections.emptyList(),id(1));
        check(empty.choices.size()==1&&empty.selectedIndex==0&&empty.summary.contains("No tiers are currently published."),"empty refresh leaves no ticket choice");
        check(initial.summary.contains("rechecks current availability")&&tiers.get(2).price==2500,"advisory summary and original snapshot unchanged");
    }
}
