package lfc.android;

import lfc.android.api.PublicContent;

/** Plain text presentation; neither HTML nor external media execution. */
public final class EditorialContent {
    public final String body,status;
    public EditorialContent(PublicContent content){
        StringBuilder text=new StringBuilder();
        for(PublicContent.Page page:content.pages){
            if(text.length()+page.title.length()+page.body.length()>60000)break;
            text.append(page.title).append('\n').append(page.body).append("\n\n");
        }
        for(PublicContent.Media media:content.media){
            if(text.length()+media.title.length()+media.altText.length()+media.attribution.length()>60000)break;
            text.append(media.title).append(" — ").append(media.altText).append(" (").append(media.attribution).append(")\n");
        }
        body=text.length()==0?"No published content.":text.toString();
        status="Website public publication checked at "+content.asOf+(content.truncated?"; limited result":"");
    }
}
