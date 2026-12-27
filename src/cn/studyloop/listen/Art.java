package cn.studyloop.listen;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.content.res.ColorStateList;
import android.view.*;
import java.util.*;
import static cn.studyloop.listen.Library.*;

final class Art {
    static final int INK=0xff182e2b, MUTED=0xff5b706a, DIM=0xff738681, GREEN=0xff106452, DARK=0xff104c42,
        SOFT=0xffe2f1e9, BG=0xfff5f7f3, PAPER=0xffffffff, HAIR=0xffe3eae4, AMBER=0xffa45a23, TAN=0xfffbeddc, PINK=0xffb74334;
    static int dp(Context c,float n){return Math.round(c.getResources().getDisplayMetrics().density*n);}
    static GradientDrawable fill(Context c,int color,float radius){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(dp(c,radius));return g;
    }
    static Drawable ripple(Context c,int color,float radius){
        return new RippleDrawable(ColorStateList.valueOf(color==GREEN||color==DARK?0x28ffffff:0x15155748),fill(c,color,radius),fill(c,PAPER,radius));
    }
    static class Glyph extends View{
        String name;int tint;float size;
        Paint p=new Paint(3);
        Glyph(Context c,String name,int col,float size){
            super(c);this.name=name;this.tint=col;this.size=size;
        }
        void icon(String s,int col){name=s;tint=col;invalidate();}
        void stroke(Canvas c,float... xy){
            Path path=new Path();path.moveTo(xy[0],xy[1]);
            for(int a=2;a<xy.length;a+=2)path.lineTo(xy[a],xy[a+1]);c.drawPath(path,p);
        }
        void blob(Canvas c,float... xy){
            p.setStyle(Paint.Style.FILL_AND_STROKE);stroke(c,xy);p.setStyle(Paint.Style.STROKE);
        }
        @Override protected void onDraw(Canvas c){
            float z=dp(getContext(),size)/24f;
            c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(z,z);c.translate(-12,-12);
            p.setColor(tint);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStrokeWidth(1.85f);
            switch(name){
                case "logo": case "wave":
                    p.setStrokeWidth(2.6f);stroke(c,3,10,3,15);stroke(c,7.5f,6,7.5f,19);stroke(c,12,8.5f,12,16.5f);
                    stroke(c,16.5f,4,16.5f,21);if(name.equals("logo"))p.setColor(0xfff9c87b);stroke(c,21,9,21,15);break;
                case "play":blob(c,7,4.3f,19.5f,12,7,19.7f,7,4.3f);break;
                case "pause":p.setStyle(Paint.Style.FILL);c.drawRoundRect(5.6f,4,10,20,1.4f,1.4f,p);c.drawRoundRect(14,4,18.4f,20,1.4f,1.4f,p);break;
                case "next":case "prev":if(name.equals("prev"))c.scale(-1,1,12,12);
                    p.setStrokeWidth(2.3f);blob(c,5,5,15,12,5,19,5,5);stroke(c,18.5f,5,18.5f,19);break;
                case "right":stroke(c,9,6,15,12,9,18);break;
                case "down":stroke(c,5,9,12,16,19,9);break;
                case "back":stroke(c,20,12,4,12);stroke(c,11,5,4,12,11,19);break;
                case "plus":stroke(c,12,4,12,20);stroke(c,4,12,20,12);break;
                case "x":stroke(c,6,6,18,18);stroke(c,6,18,18,6);break;
                case "more":p.setStyle(Paint.Style.FILL);for(int i=5;i<21;i+=7)c.drawCircle(i,12,1.6f,p);break;
                case "search":c.drawCircle(10.3f,10.3f,6.8f,p);stroke(c,15.4f,15.4f,21,21);break;
                case "saved":case "save":
                    Path bm=new Path();bm.moveTo(5,21);bm.lineTo(5,5);bm.quadTo(5,3,7,3);bm.lineTo(17,3);bm.quadTo(19,3,19,5);
                    bm.lineTo(19,21);bm.lineTo(12,16.5f);bm.close();if(name.equals("saved"))p.setStyle(Paint.Style.FILL_AND_STROKE);c.drawPath(bm,p);break;
                case "check":stroke(c,4,12,9,17,20,6.5f);break;
                case "circle":c.drawCircle(12,12,9,p);stroke(c,8,12,11,15,16,9);break;
                case "todo":case "clock":c.drawCircle(12,12,9,p);stroke(c,12,6.5f,12,12,16,14.5f);break;
                case "list":for(int y=5;y<20;y+=7){stroke(c,8,y,21,y);c.drawPoint(3,y,p);}break;
                case "loop":stroke(c,4,12,4,8,6,6,20,6,17,3);stroke(c,20,6,17,9);stroke(c,20,12,20,16,18,18,4,18,7,21);stroke(c,4,18,7,15);break;
                case "eye":case "noeye":
                    Path eye=new Path();eye.moveTo(1.5f,12);eye.cubicTo(6,2,18,2,22.5f,12);eye.cubicTo(18,22,6,22,1.5f,12);c.drawPath(eye,p);
                    c.drawCircle(12,12,3,p);if(name.equals("noeye"))stroke(c,3,3,21,21);break;
                case "folder":stroke(c,2,6,2,19,22,19,22,7,11,7,9,4,2,4,2,7);break;
                case "undo":case "redo":
                    boolean back=name.equals("undo");if(back)c.scale(-1,1,12,12);
                    c.drawArc(new RectF(3,4,21,22),-32,300,false,p);stroke(c,10,1,14,4,10,7);if(back)c.scale(-1,1,12,12);
                    p.setTextAlign(Paint.Align.CENTER);p.setStyle(Paint.Style.FILL);p.setTextSize(10);p.setTypeface(Typeface.DEFAULT_BOLD);c.drawText("5",12,17,p);break;
                case "pen":stroke(c,4,20,5,15,17,3,21,7,9,19,4,20);stroke(c,14,6,18,10);break;
                case "book":c.drawRoundRect(4,3,20,21,2.5f,2.5f,p);stroke(c,4,16,20,16);stroke(c,9,8,15,8);break;
            }
            c.restore();
        }
    }
    // Drawn directly in the Android canvas, with independent scenery for each course.
    static class Landscape extends View{
        int theme;boolean wide;
        Landscape(Context c,int theme,boolean wide){super(c);this.theme=theme;this.wide=wide;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        static final int[][] COLORS={
            {0xff0d4f43,0xff46897b,0xffa3ceb0,0xff6cad91,0xff378474,0xff155b51,0xffffd690},
            {0xff243f65,0xff729eb9,0xffc8dde0,0xff98bbce,0xff587f9d,0xff365676,0xffffdea4},
            {0xff794c35,0xffc38355,0xfff5d495,0xffe8ad77,0xffb47154,0xff81503c,0xffffefd2}};
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        void ridge(Canvas c,float w,float h,float y,int color,float phase,float amp){
            Path m=new Path();m.moveTo(0,h);
            for(int i=0;i<=90;i++){
                double k=i/90.0;
                float f=(float)(0.6*Math.sin(k*6.2+phase)+0.23*Math.cos(k*13+phase*.6)+0.08*Math.sin(k*26+phase));
                m.lineTo((float)(w*k),h*(y+amp*f-(wide?.28f*(float)k:0)));
            }
            m.lineTo(w,h);m.close();p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawPath(m,p);
        }
        protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),r=dp(getContext(),wide?23:12);
            int[] colors=COLORS[theme%3];
            Path mask=new Path();mask.addRoundRect(new RectF(0,0,w,h),r,r,Path.Direction.CW);c.clipPath(mask);
            p.setShader(new LinearGradient(0,h,w,0,colors[0],colors[1],Shader.TileMode.CLAMP));c.drawRect(0,0,w,h,p);p.setShader(null);
            float x=w*(wide?.83f:theme==1?.35f:.66f),y=h*(wide?.275f:.31f),rad=Math.min(w,h)*(wide?.11f:.165f);
            p.setColor(0x18fff8cd);c.drawCircle(x,y,rad*1.58f,p);
            p.setColor(colors[6]);c.drawCircle(x,y,rad,p);
            p.setColor(0x50fffbd9);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(getContext(),.5f));
            for(int j=0;j<4;j++)c.drawArc(x-2.0f*rad-j*rad*.32f,y-2.0f*rad-j*rad*.32f,
                x+2.0f*rad+j*rad*.32f,y+2.0f*rad+j*rad*.32f,187,150,false,p);
            float a=theme*3.5f;
            ridge(c,w,h,wide?.76f:.51f,colors[2],a+1,.17f);
            ridge(c,w,h,wide?.87f:.64f,colors[3],a+3,.17f);
            ridge(c,w,h,wide?.98f:.76f,colors[4],a+5,.16f);
            ridge(c,w,h,wide?1.08f:.87f,colors[5],a+7,.17f);
            if(wide){
                p.setShader(new LinearGradient(0,0,w,0,new int[]{colors[0],colors[0],colors[0]&0x99ffffff,0},new float[]{0,.36f,.73f,1},Shader.TileMode.CLAMP));
                c.drawRect(0,0,w,h,p);p.setShader(null);
            }
        }
    }
    static class Wave extends View{
        interface OnSeek {void seek(int pos);}
        OnSeek onSeek;
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        int a,b,pos,temp;byte[] peaks;boolean dragging;
        Wave(Context c,OnSeek l){super(c);onSeek=l;setContentDescription("播放进度，拖动可定位");setFocusable(true);setClickable(true);}
        void frame(int left,int right,int position,byte[] data){a=left;b=right;pos=position;peaks=data;invalidate();}
        float fraction(float x){float d=dp(getContext(),8);return Math.min(1,Math.max(0,(x-d)/(getWidth()-2*d)));}
        public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){getParent().requestDisallowInterceptTouchEvent(true);dragging=true;}
            temp=a+Math.round(fraction(e.getX())*(b-a));
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
                dragging=false;getParent().requestDisallowInterceptTouchEvent(false);
                if(action==MotionEvent.ACTION_UP){performClick();onSeek.seek(temp);}
            }
            invalidate();return true;
        }
        public boolean performClick(){super.performClick();return true;}
        protected void onDraw(Canvas c){
            float d=getResources().getDisplayMetrics().density,width=getWidth()-16*d,h=getHeight(),y=h/2f;
            int now=dragging?temp:pos;
            float line=8*d+width*(now-a)/Math.max(1,b-a);
            p.setStrokeCap(Paint.Cap.ROUND);
            if(peaks!=null){
                int n=Math.max(1,(int)(width/(3.9f*d)));
                p.setStrokeWidth(2.3f*d);
                for(int i=0;i<n;i++){
                    int s=(int)((a+(long)(b-a)*i/n)/50);
                    int t=(int)((a+(long)(b-a)*(i+1)/n)/50);
                    int amp=0;
                    for(int k=s;k<Math.min(peaks.length,Math.max(s+1,t));k++)amp=Math.max(amp,peaks[k]&255);
                    float bar=Math.max(1.5f*d,amp/255f*h*.44f);
                    float x=8*d+(i+.5f)*width/n;p.setColor(x<=line?GREEN:0xffb6cfc6);c.drawLine(x,y-bar,x,y+bar,p);
                }
            }else{
                p.setStrokeWidth(4*d);p.setColor(0xffcedfd6);c.drawLine(8*d,y,width+8*d,y,p);
                p.setColor(GREEN);c.drawLine(8*d,y,line,y,p);
            }
            p.setColor(0xffdf824a);p.setStrokeWidth(2.3f*d);c.drawLine(line,d*5,line,h-d*5,p);c.drawCircle(line,d*5,3.7f*d,p);
        }
    }
}
