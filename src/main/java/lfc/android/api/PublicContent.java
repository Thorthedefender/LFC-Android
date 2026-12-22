package lfc.android.api;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Typed public editorial projection. No draft, rights-holder or protected data. */
public final class PublicContent {
    public static final class Page {
        public final String slug,title,body;
        private Page(Map<?,?> m) {
            PublicSchedule.keys(m,"slug","title","body");
            slug=PublicSchedule.str(m.get("slug"),80);
            if(!slug.matches("[a-z0-9]+(-[a-z0-9]+){0,7}")||
                !(slug.matches("event-home|venue-travel|faq|policies|support|contact")||
                slug.startsWith("news-")||slug.startsWith("notice-")||slug.startsWith("emergency-")))throw PublicSchedule.bad();
            title=PublicSchedule.str(m.get("title"),150);
            body=PublicSchedule.str(m.get("body"),12000);
        }
    }
    public static final class Media {
        public final String id,title,altText,attribution,path;
        private Media(Map<?,?> m,String org,String event) {
            PublicSchedule.keys(m,"asset_id","title","alt_text","attribution","path");
            id=PublicSchedule.id(m.get("asset_id")); title=PublicSchedule.str(m.get("title"),100);
            altText=PublicSchedule.str(m.get("alt_text"),200);attribution=PublicSchedule.str(m.get("attribution"),200);
            path=PublicSchedule.str(m.get("path"),200);
            if(!path.equals("/events/"+org+"/"+event+"/media/"+id+".png"))throw PublicSchedule.bad();
        }
    }
    public final String orgId,eventId,asOf;
    public final List<Page> pages;
    public final List<Media> media;
    public final boolean truncated;
    private PublicContent(Object data,String org,String event){
        if(!(data instanceof Map))throw PublicSchedule.bad();
        Map<?,?> m=(Map<?,?>)data;
        PublicSchedule.keys(m,"org_id","event_id","as_of","pages","media","truncated");
        orgId=PublicSchedule.id(m.get("org_id"));eventId=PublicSchedule.id(m.get("event_id"));
        if(!org.equals(orgId)||!event.equals(eventId))throw PublicSchedule.bad();
        asOf=PublicSchedule.stamp(m.get("as_of"));
        if(!(m.get("truncated") instanceof Boolean))throw PublicSchedule.bad();
        truncated=(Boolean)m.get("truncated");
        List<Page> pp=new ArrayList<>();Set<String> slugs=new HashSet<>();
        for(Object value:rows(m.get("pages"))){Page p=new Page(map(value));if(!slugs.add(p.slug))throw PublicSchedule.bad();pp.add(p);}
        pages=Collections.unmodifiableList(pp);
        List<Media> mm=new ArrayList<>();Set<String> ids=new HashSet<>();
        for(Object value:rows(m.get("media"))){Media asset=new Media(map(value),org,event);if(!ids.add(asset.id))throw PublicSchedule.bad();mm.add(asset);}
        media=Collections.unmodifiableList(mm);
    }
    private static List<?> rows(Object data){if(!(data instanceof List)||((List<?>)data).size()>100)throw PublicSchedule.bad();return (List<?>)data;}
    private static Map<?,?> map(Object data){if(!(data instanceof Map))throw PublicSchedule.bad();return (Map<?,?>)data;}
    public static PublicContent fetch(PublicTransport transport,String org,String event) throws IOException {
        org=PublicSchedule.id(org);event=PublicSchedule.id(event);
        return new PublicContent(transport.get("/public/v1/orgs/"+org+"/events/"+event+"/content"),org,event);
    }
    public static PublicContent fromBytes(byte[] raw,String org,String event){return new PublicContent(Json.parse(raw),PublicSchedule.id(org),PublicSchedule.id(event));}
}
