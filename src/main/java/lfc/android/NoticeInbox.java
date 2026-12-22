package lfc.android;

import lfc.android.api.PublicContent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Public in-app notices. No push subscription, account, or external transmission. */
public final class NoticeInbox {
    public static final class Notice {
        public final String id,title,body,kind;
        public final boolean unread;
        private Notice(String id,PublicContent.Page p,String kind,boolean unread){
            this.id=id;title=p.title;body=p.body;this.kind=kind;this.unread=unread;
        }
    }
    public final String eventId,asOf;
    public final List<Notice> notices;
    public NoticeInbox(PublicContent snapshot,boolean optionalNews,Set<String> seen){
        if(snapshot==null||seen==null||seen.size()>200)throw new IllegalArgumentException("Invalid notice state");
        eventId=snapshot.eventId;asOf=snapshot.asOf;List<Notice> rows=new ArrayList<>();
        for(PublicContent.Page page:snapshot.pages){
            String kind=page.slug.startsWith("emergency-")?"Emergency":page.slug.startsWith("notice-")?"Notice":page.slug.startsWith("news-")?"News":"";
            if(kind.isEmpty()||kind.equals("News")&&!optionalNews)continue;
            String id=fingerprint(snapshot.eventId,page);
            rows.add(new Notice(id,page,kind,!seen.contains(id)));
        }
        Collections.sort(rows,new java.util.Comparator<Notice>() {public int compare(Notice a,Notice b){return Integer.compare(rank(a.kind),rank(b.kind));}});
        notices=Collections.unmodifiableList(rows);
    }
    private static int rank(String kind){return kind.equals("Emergency")?0:kind.equals("Notice")?1:2;}
    private static String fingerprint(String event,PublicContent.Page page){
        try{
            byte[] hash=MessageDigest.getInstance("SHA-256").digest((event+"\0"+page.slug+"\0"+page.title+"\0"+page.body).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex=new StringBuilder(64);for(byte b:hash)hex.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return hex.toString();
        }catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
    public String text(){
        StringBuilder result=new StringBuilder();
        for(Notice n:notices){if(result.length()+n.title.length()+n.body.length()>60000)break;result.append(n.unread?"New · ":"").append(n.kind).append(" · ").append(n.title).append('\n').append(n.body).append("\n\n");}
        return result.length()==0?"No current notices.":result.toString();
    }
}
