package cn.studyloop.listen;

import android.media.*;
import android.os.SystemClock;
import java.io.*;
import java.nio.ByteBuffer;

/** Decode a short imported selection with preroll. A bounded working set replaces per-pass MP3 seeks. */
final class LocalDecode {
    static final int MAX_MS=180000, MAX_BYTES=24*1024*1024;
    static VoiceTrack.Source read(File audio,int a,int b,int duration)throws Exception {
        if(b-a>MAX_MS)throw new IOException("long track");
        int from=Math.max(0,a-1200),to=b+Math.min(1200,duration-b);
        MediaExtractor extractor=new MediaExtractor();
        MediaCodec decoder=null;
        try{
            extractor.setDataSource(audio.toString());
            MediaFormat fmt=null;String mime="";
            for(int n=0;n<extractor.getTrackCount();n++){
                MediaFormat f=extractor.getTrackFormat(n);
                String type=f.getString(MediaFormat.KEY_MIME);
                if(type!=null&&type.startsWith("audio/")){
                    extractor.selectTrack(n);fmt=f;mime=type;break;
                }
            }
            if(fmt==null)throw new IOException("missing audio");
            // MP3 bit reservoirs and codec history must be primed before the selected A.
            if(from>1600)extractor.seekTo((from-1600L)*1000,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            decoder=MediaCodec.createDecoderByType(mime);
            decoder.configure(fmt,null,null,0);decoder.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean eof=false;
            int rate=0,channels=0,stride=0,got=0;
            ByteBuffer pcm=null;
            long deadline=SystemClock.elapsedRealtime()+9500;
            long sample=-1;
            while(true){
                if(Thread.currentThread().isInterrupted())throw new InterruptedException();
                if(SystemClock.elapsedRealtime()>deadline)throw new IOException("decode timeout");
                if(!eof){
                    int i=decoder.dequeueInputBuffer(1000);
                    if(i>=0){
                        ByteBuffer in=decoder.getInputBuffer(i);
                        in.clear();
                        int size=extractor.readSampleData(in,0);
                        if(size<0){
                            decoder.queueInputBuffer(i,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);eof=true;
                        }else{
                            decoder.queueInputBuffer(i,0,size,extractor.getSampleTime(),0);extractor.advance();
                        }
                    }
                }
                int o=decoder.dequeueOutputBuffer(info,1000);
                if(o<0)continue;
                try{
                    if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                        if(pcm==null){
                            MediaFormat f=decoder.getOutputFormat(o);
                            rate=f.getInteger(MediaFormat.KEY_SAMPLE_RATE);channels=f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                            int encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
                            if(rate<8000||rate>96000||channels<1||channels>2||encoding!=AudioFormat.ENCODING_PCM_16BIT)throw new IOException("unsupported PCM");
                            stride=channels*2;
                            long bytes=Math.round((to-from)*rate/1000.0)*stride;
                            if(bytes>MAX_BYTES)throw new IOException("use streaming");
                            pcm=ByteBuffer.allocateDirect((int)bytes);
                            sample=Math.round((info.presentationTimeUs-1000L*from)*rate/1000000.0);
                            if(sample>rate/8)throw new IOException("preroll missed");
                            if(sample>0)sample=0;
                        }
                        ByteBuffer data=decoder.getOutputBuffer(o);
                        int frames=info.size/stride;
                        int discard=(int)Math.max(0,Math.min(-sample,frames));
                        int count=Math.min((frames-discard)*stride,pcm.remaining());
                        if(count>0){
                            data.position(info.offset+discard*stride);data.limit(data.position()+count);
                            pcm.put(data);got+=count;
                        }
                        sample+=frames;
                        if(!pcm.hasRemaining())break;
                    }
                    if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
                }finally{decoder.releaseOutputBuffer(o,false);}
            }
            if(pcm==null||got<1||pcm.remaining()>rate*stride/5)throw new IOException("incomplete decode");
            pcm.rewind();
            return new VoiceTrack.Source(pcm,rate,channels,from,to);
        }finally{
            if(decoder!=null)decoder.release();
            extractor.release();
        }
    }
}
