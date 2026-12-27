package cn.studyloop.listen;
import static cn.studyloop.listen.Library.*;
import android.app.*;
import android.os.*;
import android.content.*;
import android.media.*;
import android.media.session.*;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.zip.CRC32;
import org.json.*;

public class Verify extends Instrumentation {
    volatile MainActivity a;
    @Override public void callActivityOnResume(Activity which){
        super.callActivityOnResume(which);
        if(which instanceof MainActivity)a=(MainActivity)which;
    }
    StudyService s;
    Library l;
    StringBuilder out=new StringBuilder();
    Map<String,?> original;
    File temp,idx;
    Course extra;
    void emit(String p){out.append(p).append('\n');}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    void main(Runnable work){
        final Throwable[] problem=new Throwable[1];
        runOnMainSync(()->{try{work.run();}catch(Throwable x){problem[0]=x;}});
        if(problem[0]!=null)throw new RuntimeException(problem[0]);
    }
    void req(boolean valid,String what){if(!valid)throw new AssertionError(what);}
    interface Cond {boolean check();}
    void await(String label,Cond c,long max){
        long until=SystemClock.elapsedRealtime()+max;
        boolean[] yes={false};
        do{
            main(()->yes[0]=c.check());
            if(yes[0])return;
            SystemClock.sleep(32);
        }while(SystemClock.elapsedRealtime()<until);
        if(s==null)throw new AssertionError("bind timeout "+label);throw new AssertionError("timeout "+label+" pos="+s.position+" a="+s.left+" b="+s.right+" active="+s.playing+" ready="+s.ready+" seek="+s.seeking+" round="+s.round+" wait="+s.waiting);
    }
    void silent(Cut t,String q){
        s.muted=true;
        s.choose(t,q,true,false);
        if(s.voice==null&&s.decodingJob==null&&s.player==null)throw new AssertionError("no audio output");
    }
    ReadAlong.Part lookup(Line ln){
        for(ReadAlong.Part p:a.document.rows)if(p.line==ln)return p;
        throw new AssertionError("missing text "+ln.ms);
    }
    void verifyReader(Course course){
        main(()->{
            a.concealed=false;a.showPlayer();s.delay=0;s.rate=1f;
            s.choose(course.all,FULL,false,false);s.mode(-1);
            req(a.document!=null&&a.timeA==null&&a.timeB==null&&a.loopButtons.length==3,"no A/B on indexed course");
        });
        int count=0;
        for(Cut t:course.topics){
            for(Line line:t.lines){
                main(()->{
                    ReadAlong.Part view=lookup(line);
                    req(view.performClick(),"text tap");
                    req(s.playing&&s.voice!=null&&s.left==0&&s.right==course.ms&&s.repeats==-1,"whole course scope");
                    req(s.position==line.ms&&s.voice.slice.first+s.voice.slice.offset==line.ms*24,
                         "paragraph skipped at "+t.id+" wanted "+line.ms+" got "+s.position);
                    req(view.lit&&view.isSelected(),"missing highlight");
                });count++;
            }
        }
        main(()->{
            Cut first=course.topics.get(0);
            Line l1=first.lines.get(0),l2=first.lines.get(1);
            s.choose(first,COURSE,false,false);s.mode(0);
            s.define(l1.ms+3400,l1.ms+5500);
            lookup(l1).performClick();
            req(s.left==first.a&&s.right==first.b&&s.position==l1.ms,"old A/B limits ignored");
            lookup(l2).performClick();
            req(s.left==first.a&&s.right==first.b&&s.position==l2.ms&&!s.byParagraph,"normal tap continues");
            req(lookup(l1).performLongClick()&&s.left==l1.ms&&s.right==l1.end&&s.byParagraph&&s.round==1,"long-press");
            req(a.loopButtons[0].isSelected()&&a.document.rows.size()==first.lines.size(),"keep nearby paragraphs");
            lookup(l2).performClick();
            req(s.left==l2.ms&&s.right==l2.end&&s.position==l2.ms&&s.byParagraph,"switch paragraph");
            s.move(-1,true);req(s.left==l1.ms&&s.byParagraph,"previous paragraph");
            a.loopButtons[1].performClick();
            req(!s.byParagraph&&s.left==first.a&&s.right==first.b&&a.loopButtons[1].isSelected(),"topic button");
            a.loopButtons[2].performClick();
            Cut g=course.groups.get(0);
            req(s.item==g&&s.left==g.a&&s.right==g.b&&s.repeats==0&&a.loopButtons[2].isSelected(),"chapter button");
            Cut second=course.topics.get(1);
            Line jumped=second.lines.get(0);
            lookup(jumped).performClick();
            req(s.position==jumped.ms&&s.item==g&&s.right==g.b,"tap another topic in chapter");
            a.loopButtons[0].performClick();
            req(s.byParagraph&&s.left==jumped.ms&&s.right==jumped.end,"paragraph button");
            a.loopButtons[1].performClick();
            req(s.item==second&&s.left==second.a&&s.right==second.b&&s.position==second.a,"jump back to section");
            s.pause();a.changeVisibility();
            req(a.hideWords()&&a.document.getVisibility()==android.view.View.GONE,"conceal");
            a.transcript.performClick();
            req(!a.hideWords()&&!s.playing&&a.document.getVisibility()==android.view.View.VISIBLE,"reveal without playing");
            lookup(jumped).performClick();
            req(s.playing&&s.position==jumped.ms,"tap from paused");s.pause();
        });
        emit(course.id+" "+count+" real text taps map to exact PCM frames; long press, paragraph, topic, chapter, hide/reveal OK");
    }
    void checks() throws Exception{
        req(getTargetContext().getPackageName().equals("cn.studyloop.listen.qa"),"test requires isolated app");
        // The host launches the foreground activity with ADB during the run.
        await("service",()->a!=null&&a.svc!=null,10000);
        s=a.svc;l=s.lib;original=new HashMap<>(l.prefs.getAll());
        req(s.muted,"tests require an isolated, silent package without audio focus");
        Course hr=l.courses.get(0),p=l.courses.get(1);
        req(hr.topics.size()==32&&p.topics.size()==27,"topics");
        for(Course c:Arrays.asList(hr,p)){
            int end=0;
            for(Cut t:c.topics){
                req(t.a>=end&&t.b>t.a&&t.b<=c.ms&&!t.text.isEmpty(),t.title);
                end=t.b;
            }
            VoiceTrack.Source src=VoiceTrack.Source.builtin(a.getAssets(),c);
            JSONObject json=new JSONObject(new String(Library.bytes(a.getAssets().open(c.id+".json"),2000000),"UTF-8"));
            int count=0;
            for(Cut t:c.topics){
                long expect=json.getJSONArray("items").getJSONObject(t.num-1).getLong("crc");
                VoiceTrack.Slice frames=new VoiceTrack.Slice(src,t.a,t.b,t.a,0,260,1.25f);
                byte[] block=new byte[4874];int size=(t.b-t.a)*48,skip=frames.lead*2,seen=0,passes=0;
                CRC32 crc=new CRC32();
                while(passes<2){
                    int n=frames.fill(block),cursor=0;
                    req(n==block.length,"early EOS");
                    while(cursor<n){
                        if(skip>0){req(block[cursor++]==0,"lead leak");skip--;continue;}
                        int take=Math.min(size-seen,n-cursor);
                        crc.update(block,cursor,take);cursor+=take;seen+=take;
                        if(seen==size){req(crc.getValue()==expect,"PCM mismatch at "+t.id+" round "+passes);passes++;seen=0;crc.reset();}
                    }
                }
                int edge=t.a;
                for(Line ln:t.lines){
                    req(ln.ms==edge&&ln.end>edge,"line boundaries "+t.id);
                    edge=ln.end;count++;
                }
                req(edge==t.b,"line gap");
            }
            int endGroup=0;
            for(Cut g:c.groups){req(g.a==endGroup,"chapter gap");endGroup=g.b;}
            req(endGroup==c.ms,"chapter end");
            emit(c.id+" "+c.topics.size()+" topics, "+count+" passages, "+c.groups.size()+" chapters: entire first + second pass byte checks OK");
        }
        req(MainActivity.parseTime("08:55.909")==535909,"time parser");
        req(s.muted,"QA must be silent at startup");
        Cut firstTopic=hr.topics.get(0);
        l.prefs.edit().putString("current",firstTopic.id).putInt("left",firstTopic.oldA)
            .putInt("right",firstTopic.oldB).putInt("pos."+firstTopic.id,firstTopic.oldA).remove("indexVersion").apply();
        new Library(a);
        req(l.prefs.getInt("left",-1)==firstTopic.a&&l.prefs.getInt("right",-1)==firstTopic.b
            &&l.prefs.getInt("pos."+firstTopic.id,-1)==firstTopic.a,"migrate old markers");
        l.prefs.edit().putInt("left",firstTopic.oldA+510).putInt("right",firstTopic.oldB-680)
            .putInt("pos."+firstTopic.id,firstTopic.oldA+1200).remove("indexVersion").apply();
        new Library(a);
        req(l.prefs.getInt("left",-1)==firstTopic.oldA+510&&l.prefs.getInt("right",-1)==firstTopic.oldB-680
            &&l.prefs.getInt("pos."+firstTopic.id,-1)==firstTopic.oldA+1200,"preserve manual range");
        req(hr.quietNear(firstTopic.a+430,true,950,180)==firstTopic.a,"snap to original pause");
        emit("upgrade moves automatic markers, keeps manual bounds and resume position OK");
        verifyReader(hr);verifyReader(p);
        Cut selected=hr.topics.get(17);
        main(()->{
            a.showPlayer();s.rate=1;s.delay=0;s.repeats=0;
            silent(selected,COURSE);
        });
        await("original timed knowledge item",()->s.position>=selected.a+220&&s.playing,3500);
        emit("seek PCM "+selected.title+" target="+selected.a+" now="+s.position+" service="+s.foreground);
        req(s.position<selected.a+1100&&s.foreground,"seek inaccurate");
        int A=selected.a+930,B=A+1150;
        main(()->{s.define(A,B);s.setRate(1.25f);});
        long before=SystemClock.elapsedRealtime();
        await("A-B x3",()->s.round>=4&&s.position>A+70,6500);
        long elapsed=SystemClock.elapsedRealtime()-before;
        req(elapsed>2200&&elapsed<4900,"repeat drift "+elapsed);
        emit("A-B 1.15s at 1.25x, 3 boundaries in "+elapsed+"ms");
        main(()->{s.pause();s.setRate(1);s.gap(2);s.mode(3);s.seek(B-360);s.play();});
        await("gap",()->s.waiting,2600);
        req(s.remaining>1400&&s.remaining<=2000,"gap");
        main(()->{
            if(!a.concealed){
                req(a.hideWords(),"auto hide during recall");
                a.changeVisibility();
                req(!a.hideWords(),"hint reveal");
                a.changeVisibility();
            }
        });
        await("auto-resume",()->!s.waiting&&s.round==2&&s.position>A+50,3500);
        emit("2s recall pause and auto resume OK");
        main(()->{s.gap(0);s.seek(B-320);});
        await("3x then next",()->s.item==hr.topics.get(18)&&s.playing&&s.position>s.left+40,4300);
        emit("auto next to "+s.item.title);
        main(()->{s.pause();s.setRate(1.5f);s.mode(-1);silent(p.topics.get(5),COURSE);});
        await("policy course",()->s.position>s.left+250&&s.playing,3500);
        main(()->{s.seek(s.right-470);});
        await("one then stop",()->!s.playing&&!s.foreground,2300);
        emit("policy course 1.5x and stop OK");
        main(()->{s.choose(hr.all,FULL,false,false);s.seek(535909);s.save();});
        main(()->s.preview(4800,5500));
        await("preview",()->!s.playing&&!s.previewing(),3000);
        req(s.position==535909&&s.left==0&&s.right==hr.ms,"preview lost original");
        emit("preview restored A, B and previous progress");
        req(l.prefs.getInt("pos."+hr.all.id,0)==535909,"persist");
        Cut ab=l.save(hr,"临时测试片段",A,B,"笔记",null);
        l.set(ab,TODO);l.flip(ab);
        Cut first=p.topics.get(0);if(!l.star(first))l.flip(first);
        Library again=new Library(a);Cut re=again.find(ab.id);
        req(re!=null&&re.a==A&&re.b==B&&re.text.equals("笔记")&&again.star(re)&&again.state(re)==TODO,"saved data");
        req(again.list(STAR,null).contains(re)&&again.list(STAR,null).contains(again.find(first.id)),"favorite playlist");
        emit("saved ranges, cross-course list, learning state, resume data OK");
        byte[] backup=ReviewBackup.encode(l,hr);
        l.remove(ab);
        req(l.find(ab.id)==null,"remove QA note");
        req(ReviewBackup.merge(l,hr,backup)==1,"restore missing only");
        Cut restored=hr.saved.get(hr.saved.size()-1);
        req(restored.a==A&&restored.b==B&&restored.text.equals("笔记")&&l.star(restored)&&l.state(restored)==TODO,"backup roundtrip");
        l.set(restored,DONE);
        req(ReviewBackup.merge(l,hr,backup)==0&&l.state(restored)==DONE,"idempotence");
        try{ReviewBackup.merge(l,p,backup);throw new AssertionError("wrong course accepted");}catch(IOException ok){}
        emit("review backup restore, no overwrite, duplicate prevention and course check OK");
        temp=File.createTempFile("probe",".mp3",a.getCacheDir());
        try(InputStream f=a.getAssets().open("probe.mp3");OutputStream dest=new FileOutputStream(temp)){
            byte[] buf=new byte[65536];int n;
            while((n=f.read(buf))>0)dest.write(buf,0,n);
        }
        extra=l.importAudio(Uri.fromFile(temp));l.addCourse(extra);
        main(()->{
            s.choose(extra.all,FULL,false,false);
            req(a.timeA!=null&&a.timeB!=null&&a.document==null,"unindexed audio still supports manual cuts");
        });
        idx=File.createTempFile("index",".json",a.getCacheDir());
        try(FileOutputStream f=new FileOutputStream(idx)){f.write("[{\"title\":\"片段导入\",\"a\":3000,\"b\":4600,\"text\":\"朗读稿\"}]".getBytes("UTF-8"));}
        List<Cut> list=l.parseIndex(Uri.fromFile(idx),extra);
        req(list.size()==1&&list.get(0).a==3000,"json import");
        extra.saved.addAll(list);l.writeCuts(extra);
        main(()->{s.setRate(1);s.mode(0);silent(list.get(0),CUSTOM);});
        await("external MP3 private copy",()->s.position>3210&&s.position<4500&&s.playing,3500);
        req(s.voice!=null,"imported MP3 did not use PCM");
        await("imported MP3 exact repeats",()->s.round>=2&&s.position>3080,3400);
        main(()->{s.pause();s.releasePlayer();});
        emit("local MP3 import, JSON import, playback OK");
        main(()->{
            s.mode(0);s.setRate(1);silent(hr.all,FULL);
            s.define(hr.ms-1700,hr.ms);
        });
        await("physical file boundary",()->s.round>=2&&s.position>s.left+80,5200);
        emit("whole course end repeat OK");
        main(()->{
            s.mode(0);s.setRate(1);silent(selected,COURSE);
            s.define(selected.a+1300,selected.a+3000);
        });
        await("before background",()->s.playing&&s.position>s.left+70,3500);
        MediaController ctr=new MediaController(a,s.session.getSessionToken());
        MediaController.TransportControls keys=ctr.getTransportControls();
        main(()->a.moveTaskToBack(true));
        await("background A-B",()->!a.resumed&&s.round>=2&&s.playing&&s.foreground,6500);
        emit("background loop, foreground service and MediaSession OK");
        keys.skipToNext();
        await("session next",()->s.item==hr.topics.get(18)&&s.playing,2700);
        keys.pause();await("session pause",()->!s.playing,2500);
        keys.play();await("session play",()->s.playing&&s.position>s.left+230,3200);
        keys.skipToPrevious();
        await("session previous",()->s.item==selected&&s.playing,2000);
        keys.pause();await("media pause at end",()->!s.playing,1500);
        emit("media controls previous, next, pause, resume OK");
        main(()->{
            s.setRate(2f);s.gap(0);s.mode(0);silent(p.topics.get(1),COURSE);
            s.define(s.left+1200,s.left+1700);
            for(int j=0;j<12;j++)s.seek(s.left+5*j);
        });
        await("rapid seeks and 0.5s 2x",()->s.round>=9,4200);
        req(s.position>=s.left&&s.position<s.right,"loop range");
        main(()->s.sleepAfter(520));
        await("sleep timer",()->!s.playing&&!s.foreground&&s.sleepEnd==0,2000);
        emit("rapid seeks, 8x minimum length at double speed and timer stop OK");
        main(()->{
            s.setRate(1.5f);s.warmup(450);s.mode(3);
            silent(firstTopic,COURSE);s.define(firstTopic.a,firstTopic.a+700);s.mode(3);
        });
        await("3 continuous passes",()->s.item==hr.topics.get(1)&&s.playing,4400);
        main(()->{s.pause();s.mode(0);s.setRate(1);s.gap(0);silent(hr.topics.get(0),COURSE);});
        await("passage ready",()->s.playing&&s.position>s.left+100,2000);
        Line ln=firstTopic.lines.get(1);
        main(()->s.define(ln.ms,ln.end));
        await("second passage",()->s.position>ln.ms+130&&s.position<ln.ms+850,2100);
        main(()->{s.noisy.onReceive(a,new Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY));});
        req(!s.playing&&!s.foreground,"noisy disconnect");
        emit("3-pass auto next, selected passage, headphone removal pause OK");
    }
    void restore(){
        if(original==null)return;
        main(()->{
            s.pause();s.releasePlayer();
            if(extra!=null)l.removeCourse(extra);
            SharedPreferences.Editor ed=l.prefs.edit().clear();
            for(Map.Entry<String,?> e:original.entrySet()){
                Object o=e.getValue();String k=e.getKey();
                if(o instanceof Integer)ed.putInt(k,(Integer)o);
                if(o instanceof String)ed.putString(k,(String)o);
                if(o instanceof Boolean)ed.putBoolean(k,(Boolean)o);
                if(o instanceof Float)ed.putFloat(k,(Float)o);
            }
            ed.commit();
            s.item=l.find(l.prefs.getString("current","hr/t1"));
            if(s.item==null)s.item=l.courses.get(0).topics.get(0);
            s.left=l.prefs.getInt("left",s.item.a);s.right=l.prefs.getInt("right",s.item.b);
            s.position=l.prefs.getInt("pos."+s.item.id,s.left);s.scope=l.prefs.getString("scope",Library.scope(s.item));
            s.rate=l.prefs.getFloat("rate",1);s.delay=l.prefs.getInt("delay",0);s.repeats=l.prefs.getInt("repeats",0);
            s.queue=l.list(s.scope,s.item.course);
            a.finish();
        });
        if(temp!=null)temp.delete();if(idx!=null)idx.delete();
    }
    @Override public void onStart(){
        int code=Activity.RESULT_OK;
        try{checks();emit("ALL CHECKS PASSED");}
        catch(Throwable e){emit(android.util.Log.getStackTraceString(e));code=Activity.RESULT_CANCELED;}
        finally{
            try{restore();}catch(Throwable e){emit(android.util.Log.getStackTraceString(e));code=Activity.RESULT_CANCELED;}
        }
        Bundle b=new Bundle();b.putString("stream","\n"+out.toString());finish(code,b);
    }
}
