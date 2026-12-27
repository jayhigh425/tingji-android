package cn.studyloop.listen;

import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.media.*;
import android.os.Handler;
import android.os.HandlerThread;
import java.io.*;
import java.nio.*;
import java.nio.channels.FileChannel;

/** PCM loop transport. Sample intervals are always [A,B). The UI never decides when to cut sound. */
final class VoiceTrack {
    static final class Source {
        final ByteBuffer data;
        final int hz,channels,stride,startMs,endMs;
        Source(ByteBuffer data,int hz,int channels,int from,int to){
            this.data=data.asReadOnlyBuffer(); this.hz=hz;this.channels=channels;
            stride=2*channels;startMs=from;endMs=to;
            if(frame(to)*stride>data.limit())throw new IllegalArgumentException("short PCM");
        }
        int frame(int ms){return (int)(((long)(ms-startMs)*hz+500)/1000);}
        int ms(long frames){return (int)(frames*1000L/hz);}
        boolean covers(int a,int b){return a>=startMs&&b<=endMs;}
        static Source builtin(AssetManager am,Library.Course c)throws IOException{
            try(AssetFileDescriptor fd=am.openFd(c.id+".pcm");
                FileInputStream in=new FileInputStream(fd.getFileDescriptor())){
                if(fd.getLength()!=48L*c.ms)throw new IOException("unexpected PCM length");
                ByteBuffer data=in.getChannel().map(FileChannel.MapMode.READ_ONLY,fd.getStartOffset(),fd.getLength());
                return new Source(data,24000,1,0,c.ms);
            }
        }
    }
    // A stream is primed once, including for a manual loop. On repeat there is no seek,
    // no new audio session, and no extra leading silence. Only the final tail is padded.
    static final class Slice {
        final Source src;
        final ByteBuffer buf;
        final int first, length, offset, lead, passes, tail, stride, a, b;
        final long end;
        final byte[] zeros=new byte[8192];
        long made;
        Slice(Source src,int a,int b,int pos,int passes,int warmMs,float speed){
            if(!src.covers(a,b)||a>=b||pos<a||pos>=b)throw new IllegalArgumentException("invalid range");
            this.src=src;this.a=a;this.b=b;this.passes=passes;
            buf=src.data.duplicate();stride=src.stride;
            first=src.frame(a);length=src.frame(b)-first;
            offset=src.frame(pos)-first;
            lead=Math.round(src.hz*speed*warmMs/1000f);
            tail=Math.round(src.hz*speed*.085f);
            end=passes==0?Long.MAX_VALUE:lead+(long)passes*length-offset;
        }
        long playhead(long head){return Math.max(0,head-lead)+offset;}
        int iteration(long head){
            int x=(int)(playhead(head)/length);
            return passes==0?x:Math.min(x,passes-1);
        }
        int position(long head){
            if(head>=end)return b;
            return Math.min(b-1,a+src.ms(playhead(head)%length));
        }
        boolean finished(long head){return head>=end && head-end>=tail;}
        int fill(byte[] out){
            int total=out.length/stride,written=0;
            while(written<total){
                int n=total-written;
                if(made<lead || made>=end){
                    long count=made<lead?lead-made:tail+src.hz/3L-(made-end);
                    if(count<=0)break;
                    n=(int)Math.min(n,Math.min(zeros.length/stride,count));
                    System.arraycopy(zeros,0,out,written*stride,n*stride);
                }else{
                    int at=(int)((made-lead+offset)%length);
                    n=Math.min(n,length-at);
                    buf.position((first+at)*stride);
                    buf.get(out,written*stride,n*stride);
                }
                written+=n;made+=n;
            }
            return written*stride;
        }
    }
    final Source src;
    private final AudioTrack track;
    private final HandlerThread thread;
    private final Handler pump;
    private final byte[] block;
    private int begin,limit;
    private boolean active,dead;
    private volatile RuntimeException failure;
    Slice slice;
    int firstRound;
    private long prior,wrap;
    VoiceTrack(AudioAttributes attrs,Source s,boolean silent){
        src=s;
        int channels=s.channels==1?AudioFormat.CHANNEL_OUT_MONO:AudioFormat.CHANNEL_OUT_STEREO;
        AudioFormat fmt=new AudioFormat.Builder().setSampleRate(s.hz).setChannelMask(channels)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
        int min=AudioTrack.getMinBufferSize(s.hz,channels,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IllegalStateException("unsupported format");
        track=new AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(fmt)
                .setBufferSizeInBytes(Math.max(min*4,(s.hz/3)*s.stride))
                .setTransferMode(AudioTrack.MODE_STREAM).build();
        if(track.getState()!=AudioTrack.STATE_INITIALIZED){track.release();throw new IllegalStateException("audio output");}
        if(silent)track.setVolume(0f);
        block=new byte[Math.max(256,s.hz/20)*s.stride];
        thread=new HandlerThread("TingjiOutput",android.os.Process.THREAD_PRIORITY_AUDIO);
        thread.start();pump=new Handler(thread.getLooper());
    }
    private final Runnable feed=new Runnable(){
        @Override public void run(){
            synchronized(VoiceTrack.this){
                if(!active||dead)return;
                try{push();}
                catch(RuntimeException ex){failure=ex;active=false;return;}
                pump.postDelayed(this,22);
            }
        }
    };
    private void push(){
        for(int i=0;i<12;i++){
            if(begin>=limit){begin=0;limit=slice.fill(block);if(limit==0)return;}
            int wrote=track.write(block,begin,limit-begin,AudioTrack.WRITE_NON_BLOCKING);
            if(wrote<0||wrote%src.stride!=0)throw new IllegalStateException("write "+wrote);
            begin+=wrote;
            if(begin!=limit)return;
        }
    }
    synchronized void rate(float r){
        track.setPlaybackParams(new PlaybackParams().allowDefaults().setSpeed(r).setPitch(1f));
    }
    synchronized void start(int a,int b,int pos,int passes,int round,int warmMs,float speed){
        stop();
        failure=null;firstRound=round;begin=limit=0;
        slice=new Slice(src,a,b,pos,passes,warmMs,speed);
        prior=wrap=0;
        rate(speed);
        active=true;push();track.play();pump.post(feed);
    }
    long head(){
        if(failure!=null)throw failure;
        long h=track.getPlaybackHeadPosition()&0xffffffffL;
        if(prior-h>0x80000000L)wrap+=0x100000000L;
        prior=h;return wrap+h;
    }
    synchronized void stop(){
        if(dead)return;
        active=false;pump.removeCallbacks(feed);
        if(track.getPlayState()==AudioTrack.PLAYSTATE_PLAYING)track.pause();
        track.flush();
    }
    synchronized void release(){
        if(dead)return;
        try{stop();}finally{dead=true;thread.quitSafely();track.release();}
    }
}
