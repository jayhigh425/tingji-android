package cn.studyloop.listen;

import android.app.*;
import android.content.*;
import java.util.concurrent.*;
import java.io.File;
import android.media.*;
import android.media.session.*;
import android.os.*;
import android.widget.Toast;
import java.util.*;
import static cn.studyloop.listen.Library.*;

public class StudyService extends Service {
    static final String CHANNEL="study_audio";
    static final int NOTIFY=17;
    final Handler h=new Handler(Looper.getMainLooper());
    Library lib; Cut item; List<Cut> queue; String scope;
    int left,right,position,repeats,round=1,delay,remaining;
    float rate;
    boolean playing,waiting,ready,seeking,foreground,interrupted,byParagraph;
    private boolean changing,hasFocus;
    String opened="";
    long gapEnd,nextSave,sleepEnd;
    final Runnable stopAtTime=()->{
        sleepEnd=0;
        if(playing||interrupted){pause();msg("定时时间到，已暂停");}
    };
    void sleepAfter(long ms){
        h.removeCallbacks(stopAtTime);
        sleepEnd=ms>0?SystemClock.elapsedRealtime()+ms:0;
        if(ms>0)h.postDelayed(stopAtTime,ms);
    }
    MediaPlayer player;
    VoiceTrack voice;
    final ExecutorService decoding=Executors.newSingleThreadExecutor();
    Future<?> decodingJob;
    int generation,rangeA,rangeB;
    boolean muted;
    long lastAudio;
    int[] previewState;
    boolean previewing(){return previewState!=null;}
    void preview(int from,int to){
        if(playing||previewing())pause();
        previewState=new int[]{left,right,position,repeats,round};
        left=position=from;right=to;round=1;repeats=-1;play();
    }
    void cancelPreview(){
        if(previewState==null)return;
        int[] state=previewState;previewState=null;
        left=state[0];right=state[1];position=state[2];repeats=state[3];round=state[4];
    }
    void stopPreview(){if(previewing())pause();}
    int warmup(){return lib.prefs.getInt("warmup",260);}
    void warmup(int ms){lastAudio=0;lib.prefs.edit().putInt("warmup",ms).apply();}
    int preferredMode(){return lib.prefs.getInt("playMode",0);}
    AudioManager audio;
    AudioFocusRequest focus;
    MediaSession session;
    PowerManager.WakeLock wake;
    final AudioAttributes attrs=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    interface Listener {void changed(boolean rebuild);}
    Listener listener;
    public class Local extends Binder { StudyService get(){return StudyService.this;} }
    final Local binder=new Local();
    public IBinder onBind(Intent i){return binder;}
    final BroadcastReceiver noisy=new BroadcastReceiver(){
        public void onReceive(Context c,Intent i){if(playing||interrupted)pause();}
    };
    @Override public void onCreate(){
        super.onCreate();
        lib=new Library(this);
        muted=getPackageName().endsWith(".qa");
        SharedPreferences p=lib.prefs;
        item=lib.find(p.getString("current",""));
        if(item==null)item=lib.courses.get(0).topics.get(0);
        scope=p.getString("scope",Library.scope(item));
        queue=lib.list(scope,item.course);
        if(!queue.contains(item)){scope=Library.scope(item);queue=lib.list(scope,item.course);}
        boolean restoring=item.id.equals(p.getString("current",""));
        left=restoring?p.getInt("left",item.a):item.a;
        right=restoring?p.getInt("right",item.b):item.b;
        if(left<0||right>item.course.ms||right-left<500){left=item.a;right=item.b;}
        position=clamp(p.getInt("pos."+item.id,left),left,right-1);
        if(restoring&&item.timed()){
            Cut t=item.course.at(left);
            Line ln=t==null?null:t.lineAt(left);
            byParagraph=ln!=null&&ln.ms==left&&ln.end==right&&(modified()||p.getBoolean("byParagraph",false));
        }
        rate=p.getFloat("rate",1f);
        delay=p.getInt("delay",0);
        repeats=p.getInt("repeats",0);
        audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"tingji:loop");
        wake.setReferenceCounted(false);
        focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs).setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(change->{
                    if(change==AudioManager.AUDIOFOCUS_GAIN){
                        if(interrupted){interrupted=false;play();}
                    }else if(change==AudioManager.AUDIOFOCUS_LOSS){pause();}
                    else if(playing){if(previewing())pause();else{interrupted=true;hold(true);}}
                },h).build();
        session=new MediaSession(this,"听记");
        session.setCallback(new MediaSession.Callback(){
            public void onPlay(){play();}
            public void onPause(){pause();}
            public void onStop(){pause();}
            public void onSkipToNext(){move(1,true);}
            public void onSkipToPrevious(){move(-1,true);}
            public void onFastForward(){jump(5000);}
            public void onRewind(){jump(-5000);}
            public void onSeekTo(long pos){seek(left+(int)Math.min(Integer.MAX_VALUE-left,Math.max(0L,pos)));}
        });
        session.setSessionActivity(openApp());
        IntentFilter filter=new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(noisy,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(noisy,filter);
        NotificationChannel channel=new NotificationChannel(CHANNEL,"听记播放",NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);channel.setSound(null,null);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
        mediaInfo();
    }
    PendingIntent openApp(){
        Intent i=new Intent(this,MainActivity.class).setAction("cn.studyloop.PLAYER")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this,1,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    PendingIntent action(String a){
        return PendingIntent.getService(this,a.hashCode(),new Intent(this,StudyService.class).setAction(a),PendingIntent.FLAG_IMMUTABLE);
    }
    Notification note(){
        return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.sound).setContentIntent(openApp())
                .setContentTitle(item.title).setContentText(item.course.title+"  ·  "+modeLabel())
                .setCategory(Notification.CATEGORY_TRANSPORT).setOnlyAlertOnce(true).setOngoing(playing)
                .setShowWhen(false).setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(new Notification.Action.Builder(R.drawable.prev,"上一段",action("prev")).build())
                .addAction(new Notification.Action.Builder(playing?R.drawable.pause:R.drawable.play,playing?"暂停":"播放",action(playing?"pause":"play")).build())
                .addAction(new Notification.Action.Builder(R.drawable.next,"下一段",action("next")).build())
                .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1,2)).build();
    }
    void mediaInfo(){
        session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,item.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST,item.course.title+" · "+modeLabel())
                .putLong(MediaMetadata.METADATA_KEY_DURATION,right-left).build());
        mediaState();
    }
    void mediaState(){
        long flags=PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|
                PlaybackState.ACTION_STOP|PlaybackState.ACTION_SEEK_TO|PlaybackState.ACTION_SKIP_TO_NEXT|
                PlaybackState.ACTION_SKIP_TO_PREVIOUS|PlaybackState.ACTION_REWIND|PlaybackState.ACTION_FAST_FORWARD;
        session.setPlaybackState(new PlaybackState.Builder().setActions(flags)
                .setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,position-left,
                        playing&&!waiting?rate:0,SystemClock.elapsedRealtime()).build());
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null && i.getAction()!=null)switch(i.getAction()){
            case "prev":move(-1,true);break;
            case "next":move(1,true);break;
            case "pause":pause();break;
            case "play":play();break;
        }
        if(!playing&&!interrupted)stopSelf();
        return START_NOT_STICKY;
    }
    void save(){
        if(previewing())return;
        lib.prefs.edit().putString("current",item.id).putString("scope",scope)
                .putString("last."+item.course.id,item.id).putInt("left",left).putInt("right",right)
                .putInt("pos."+item.id,position).putFloat("rate",rate).putInt("delay",delay)
                .putInt("repeats",repeats).putBoolean("byParagraph",byParagraph).apply();
        nextSave=SystemClock.elapsedRealtime()+3500;
    }
    void update(boolean rebuild){
        save();mediaInfo();
        if(foreground)getSystemService(NotificationManager.class).notify(NOTIFY,note());
        if(listener!=null)listener.changed(rebuild);
    }
    boolean modified(){return left!=item.a||right!=item.b;}
    String loopLabel(){
        if(byParagraph)return "本段循环";
        if(modified())return "选段循环";
        return item.full()?"整篇循环":item.group()?"本章循环":item.num>0?"本节循环":"片段循环";
    }
    String modeLabel(){return repeats==0?loopLabel():repeats<0?"播完暂停":repeats==1?"顺序播放":repeats+" 遍后下一段";}
    String hint(){
        if(previewing())return "试听中";
        if(waiting)return "留白复述  "+((remaining+999)/1000)+" 秒";
        if(!playing)return position==left?"待播放":"已暂停";
        if(!ready||seeking)return "准备播放";
        return repeats==0?"循环第 "+round+" 遍":repeats<=1?modeLabel():"第 "+round+" / "+repeats+" 遍";
    }
    void choose(Cut t,String which,boolean auto,boolean resume){
        if(t==null)return;
        stopPreview();
        if(resume&&t==item&&which.equals(scope)){if(auto)play();return;}
        int pos=resume?lib.prefs.getInt("pos."+t.id,t.a):t.a;
        select(t,which,auto,t.a,t.b,pos,repeats,false,true);
    }
    // Install the target range and playhead together, before writing even one buffer.
    // In particular, an old hand-drawn A/B must never clamp a tapped paragraph.
    private void select(Cut t,String which,boolean auto,int a,int b,int from,int times,boolean paragraph,boolean rebuild){
        stopPreview();
        save();haltPlayer();cancelWait();playing=false;interrupted=false;round=1;
        if(t!=item||!which.equals(scope)||rebuild){
            item=t;scope=which;queue=lib.list(scope,t.course);
            if(!queue.contains(t)){scope=Library.scope(t);queue=lib.list(scope,t.course);}
        }
        left=a;right=b;position=clamp(from,a,b-1);repeats=times;byParagraph=paragraph;
        if(auto)play();else hold(false);
        if(rebuild)update(true);
    }
    void readRange(Cut base,Line one,int from,int times){
        if(base==null||!base.timed())return;
        int a=one==null?base.a:one.ms,b=one==null?base.b:one.end;
        if(a<base.a||b>base.b||a>=b||from<a||from>=b)return;
        String order=base==item?scope:Library.scope(base);
        select(base,order,true,a,b,from,times,one!=null,base!=item);
    }
    void readParagraph(Cut topic,Line ln,boolean loop){
        if(topic==null||ln==null||!topic.lines.contains(ln))return;
        Cut base=item.containsTopic(topic)?item:topic;
        readRange(base,loop||byParagraph?ln:null,ln.ms,loop?0:repeats);
    }
    Line adjacent(int dir){
        Line before=null;
        for(Cut t:item.course.topics)if(item.containsTopic(t))for(Line ln:t.lines){
            if(dir>0&&ln.ms>=right)return ln;
            if(dir<0&&ln.end<=left)before=ln;
        }
        return before;
    }
    private boolean stepParagraph(int dir,boolean auto){
        if(!byParagraph)return false;
        Cut next=item;Line ln=adjacent(dir);
        if(ln==null&&!queue.isEmpty()){
            int index=queue.indexOf(item);
            if(index<0)return false;
            next=queue.get((index+dir+queue.size())%queue.size());
            if(!next.timed())return false;
            for(Cut t:next.course.topics)if(next.containsTopic(t)&&!t.lines.isEmpty()){
                ln=dir>0?t.lines.get(0):t.lines.get(t.lines.size()-1);
                if(dir>0)break;
            }
        }
        if(ln==null)return false;
        select(next,scope,auto,ln.ms,ln.end,ln.ms,repeats,true,next!=item);return true;
    }
    void move(int dir,boolean auto){
        stopPreview();
        if(stepParagraph(dir,auto))return;
        int n=queue.indexOf(item);
        if(queue.size()<=1||n<0){seek(left);if(auto)play();return;}
        choose(queue.get((n+dir+queue.size())%queue.size()),scope,auto,false);
    }
    void define(int a,int b){
        stopPreview();
        if(a<0||b>item.course.ms||b-a<500){msg("片段至少保留 0.5 秒");return;}
        byParagraph=false;left=a;right=b;round=1;repeats=0;cancelWait();
        seek(left);update(false);
    }
    int liveStart(){
        if(!playing||waiting||!ready)return position;
        int fallback=Math.max(left,position-350);
        int near=item.course.quietNear(position,true,900,0);
        return near==position?fallback:Math.max(left,near);
    }
    void markStart(int a){
        // Keep playing forward while the user listens for B.
        byParagraph=false;left=a;round=1;repeats=0;
        if(player!=null&&ready&&playing&&!waiting&&!seeking&&opened.equals(item.course.id)){
            rangeA=a;update(false);return;
        }
        cancelWait();seek(Math.max(a,position));update(false);
    }
    void setRate(float x){
        rate=x;
        if(playing&&ready&&!waiting&&!seeking)applyRate();
        update(false);
    }
    void mode(int times){
        repeats=times;round=1;
        if(!item.full()&&!modified()&&!byParagraph)lib.prefs.edit().putInt("playMode",times).apply();
        if(waiting&&times<0){pause();return;}
        if(playing&&voice!=null&&!waiting)requestSeek();
        update(false);
    }
    void gap(int secs){
        delay=secs;
        if(waiting)skipGap();
        else if(playing&&voice!=null)requestSeek();
        update(false);
    }
    void play(){
        if(playing)return;
        interrupted=false;
        if(position>=right-40)position=left;
        playing=true;
        try{
            if(!foreground){
                startService(new Intent(this,StudyService.class));
                startForeground(NOTIFY,note());foreground=true;
            }
            if(!hasFocus&&!muted){
                if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){problem("暂时无法播放，请稍后再试");return;}
                hasFocus=true;
            }
            if(!muted)session.setActive(true);
            if(!wake.isHeld())wake.acquire();
            requestSeek();
            update(false);
        }catch(Exception ex){problem("播放未能启动，请重新选择音频");}
    }
    void toggle(){if(playing)pause();else play();}
    boolean matches(){
        if(!opened.equals(item.course.id))return false;
        if(voice!=null)return voice.src.covers(left,right);
        return (player!=null||decodingJob!=null)&&left==rangeA&&right==rangeB;
    }
    void prepare()throws Exception{
        releasePlayer();
        final Course c=item.course;
        opened=c.id;rangeA=left;rangeB=right;
        if(c.builtin){
            voice=new VoiceTrack(attrs,VoiceTrack.Source.builtin(getAssets(),c),muted);
            ready=true;return;
        }
        if(right-left<=LocalDecode.MAX_MS){
            final int token=generation,a=left,b=right;
            File file=lib.file(c.id);
            decodingJob=decoding.submit(()->{
                VoiceTrack.Source data=null;
                try{data=LocalDecode.read(file,a,b,c.ms);}catch(Exception ignored){}
                final VoiceTrack.Source decoded=data;
                h.post(()->{
                    if(generation!=token)return;
                    decodingJob=null;
                    if(decoded!=null){
                        try{
                            voice=new VoiceTrack(attrs,decoded,muted);
                            ready=true;
                        }catch(Exception unsupported){voice=null;ready=false;}
                    }
                    if(voice!=null){if(playing&&!waiting)requestSeek();}
                    else try{prepareLegacy(c);}catch(Exception ex){problem("无法打开已导入的音频");}
                });
            });
        }else prepareLegacy(c);
    }
    void prepareLegacy(Course c)throws Exception{
        MediaPlayer m=player=new MediaPlayer();
        opened=c.id;
        m.setAudioAttributes(attrs);
        if(muted)m.setVolume(0f,0f);
        m.setOnErrorListener((mp,what,extra)->{
            if(mp==player)problem("系统未能解码文件，请换一份音频试试");return true;
        });
        m.setOnPreparedListener(mp->{if(mp==player){ready=true;if(playing)requestSeek();}});
        m.setOnSeekCompleteListener(mp->{
            if(mp!=player||!seeking)return;
            seeking=false;
            if(issuedPosition!=position){requestSeek();return;}
            if(playing&&!waiting)startAudio();
        });
        m.setOnCompletionListener(mp->{
            if(mp==player&&playing&&!waiting&&!seeking&&ready&&mp.getCurrentPosition()+240>=right)boundary();
        });
        m.setDataSource(lib.file(c.id).getAbsolutePath());
        m.prepareAsync();
    }
    int issuedPosition;
    void requestSeek(){
        if(!playing||waiting)return;
        try{
            h.removeCallbacks(tick);
            if(!matches())prepare();
            if(!ready||seeking)return;
            if(voice!=null){
                position=clamp(position,left,right-1);
                int passes=delay!=0||repeats<0?1:repeats==0?0:Math.max(1,repeats-round+1);
                int warm=lastAudio==0||SystemClock.elapsedRealtime()-lastAudio>750?warmup():0;
                try{voice.start(left,right,position,passes,round,warm,rate);}
                catch(IllegalArgumentException ex){
                    if(rate==1f)throw ex;
                    rate=1f;voice.start(left,right,position,passes,round,warm,1f);msg("该音频暂不支持变速");
                }
                startedAt=SystemClock.elapsedRealtime();
                mediaState();schedule(15);return;
            }
            if(player.isPlaying())player.pause();
            seeking=true;issuedPosition=position;
            player.seekTo((long)position,MediaPlayer.SEEK_CLOSEST);
        }catch(Exception ex){problem("无法定位到指定时间");}
    }
    void seek(int ms){
        cancelWait();
        position=clamp(ms,left,Math.max(left,right-1));
        if(playing)requestSeek();
        mediaState();save();
        if(listener!=null)listener.changed(false);
    }
    void jump(int delta){
        int newPos=position+delta;
        if(newPos>=right) newPos=Math.max(left,right-120);
        seek(newPos);
    }
    void applyRate(){
        try{
            if(voice!=null)voice.rate(rate);
            else player.setPlaybackParams(new PlaybackParams().allowDefaults().setPitch(1f).setSpeed(rate));
        }catch(Exception ex){
            rate=1f;msg("该音频暂不支持变速");
            if(voice!=null)requestSeek();
        }
    }
    void startAudio(){
        try{
            if(!player.isPlaying())player.start();
            if(Math.abs(player.getPlaybackParams().getSpeed()-rate)>.0001f)applyRate();
            startedAt=SystemClock.elapsedRealtime();
            mediaState();schedule(18);
        }catch(Exception ex){problem("音频无法开始播放");}
    }
    long startedAt;
    void schedule(long ms){h.removeCallbacks(tick);h.postDelayed(tick,ms);}
    final Runnable tick=new Runnable(){
        public void run(){
            if(!playing)return;
            long now=SystemClock.elapsedRealtime();
            if(sleepEnd>0&&now>=sleepEnd){sleepAfter(0);stopAtTime.run();return;}
            if(waiting){
                remaining=(int)Math.max(0,gapEnd-now);
                if(remaining==0)skipGap();
                else schedule(Math.min(120,remaining));
                return;
            }
            if(seeking||!ready)return;
            try{
                if(voice!=null){
                    long head=voice.head();
                    VoiceTrack.Slice range=voice.slice;
                    int active=voice.firstRound+range.iteration(head);
                    position=range.position(head);
                    if(head>0)lastAudio=now;
                    if(active!=round){round=active;mediaState();if(listener!=null)listener.changed(false);}
                    if(range.finished(head)){boundary();return;}
                    if(now>nextSave)save();
                    schedule(clamp((int)((right-position)/rate)-10,12,65));return;
                }
                if(player==null)return;
                int current=player.getCurrentPosition();
                if(now-startedAt<170 && Math.abs(current-position)>900){schedule(12);return;}
                position=clamp(current,left,right);
                if(current>=right || (now-startedAt>350&&!player.isPlaying()&&current>=Math.min(right,player.getDuration())-250)){
                    boundary();return;
                }
                if(now>nextSave)save();
                schedule(clamp((int)((right-current)/rate)-12,8,100));
            }catch(Exception ex){problem("音频播放中断");}
        }
    };
    void boundary(){
        if(waiting||!playing||changing)return;
        changing=true;
        try{
            haltPlayer();position=right;
            if(previewing()){pause();return;}
            if(repeats<0){finishItem();return;}
            int silence=delay<0?Math.round((right-left)/rate):delay*1000;
            if(silence>0){
                waiting=true;remaining=silence;gapEnd=SystemClock.elapsedRealtime()+silence;
                update(false);schedule(Math.min(120,silence));return;
            }
            advance();
        }finally{changing=false;}
    }
    void cancelWait(){waiting=false;remaining=0;h.removeCallbacks(tick);}
    void skipGap(){
        if(!waiting)return;
        cancelWait();advance();
    }
    void advance(){
        if(repeats==0||round<repeats){
            round++;position=left;update(false);requestSeek();
        }else if((byParagraph&&adjacent(1)!=null)||(queue.indexOf(item)>=0&&queue.indexOf(item)+1<queue.size())){
            move(1,true);
        }else finishItem();
    }
    void finishItem(){
        position=left;round=1;pause();msg("这组内容已播完");
    }
    void pause(){interrupted=false;cancelPreview();hold(false);}
    void haltPlayer(){
        h.removeCallbacks(tick);
        if(voice!=null)voice.stop();
        try{if(player!=null&&ready&&player.isPlaying())player.pause();}catch(Exception ignored){}
    }
    void hold(boolean transientLoss){
        if(waiting||position>=right-40)position=left;
        playing=false;cancelWait();haltPlayer();
        if(wake.isHeld())wake.release();
        if(!transientLoss){
            if(hasFocus){hasFocus=false;audio.abandonAudioFocusRequest(focus);}
            if(foreground){stopForeground(STOP_FOREGROUND_DETACH);foreground=false;stopSelf();}
        }
        update(false);
        if(!foreground&&session.isActive())getSystemService(NotificationManager.class).notify(NOTIFY,note());
    }
    void releasePlayer(){
        h.removeCallbacks(tick);ready=false;seeking=false;opened="";
        ++generation;
        if(decodingJob!=null){decodingJob.cancel(true);decodingJob=null;}
        if(voice!=null){voice.release();voice=null;}
        if(player!=null){MediaPlayer m=player;player=null;m.release();}
    }
    void problem(String s){releasePlayer();pause();msg(s);}
    void msg(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    @Override public void onDestroy(){
        listener=null;cancelPreview();save();h.removeCallbacksAndMessages(null);releasePlayer();decoding.shutdownNow();
        if(wake.isHeld())wake.release();if(hasFocus)audio.abandonAudioFocusRequest(focus);
        unregisterReceiver(noisy);session.release();
        getSystemService(NotificationManager.class).cancel(NOTIFY);
        super.onDestroy();
    }
}
