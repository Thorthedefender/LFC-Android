package lfc.android;

import lfc.android.api.PublicContent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Bounded public image preview; the provider permits only normalized PNG bytes. */
public final class GalleryContent {
    public static final class Entry {
        public final PublicContent.Media meta;
        public final byte[] png;
        private Entry(PublicContent.Media m,byte[] data){meta=m;png=data;}
    }
    public final List<Entry> entries;
    public GalleryContent(PublicFeed feed,PublicContent data)throws Exception{
        List<Entry> list=new ArrayList<>();
        for(PublicContent.Media item:data.media){
            if(list.size()>=3)break;
            try{list.add(new Entry(item,feed.media(item)));}catch(java.io.IOException unavailable){/* metadata remains in public content */}
        }
        entries=Collections.unmodifiableList(list);
    }
}
