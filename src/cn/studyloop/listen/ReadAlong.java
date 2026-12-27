package cn.studyloop.listen;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.*;
import static cn.studyloop.listen.Art.*;
import static cn.studyloop.listen.Library.*;

/** One native click target for each recorded paragraph. It stays put while the reader browses. */
final class ReadAlong extends ScrollView {
    interface Reader { void read(Cut topic, Line paragraph, boolean repeat); }
    final LinearLayout document;
    final ArrayList<Part> rows=new ArrayList<>();
    private final Reader reader;
    private final boolean large;
    private Part current;
    private long lastDrag;
    private float touchY;
    private boolean touching,dragged,forceLocate=true;
    final int slop;
    final Cut base;
    int d(float x){return Art.dp(getContext(),x);}
    final class Part extends TextView {
        final int from,until;
        final Cut owner;
        final Line line;
        final boolean heading;
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean lit;
        Part(Cut t,Line ln,int stop,boolean title){
            super(ReadAlong.this.getContext());
            owner=t;line=ln;heading=title;
            from=ln==null?t.a:ln.ms;until=stop;
            setIncludeFontPadding(false);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(d(10),d(7),d(7),d(7));
            setMinHeight(d(42));
            setLineSpacing(d(title?2:4),title?1.04f:1.12f);
            setTextSize(title?(t.group()?16:14):(large?21:17));
            if(title)setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            String label=ln==null?(t.group()?t.title:number(t.num)+"   "+t.title):ln.text;
            setText(label);setContentDescription(label+"。轻点从这里朗读，长按循环");
            paint.setColor(GREEN);highlight(false);
            setOnClickListener(v->activate(false));
            setOnLongClickListener(v->{activate(true);return true;});
        }
        void activate(boolean repeat){
            forceLocate=true;lastDrag=0;
            reader.read(owner,line,repeat);
        }
        void highlight(boolean yes){
            lit=yes;
            setTextColor(yes?DARK:heading?GREEN:0xff49625b);
            setBackground(ripple(getContext(),yes?0xffeaf5ef:heading?BG:PAPER,11));
            setSelected(yes);invalidate();
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            if(lit)c.drawRoundRect(d(1),d(9),d(3.5f),Math.max(d(10),getHeight()-d(9)),d(1.3f),d(1.3f),paint);
        }
    }
    ReadAlong(Context ctx,Cut selected,boolean big,Reader r){
        super(ctx);base=selected;reader=r;large=big;
        slop=ViewConfiguration.get(ctx).getScaledTouchSlop();
        setFillViewport(true);setClipToPadding(false);setVerticalScrollBarEnabled(true);
        document=new LinearLayout(ctx);document.setOrientation(LinearLayout.VERTICAL);
        addView(document,new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT));
        if(base.num>0)topic(base,false);
        else for(Cut group:base.course.groups)if(base.full()||base==group){
            Cut first=base.course.topicNear(group.a);
            if(first!=null&&first.a>group.a)add(group,null,first.a,true);
            for(Cut t:base.course.topics)if(t.chapter==group.chapter)topic(t,true);
        }
    }
    void add(Cut t,Line ln,int end,boolean title){
        Part v=new Part(t,ln,end,title);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=rows.isEmpty()?0:d(title?10:4);
        document.addView(v,lp);rows.add(v);
    }
    void topic(Cut t,boolean withHeading){
        if(withHeading)add(t,null,t.a,true);
        for(Line ln:t.lines)add(t,ln,ln.end,false);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){touching=true;dragged=false;touchY=e.getY();}
        if(action==MotionEvent.ACTION_MOVE&&Math.abs(e.getY()-touchY)>slop)dragged=true;
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            touching=false;if(dragged)lastDrag=SystemClock.uptimeMillis();
        }
        return super.dispatchTouchEvent(e);
    }
    void locate(boolean immediate){
        final Part hit=current;
        if(hit==null)return;
        post(()->{
            if(hit!=current||!isShown()||touching)return;
            int top=hit.getTop();
            if(hit.line!=null&&hit.owner.a==hit.from&&base.num==0){
                int k=rows.indexOf(hit);
                if(k>0&&rows.get(k-1).owner==hit.owner)top=rows.get(k-1).getTop();
            }
            int target=Math.max(0,top-d(2));
            if(immediate||Math.abs(getScrollY()-target)>getHeight()*1.4f)scrollTo(0,target);
            else smoothScrollTo(0,target);
        });
    }
    void follow(int position){
        if(!forceLocate&&current!=null&&position>=current.from&&position<current.until)return;
        Part hit=null;
        for(Part p:rows)if(position>=p.from&&position<p.until){hit=p;break;}
        if(hit==null)return;
        boolean first=current==null;
        if(current!=hit){
            if(current!=null)current.highlight(false);
            current=hit;hit.highlight(true);
        }
        boolean go=first||forceLocate;
        forceLocate=false;
        if(go||(!touching&&SystemClock.uptimeMillis()-lastDrag>4500))locate(go);
    }
    void relocated(){lastDrag=0;forceLocate=true;}
}
