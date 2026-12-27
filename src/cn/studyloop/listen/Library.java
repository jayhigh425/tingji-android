package cn.studyloop.listen;

import android.content.*;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.content.res.AssetFileDescriptor;
import java.io.*;
import java.util.*;
import org.json.*;

final class Library {
    static final String FULL="full", STAR="star", REVIEW="review", COURSE="course", MASTER="master", CUSTOM="custom", CHAPTER="chapter";
    static final int NEW=0, TODO=1, DONE=2;
    static final String[] states={"未学习","待复习","已掌握"};
    static String clock(long ms) {
        long s=Math.max(ms,0)/1000;
        return s>=3600 ? String.format(Locale.ROOT,"%d:%02d:%02d",s/3600,s/60%60,s%60)
                       : String.format(Locale.ROOT,"%02d:%02d",s/60,s%60);
    }
    static String precise(long ms){ long t=Math.max(0,ms)+50; return clock(t)+"."+(t/100%10); }
    static String number(int i){return String.format(Locale.ROOT,"%02d",i);}
    static String cn(int v){return v>0 && v<=10?"一二三四五六七八九十".substring(v-1,v):""+v;}
    static int clamp(int x,int a,int b){return Math.max(a,Math.min(x,b));}
    static String clean(String name) {return name.replace('\n',' ').replace('\r',' ').trim();}
    static String speed(float rate) {return (rate==(int)rate?String.valueOf((int)rate):Float.toString(rate))+"×";}
    static class Line {
        int ms,end; String text;
        Line(int ms,int end,String text){this.ms=ms;this.end=end;this.text=text;}
    }
    static class Cut {
        final Course course;
        final String key,id;
        String title,ref="",tip="",note="",text="";
        final int a,b;
        int chapter,num,oldA,oldB;
        List<Line> lines=new ArrayList<>();
        Cut(Course c,String k,String t,int a,int b){
            course=c;key=k;id=c.id+"/"+k;title=t;this.a=oldA=a;this.b=oldB=b;
        }
        boolean timed(){return course.builtin&&!custom();}
        boolean containsTopic(Cut t){return t!=null&&course==t.course&&(full()||this==t||group()&&chapter==t.chapter);}
        Line lineAt(int position){
            for(Line ln:lines)if(position>=ln.ms&&position<ln.end)return ln;
            return null;
        }
        boolean full(){return key.equals(FULL);}
        boolean custom(){return key.startsWith("u");}
        boolean group(){return key.startsWith("g");}
        String location(){
            if(full())return "整篇音频";
            if(custom())return "我的片段";
            return course.sectionName(chapter);
        }
        boolean matches(String q){
            return (title+" "+course.title+" "+text+" "+location()).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT));
        }
    }
    static class Course {
        String id,title;
        int ms,theme;
        boolean builtin;
        byte[] peaks;
        Cut all;
        final List<Cut> topics=new ArrayList<>(), saved=new ArrayList<>(),groups=new ArrayList<>();
        final Map<Integer,String> names=new LinkedHashMap<>();
        Course(String id,String name,int len,int theme,boolean builtin){
            this.id=id;this.title=name;this.ms=len;this.theme=theme;this.builtin=builtin;
            all=new Cut(this,FULL,"整篇音频",0,len);
        }
        String sectionName(int n){
            if(!names.containsKey(n))return "知识点";
            String t=names.get(n);
            return "综合应用".equals(t)?t:"第"+cn(n)+"章  "+t;
        }
        Cut byKey(String key){
            if(key.equals(FULL))return all;
            for(Cut i:topics)if(i.key.equals(key))return i;
            for(Cut i:saved)if(i.key.equals(key))return i;
            for(Cut i:groups)if(i.key.equals(key))return i;
            return null;
        }
        Cut at(int ms){
            Cut result=null;
            for(Cut i:topics){
                if(i.a>ms)break;
                result=i;
            }
            if(result!=null&&ms<result.b)return result;
            return null;
        }
        // Pick a known splice first. Otherwise prefer the interior of a real quiet run.
        int quietNear(int at,boolean start,int before,int after){
            int dist=Integer.MAX_VALUE,best=at;
            for(Cut t:topics)for(Line ln:t.lines){
                int x=start?ln.ms:ln.end,delta=x-at;
                if(delta>=-before&&delta<=after&&Math.abs(delta)<dist){dist=Math.abs(delta);best=x;}
            }
            if(dist!=Integer.MAX_VALUE||peaks==null)return best;
            int lo=Math.max(0,(at-before-500)/50),hi=Math.min(peaks.length,(at+after+500)/50+1);
            for(int n=lo;n<hi;){
                if((peaks[n]&255)>13){n++;continue;}
                int begin=n;
                while(n<hi&&(peaks[n]&255)<=13)n++;
                if(n-begin<3)continue;
                int x=begin*50+(n-begin)*(start?20:30);
                int delta=x-at;
                if(delta>=-before&&delta<=after&&Math.abs(delta)<dist){dist=Math.abs(delta);best=x;}
            }
            return best;
        }
        Cut topicNear(int ms){
            Cut t=at(ms);
            if(t!=null)return t;
            // During a spoken chapter title, the upcoming topic supplies the first paragraph.
            for(Cut i:topics)if(i.a>ms)return i;
            return topics.isEmpty()?null:topics.get(topics.size()-1);
        }
        Cut chapterOf(Cut topic){
            if(topic!=null)for(Cut g:groups)if(g.chapter==topic.chapter)return g;
            return null;
        }
        String chapterAt(int ms){
            String label="整篇音频";
            for(Cut g:groups)if(g.a<=ms)label=g.title;
            return label;
        }
        List<Cut> items(){
            ArrayList<Cut> result=new ArrayList<>(topics);
            result.addAll(saved);
            return result;
        }
    }
    final ArrayList<Course> courses=new ArrayList<>();
    final Context app;
    final SharedPreferences prefs;
    Library(Context context){
        app=context.getApplicationContext();
        prefs=app.getSharedPreferences("study1",Context.MODE_PRIVATE);
        try{
            built("hr",0);built("policy",1);
            migrateMarks();
            JSONArray paths=new JSONArray(prefs.getString("imports","[]"));
            for(int i=0;i<paths.length();i++){
                JSONObject o=paths.getJSONObject(i);
                String id=o.getString("id");
                if(!file(id).isFile())continue;
                Course c=new Course(id,o.getString("title"),o.getInt("ms"),o.optInt("theme",2),false);
                courses.add(c);
            }
            for(Course c:courses){
                JSONArray arr=new JSONArray(prefs.getString("cuts."+c.id,"[]"));
                for(int i=0;i<arr.length();i++){
                    JSONObject o=arr.getJSONObject(i);
                    Cut u=new Cut(c,o.getString("key"),o.getString("title"),o.getInt("a"),o.getInt("b"));
                    u.text=o.optString("text","");
                    c.saved.add(u);
                }
            }
        }catch(Exception e){throw new IllegalStateException("资料读取失败",e);}
    }
    // Move only the automatic 1.0 marks. Never shift saved cuts, hand-edited boundaries or interior progress.
    void migrateMarks(){
        if(prefs.getInt("indexVersion",0)>=2)return;
        SharedPreferences.Editor e=prefs.edit();
        String last=prefs.getString("current","");
        for(Course c:courses){
            List<Cut> items=new ArrayList<>(c.topics);items.addAll(c.groups);
            for(Cut t:items){
                boolean current=last.equals(t.id);
                boolean autoA=!current||prefs.getInt("left",t.oldA)==t.oldA;
                boolean autoB=!current||prefs.getInt("right",t.oldB)==t.oldB;
                int pos=prefs.getInt("pos."+t.id,-1);
                if(current&&autoA)e.putInt("left",t.a);
                if(current&&autoB)e.putInt("right",t.b);
                if(autoA&&pos>=t.oldA&&pos<=t.oldA+80)e.putInt("pos."+t.id,t.a);
            }
        }
        e.putInt("indexVersion",2).apply();
    }
    File file(String id){return new File(app.getFilesDir(),id+".audio");}
    static byte[] bytes(InputStream in,int limit)throws IOException{
        try(InputStream src=in; ByteArrayOutputStream buf=new ByteArrayOutputStream()){
            byte[] tmp=new byte[16384];int n;
            if(src==null)throw new IOException("无法打开文件");
            while((n=src.read(tmp))!=-1){
                if(buf.size()+n>limit)throw new IOException("文件过大");
                buf.write(tmp,0,n);
            }
            return buf.toByteArray();
        }
    }
    void built(String id,int theme)throws Exception{
        JSONObject j=new JSONObject(new String(bytes(app.getAssets().open(id+".json"),4000000),"UTF-8"));
        Course c=new Course(id,j.getString("title"),j.getInt("ms"),theme,true);
        c.peaks=bytes(app.getAssets().open(id+".peaks"),5000000);
        JSONArray entries=j.getJSONArray("items"), titles=j.getJSONArray("groups"),groups=j.getJSONArray("chapters");
        for(int i=0;i<entries.length();i++){
            JSONObject o=entries.getJSONObject(i);
            Cut t=new Cut(c,"t"+(i+1),o.getString("title"),o.getInt("a"),o.getInt("b"));
            t.oldA=o.getInt("oldA");t.oldB=o.getInt("oldB");
            t.chapter=o.getInt("c");t.num=i+1;t.ref=o.getString("ref");
            t.tip=o.getString("tip");t.note=o.getString("note");
            JSONArray lines=o.getJSONArray("lines");
            for(int n=0;n<lines.length();n++){
                JSONObject ln=lines.getJSONObject(n);
                String str=ln.getString("t");
                t.text+=str;t.lines.add(new Line(ln.getInt("a"),ln.getInt("b"),str));
            }
            c.topics.add(t);
        }
        for(int i=0;i<groups.length();i++){
            JSONObject o=groups.getJSONObject(i);
            int chapter=o.getInt("c");
            c.names.put(chapter,titles.getString(chapter));
            Cut g=new Cut(c,"g"+chapter,c.sectionName(chapter),o.getInt("a"),i+1==groups.length()?c.ms:groups.getJSONObject(i+1).getInt("a"));
            g.oldA=o.getInt("oldA");g.oldB=i+1==groups.length()?c.ms:groups.getJSONObject(i+1).getInt("oldA")-15;
            g.chapter=chapter;c.groups.add(g);
        }
        courses.add(c);
    }
    Cut find(String id){
        if(id==null)return null;
        for(Course c:courses)if(id.startsWith(c.id+"/"))return c.byKey(id.substring(c.id.length()+1));
        return null;
    }
    int state(Cut i){return prefs.getInt("s."+i.id,NEW);}
    void set(Cut i,int n){prefs.edit().putInt("s."+i.id,n).apply();}
    boolean star(Cut i){return prefs.getBoolean("f."+i.id,false);}
    void flip(Cut i){prefs.edit().putBoolean("f."+i.id,!star(i)).apply();}
    List<Cut> list(String mode,Course course){
        ArrayList<Cut> out=new ArrayList<>();
        if(COURSE.equals(mode)){out.addAll(course.topics);if(out.isEmpty())out.addAll(course.saved);return out;}
        if(CUSTOM.equals(mode))return new ArrayList<>(course.saved);
        if(CHAPTER.equals(mode))return new ArrayList<>(course.groups);
        if(FULL.equals(mode)){out.add(course.all);return out;}
        for(Course c:courses){
            for(Cut i:c.items()){
                if(STAR.equals(mode) ? star(i) : state(i)==(MASTER.equals(mode)?DONE:TODO))out.add(i);
            }
        }
        return out;
    }
    static String scope(Cut item){return item.full()?FULL:item.group()?CHAPTER:item.custom()?CUSTOM:COURSE;}
    void writeCuts(Course c){
        JSONArray cuts=new JSONArray();
        try{
            for(Cut u:c.saved)cuts.put(new JSONObject().put("title",u.title).put("key",u.key).put("a",u.a).put("b",u.b).put("text",u.text));
        }catch(JSONException e){throw new IllegalStateException(e);}
        prefs.edit().putString("cuts."+c.id,cuts.toString()).apply();
    }
    void writeImports(){
        JSONArray arr=new JSONArray();
        try{
            for(Course c:courses)if(!c.builtin)arr.put(new JSONObject().put("id",c.id).put("title",c.title).put("ms",c.ms).put("theme",c.theme));
        }catch(JSONException e){throw new IllegalStateException(e);}
        prefs.edit().putString("imports",arr.toString()).apply();
    }
    void addCourse(Course c){courses.add(c);writeImports();}
    void removeCourse(Course c){
        if(c.builtin)return;
        for(Cut t:c.saved)clearMarks(t);
        courses.remove(c);
        prefs.edit().remove("cuts."+c.id).remove("last."+c.id).remove("pos."+c.all.id).apply();
        writeImports();file(c.id).delete();
    }
    void clearMarks(Cut i){prefs.edit().remove("f."+i.id).remove("s."+i.id).remove("pos."+i.id).apply();}
    void remove(Cut i){if(i.custom()){i.course.saved.remove(i);clearMarks(i);writeCuts(i.course);}}
    Cut save(Course c,String title,int a,int b,String body,Cut old){
        Cut fresh=new Cut(c,old==null?"u"+UUID.randomUUID():old.key,clean(title),a,b);
        fresh.text=body.trim();
        if(old!=null)c.saved.remove(old);
        c.saved.add(fresh);c.saved.sort((x,y)->Integer.compare(x.a,y.a));
        writeCuts(c);return fresh;
    }
    Course importAudio(Uri uri)throws Exception{
        ContentResolver cr=app.getContentResolver();
        String name="新音频";
        try(Cursor cursor=cr.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()&&cursor.getString(0)!=null)name=clean(cursor.getString(0)).replaceFirst("\\.[^.]{1,6}$","");
        }catch(Exception ignored){}
        if(name.isEmpty())name="新音频";
        String id="local_"+UUID.randomUUID();
        File dst=file(id);
        boolean ok=false;
        try{
            try(InputStream in=cr.openInputStream(uri);FileOutputStream out=new FileOutputStream(dst)){
                if(in==null)throw new IOException("无法打开所选文件");
                byte[] block=new byte[65536];int n;long total=0,limit=dst.getParentFile().getUsableSpace()-16*1024*1024;
                while((n=in.read(block))!=-1){
                    total+=n;if(total>limit)throw new IOException("手机剩余空间不足");
                    out.write(block,0,n);
                }
            }
            MediaMetadataRetriever m=new MediaMetadataRetriever();
            try{
                m.setDataSource(dst.toString());
                int len=Integer.parseInt(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                if(!"yes".equals(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))||len<500)throw new IOException("这份文件没有可播放的音频");
                Course c=new Course(id,name,len,2,false);
                ok=true;return c;
            }finally{m.release();}
        }finally{if(!ok)dst.delete();}
    }
    // A separate local JSON index can add all the sections of a new recording in one pass.
    List<Cut> parseIndex(Uri uri,Course c)throws Exception{
        String raw=new String(bytes(app.getContentResolver().openInputStream(uri),2_000_000),"UTF-8").replace("\ufeff","").trim();
        JSONArray arr=raw.startsWith("[")?new JSONArray(raw):new JSONObject(raw).getJSONArray("items");
        if(arr.length()==0||arr.length()>500)throw new IOException("每份索引需要 1 至 500 个片段");
        ArrayList<Cut> result=new ArrayList<>();
        for(int i=0;i<arr.length();i++){
            JSONObject o=arr.getJSONObject(i);
            int a=o.getInt("a"),b=o.getInt("b");
            String name=clean(o.getString("title"));
            if(a<0||a>=c.ms||Math.min((long)c.ms,b)-a<500||b>c.ms+100L||name.isEmpty()||name.length()>120)throw new IOException("索引第 "+(i+1)+" 项的时间或标题不正确");
            Cut u=new Cut(c,"u"+UUID.randomUUID(),name,a,Math.min(c.ms,b));
            u.text=o.optString("text","");
            if(u.text.isEmpty() && o.has("lines")){
                JSONArray ls=o.getJSONArray("lines");
                for(int j=0;j<ls.length();j++)u.text+=ls.getJSONObject(j).getString("t");
            }
            result.add(u);
        }
        return result;
    }
}
