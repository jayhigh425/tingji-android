package cn.studyloop.listen;

import java.io.*;
import java.util.*;
import org.json.*;
import android.content.SharedPreferences;
import static cn.studyloop.listen.Library.*;

/** Portable per-course review records. Only the system document picker reads or writes external files. */
final class ReviewBackup {
    static final String FORMAT="tingji-review-1";
    static final int LIMIT=16*1024*1024;
    static List<Cut> all(Course c){
        List<Cut> a=c.items();a.addAll(c.groups);a.add(c.all);return a;
    }
    static byte[] encode(Library lib,Course c)throws Exception{
        JSONArray records=new JSONArray();
        for(Cut t:all(c)){
            JSONObject entry=new JSONObject().put("key",t.key).put("state",lib.state(t)).put("star",lib.star(t));
            if(t.custom())entry.put("title",t.title).put("a",t.a).put("b",t.b).put("text",t.text);
            String key="pos."+t.id;
            if(lib.prefs.contains(key))entry.put("position",lib.prefs.getInt(key,t.a));
            records.put(entry);
        }
        JSONObject data=new JSONObject().put("format",FORMAT).put("title",c.title).put("ms",c.ms)
                .put("source",c.builtin?c.id:"local").put("bytes",c.builtin?0:lib.file(c.id).length())
                .put("records",records);
        byte[] bytes=data.toString(1).getBytes("UTF-8");
        if(bytes.length>LIMIT)throw new IOException("记录文件过大");
        return bytes;
    }
    static String unique(Cut t){return t.a+"\n"+t.b+"\n"+t.title+"\n"+t.text;}
    static int merge(Library lib,Course c,byte[] raw)throws Exception{
        if(raw.length>LIMIT)throw new IOException("记录文件过大");
        JSONObject data=new JSONObject(new String(raw,"UTF-8").replace("\ufeff",""));
        if(!FORMAT.equals(data.getString("format")))throw new IOException("请选择听记导出的复习记录");
        if(!(c.builtin?c.id:"local").equals(data.getString("source"))||c.ms!=data.getInt("ms")||
                (!c.builtin&&lib.file(c.id).length()!=data.getLong("bytes")))throw new IOException("复习记录与当前音频不匹配");
        JSONArray records=data.getJSONArray("records");
        Map<String,Cut> known=new HashMap<>();for(Cut t:c.saved)known.put(unique(t),t);
        SharedPreferences.Editor e=lib.prefs.edit();
        List<Cut> extra=new ArrayList<>();
        int changed=0;
        for(int i=0;i<records.length();i++){
            JSONObject r=records.getJSONObject(i);
            String key=r.getString("key");
            boolean modified=false;
            Cut t;
            if(key.startsWith("u")){
                int a=r.getInt("a"),b=r.getInt("b");
                String title=clean(r.getString("title"));
                if(a<0||b>c.ms||b-(long)a<500||title.isEmpty())throw new IOException("片段时间或标题无效");
                Cut candidate=new Cut(c,"u"+UUID.randomUUID(),title,a,b);candidate.text=r.optString("text","");
                String sign=unique(candidate);t=known.get(sign);
                if(t==null){t=candidate;extra.add(t);known.put(sign,t);modified=true;}
            }else{
                t=c.byKey(key);
                if(t==null||t.custom())throw new IOException("找不到对应的知识点");
            }
            int state=r.getInt("state");
            if(state<NEW||state>DONE)throw new IOException("复习状态无效");
            if(!lib.prefs.contains("s."+t.id)&&state!=NEW){e.putInt("s."+t.id,state);modified=true;}
            if(!lib.prefs.contains("f."+t.id)&&r.getBoolean("star")){e.putBoolean("f."+t.id,true);modified=true;}
            String pos="pos."+t.id;
            if(r.has("position")&&!lib.prefs.contains(pos)){
                e.putInt(pos,clamp(r.getInt("position"),t.a,t.b-1));modified=true;
            }
            if(modified)changed++;
        }
        if(!extra.isEmpty()){
            c.saved.addAll(extra);c.saved.sort((x,y)->Integer.compare(x.a,y.a));lib.writeCuts(c);
        }
        e.apply();return changed;
    }
}
