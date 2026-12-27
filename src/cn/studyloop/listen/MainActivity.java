package cn.studyloop.listen;

import android.app.*;
import android.content.*;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import android.net.*;
import java.util.*;
import java.io.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import static cn.studyloop.listen.Library.*;
import static cn.studyloop.listen.Art.*;

public class MainActivity extends Activity implements StudyService.Listener {
    static final int MATCH=-1,WRAP=-2,LIBRARY=0,DETAIL=1,PLAYER=2,SEARCH=3;
    int screen=LIBRARY,returnScreen=LIBRARY,tab=0,filter=0,outer=0;
    static final String[] FILTERS={STAR,REVIEW,MASTER};
    static final String[] LABELS={"收藏","待复习","已掌握"};
    Course course,importTarget;
    StudyService svc;
    Library lib;
    LinearLayout root,page;
    FrameLayout holder;
    ScrollView scroll;
    int rememberedY,homeY;
    boolean resumed,bound,refreshing,pendingPlayer,importing;
    final Handler ui=new Handler(Looper.getMainLooper());
    final ExecutorService io=Executors.newSingleThreadExecutor();
    String query="";
    EditText queryView;
    Glyph toggleIcon,saveIcon,eye,sleepIcon;
    TextView miniPos,posTime,endTime,modeText,gapText,speedText,transcript,liveLabel,nowHint,markText;
    TextView timeA,timeB;
    ReadAlong document;
    TextView[] loopButtons;
    int shownLoop=-2;
    ScrollView words;
    Wave wave;
    ProgressBar heroProgress;
    String lastWords="";
    boolean concealed,bigText;long revealGap=-1;
    final ServiceConnection binding=new ServiceConnection(){
        public void onServiceConnected(ComponentName c,IBinder b){
            svc=((StudyService.Local)b).get();lib=svc.lib;
            svc.listener=MainActivity.this;bound=true;
            concealed=lib.prefs.getBoolean("concealed",false);bigText=lib.prefs.getBoolean("big",false);
            if(pendingPlayer){screen=PLAYER;pendingPlayer=false;}
            render();
        }
        public void onServiceDisconnected(ComponentName c){svc=null;bound=false;}
    };
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        pendingPlayer="cn.studyloop.PLAYER".equals(getIntent().getAction());
        Window win=getWindow();
        if(Build.VERSION.SDK_INT>=30)win.setDecorFitsSystemWindows(false);
        win.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        holder=new FrameLayout(this);holder.setBackgroundColor(BG);setContentView(holder);
        root=vertical();FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(MATCH,MATCH,Gravity.CENTER_HORIZONTAL);
        holder.addView(root,lp);
        holder.setOnApplyWindowInsetsListener((v,insets)->{
            v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        holder.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int width=Math.min(r-l-v.getPaddingLeft()-v.getPaddingRight(),d(600));
            ViewGroup.LayoutParams x=root.getLayoutParams();
            if(width>0&&x.width!=width){x.width=width;root.setLayoutParams(x);}
        });
        bindService(new Intent(this,StudyService.class),binding,BIND_AUTO_CREATE);
        if(Build.VERSION.SDK_INT>=33)getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::goBack);
    }
    @Override protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        if("cn.studyloop.PLAYER".equals(i.getAction())){
            if(svc==null)pendingPlayer=true;else showPlayer();
        }
    }
    @Override protected void onResume(){super.onResume();resumed=true;ui.removeCallbacks(pulse);ui.post(pulse);}
    @Override protected void onPause(){
        resumed=false;ui.removeCallbacks(pulse);if(svc!=null)svc.save();super.onPause();
    }
    @Override protected void onDestroy(){
        if(svc!=null&&svc.listener==this){svc.listener=null;svc.stopPreview();}
        unbindService(binding);io.shutdown();ui.removeCallbacksAndMessages(null);super.onDestroy();
    }
    @Override public void onConfigurationChanged(Configuration c){super.onConfigurationChanged(c);if(svc!=null)render();}
    @Override public void onBackPressed(){goBack();}
    void goBack(){
        hideKeyboard();
        if(screen==LIBRARY){if(tab==1){tab=0;render();}else moveTaskToBack(true);return;}
        if(screen==PLAYER){screen=returnScreen;if(screen==DETAIL&&course==null)screen=LIBRARY;}
        else if(screen==SEARCH){screen=outer;}
        else screen=LIBRARY;
        render();
        if(screen!=PLAYER&&scroll!=null){
            ScrollView sv=scroll;int y=screen==LIBRARY?homeY:rememberedY;
            sv.post(()->sv.scrollTo(0,y));
        }
    }
    void hideKeyboard(){
        if(getCurrentFocus()!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(getCurrentFocus().getWindowToken(),0);
    }
    void remember(){if(scroll!=null){if(screen==LIBRARY)homeY=scroll.getScrollY();else rememberedY=scroll.getScrollY();}}
    void showPlayer(){hideKeyboard();if(screen!=PLAYER){remember();returnScreen=screen;}screen=PLAYER;render();}
    void openCourse(Course c){hideKeyboard();remember();course=c;screen=DETAIL;rememberedY=0;render();}
    void start(Cut cut,String order,boolean resume){
        remember();hideKeyboard();
        if(screen!=PLAYER)returnScreen=screen;
        screen=PLAYER;refreshing=true;
        if(!resume){
            if(FULL.equals(order))svc.repeats=-1;
            else if(CHAPTER.equals(order)||COURSE.equals(order)||CUSTOM.equals(order))svc.repeats=svc.preferredMode();
        }
        if(resume&&svc.item==cut)order=svc.scope;
        svc.choose(cut,order,true,resume);
        refreshing=false;render();
    }
    void openSearch(){remember();query="";outer=screen;screen=SEARCH;render();queryView.requestFocus();queryView.postDelayed(()->{
        if(screen==SEARCH)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(queryView,InputMethodManager.SHOW_IMPLICIT);
    },150);}
    void refresh(){
        int y=scroll==null?0:scroll.getScrollY();render();
        if(scroll!=null){ScrollView s=scroll;s.post(()->s.scrollTo(0,y));}
    }
    @Override public void changed(boolean rebuild){
        if(refreshing||svc==null||isFinishing())return;
        if(rebuild){if(screen==PLAYER)render();else refresh();}else tick();
    }
    final Runnable pulse=new Runnable(){public void run(){if(!resumed)return;if(svc!=null)tick();ui.postDelayed(this,100);}};
    int d(float x){return dp(this,x);}
    LinearLayout vertical(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    void pad(View v,int h,int y){v.setPadding(d(h),d(y),d(h),d(y));}
    void pad(View v,int a,int b,int c,int e){v.setPadding(d(a),d(b),d(c),d(e));}
    int dim(int v){return v>0?d(v):v;}
    <T extends View> T put(LinearLayout parent,T v,int w,int h,float weight){
        parent.addView(v,new LinearLayout.LayoutParams(dim(w),dim(h),weight));return v;
    }
    <T extends View> T put(LinearLayout parent,T v,int w,int h){return put(parent,v,w,h,0);}
    <T extends View> T add(LinearLayout par,T view){return put(par,view,MATCH,WRAP);}
    void gap(LinearLayout p,int size){put(p,new Space(this),p.getOrientation()==LinearLayout.HORIZONTAL?size:1,p.getOrientation()==LinearLayout.HORIZONTAL?1:size);}
    void flex(LinearLayout p){put(p,new Space(this),0,0,1);}
    TextView tx(String s,float sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(sp);v.setTextColor(color);
        v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);v.setLineSpacing(d(2),1f);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
        return v;
    }
    TextView one(String s,float sp,int color,boolean bold){
        TextView v=tx(s,sp,color,bold);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);return v;
    }
    TextView label(LinearLayout p,String s,float size,int col,boolean bold){return add(p,tx(s,size,col,bold));}
    TextView btn(String s,float size,int fg,int bg,Runnable fn){
        TextView v=one(s,size,fg,true);v.setGravity(Gravity.CENTER);
        v.setBackground(ripple(this,bg,14));v.setMinimumHeight(d(40));pad(v,8,5);
        v.setOnClickListener(z->fn.run());return v;
    }
    Glyph icon(String glyph,String label,float size,int tint,int bg,Runnable fn){
        Glyph v=new Glyph(this,glyph,tint,size);v.setContentDescription(label);
        v.setBackground(ripple(this,bg,100));v.setOnClickListener(z->fn.run());return v;
    }
    Glyph symbol(LinearLayout p,String name,int s,int color){return put(p,new Glyph(this,name,color,s),s,s);}
    LinearLayout pill(String name,String title,int bg,int color,Runnable fn){
        LinearLayout p=row();p.setGravity(Gravity.CENTER);pad(p,11,8);p.setBackground(ripple(this,bg,18));p.setOnClickListener(v->fn.run());
        symbol(p,name,17,color);gap(p,5);p.addView(one(title,14,color,true),WRAP,WRAP);p.setContentDescription(title);return p;
    }
    void line(LinearLayout p){View v=put(p,new View(this),MATCH,1);v.setBackgroundColor(HAIR);}
    LinearLayout header(String title,Runnable back){
        LinearLayout bar=put(root,row(),MATCH,58);pad(bar,10,0);
        put(bar,icon("back","返回",23,INK,0,back),42,42);gap(bar,4);
        put(bar,one(title,18,INK,true),0,WRAP,1);return bar;
    }
    LinearLayout body(){
        scroll=put(root,new ScrollView(this),MATCH,0,1);scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);LinearLayout p=vertical();
        scroll.addView(p,new ScrollView.LayoutParams(MATCH,WRAP));pad(p,18,6,18,22);page=p;return p;
    }
    void section(LinearLayout p,String title,String detail){
        LinearLayout row=add(p,row());
        put(row,tx(title,18,INK,true),0,WRAP,1);row.addView(one(detail,12,MUTED,false),WRAP,WRAP);gap(p,11);
    }
    void render(){
        if(svc==null||isFinishing())return;
        root.removeAllViews();scroll=null;wave=null;queryView=null;toggleIcon=null;miniPos=null;heroProgress=null;
        lastWords="";transcript=null;document=null;timeA=timeB=null;loopButtons=null;shownLoop=-2;
        switch(screen){
            case LIBRARY:home();break;
            case DETAIL:details();break;
            case PLAYER:player();break;
            case SEARCH:search();break;
        }
        tick();
    }
    void home(){
        LinearLayout nav=put(root,row(),MATCH,68);pad(nav,18,0);
        Glyph logo=symbol(nav,"logo",34,GREEN);logo.setContentDescription("听记");gap(nav,8);
        put(nav,one("听记",24,INK,true),0,WRAP,1);
        put(nav,icon("search","搜索课程与知识点",23,INK,0,this::openSearch),42,42);gap(nav,6);
        put(nav,pill("plus",importing?"导入中":"导入",PAPER,GREEN,this::pickAudio),WRAP,38);
        LinearLayout tabs=put(root,row(),MATCH,50);pad(tabs,18,0);
        for(int j=0;j<2;j++){
            int n=j;boolean on=tab==n;
            LinearLayout tb=vertical();tb.setGravity(Gravity.CENTER);tb.setOnClickListener(v->{tab=n;homeY=0;render();});
            TextView title=tx(n==0?"我的课程":"复习夹",on?19:17,on?INK:MUTED,on);
            title.setGravity(Gravity.CENTER);put(tb,title,WRAP,34);gap(tb,4);
            View under=put(tb,new View(this),on?24:1,3);if(on)under.setBackground(fill(this,GREEN,3));
            put(tabs,tb,WRAP,50);gap(tabs,24);
        }
        LinearLayout p=body();gap(p,4);
        if(tab==0){
            hero(p);gap(p,24);section(p,"课程库",lib.courses.size()+" 门课程");
            for(Course c:lib.courses){courseCard(p,c);gap(p,11);}
            LinearLayout row=add(p,row());row.setGravity(Gravity.CENTER);pad(row,0,10);
            symbol(row,"folder",15,MUTED);gap(row,6);
            row.addView(one("本地离线播放   ·   长按课程可管理",12,MUTED,false),WRAP,WRAP);
        }else{
            LinearLayout tabs2=add(p,row());
            for(int j=0;j<FILTERS.length;j++){
                int n=j;boolean on=filter==n;
                if(n>0)gap(tabs2,6);
                put(tabs2,btn(LABELS[n]+" "+lib.list(FILTERS[n],null).size(),13,on?PAPER:MUTED,on?GREEN:PAPER,()->{filter=n;render();}),0,40,1);
            }
            gap(p,20);
            String mode=FILTERS[filter];List<Cut> items=lib.list(mode,null);
            if(items.isEmpty())empty(p,filter==0?"还没有收藏":"暂无"+LABELS[filter]+"的内容",filter==0?"点击知识点右侧的书签，就能跨课程复习。":"在播放页点学习状态，即可标记知识点。");
            else {
                LinearLayout action=add(p,row());
                put(action,tx("跨课程复习",18,INK,true),0,WRAP,1);
                put(action,pill("play","依次播放",SOFT,GREEN,()->{svc.repeats=1;start(items.get(0),mode,false);}),WRAP,40);
                gap(p,10);
                for(Cut i:items){topicRow(p,i,mode,true);gap(p,7);}
            }
            mini();
        }
    }
    void empty(LinearLayout p,String title,String hint){
        LinearLayout box=add(p,vertical());box.setGravity(Gravity.CENTER);pad(box,14,40);
        symbol(box,"save",32,GREEN);gap(box,18);
        label(box,title,17,INK,true).setGravity(Gravity.CENTER);gap(box,10);
        label(box,hint,14,MUTED,false).setGravity(Gravity.CENTER);
    }
    void hero(LinearLayout p){
        Cut t=svc.item;
        FrameLayout f=put(p,new FrameLayout(this),MATCH,172);
        f.addView(new Landscape(this,t.course.theme,true),MATCH,MATCH);
        f.setOnClickListener(v->showPlayer());
        LinearLayout inside=vertical();pad(inside,18,17,18,15);f.addView(inside,MATCH,MATCH);
        LinearLayout tag=add(inside,row());symbol(tag,"wave",15,0xffffdfab);gap(tag,6);
        tag.addView(tx(svc.playing?"正在播放":lib.prefs.contains("current")?"继续听":"从这里开始",12,0xffffe1ac,true),WRAP,WRAP);
        gap(inside,12);
        TextView name=label(inside,t.course.title,24,PAPER,true);name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);pad(name,0,0,48,0);
        gap(inside,5);
        TextView sub=label(inside,(t.num>0?number(t.num)+"   ":"")+t.title,14,0xffe4f5ed,false);sub.setSingleLine();sub.setEllipsize(TextUtils.TruncateAt.END);pad(sub,0,0,38,0);
        LinearLayout b=put(inside,row(),MATCH,0,1);b.setGravity(Gravity.BOTTOM);
        LinearLayout col=put(b,vertical(),0,WRAP,1);pad(col,0,0,0,5);
        miniPos=label(col,"",12,0xffe2f3ed,false);gap(col,8);
        heroProgress=put(col,new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal),MATCH,5);heroProgress.setMax(1000);
        heroProgress.setProgressTintList(ColorStateList.valueOf(0xffffda92));heroProgress.setProgressBackgroundTintList(ColorStateList.valueOf(0x3fffffff));
        gap(b,30);
        toggleIcon=put(b,icon("play","播放当前知识点",23,DARK,PAPER,()->{
            if(svc.playing)svc.pause();else {showPlayer();svc.play();}
        }),45,45);
    }
    void courseCard(LinearLayout p,Course c){
        LinearLayout card=add(p,row());pad(card,11,12,10,12);card.setBackground(ripple(this,PAPER,18));
        card.setOnClickListener(v->openCourse(c));card.setOnLongClickListener(v->{manage(c);return true;});
        put(card,new Landscape(this,c.theme,false),56,72);gap(card,13);
        LinearLayout info=put(card,vertical(),0,WRAP,1);
        TextView name=label(info,c.title,17,INK,true);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
        gap(info,5);
        int total=c.topics.size()+c.saved.size(),n=0;
        for(Cut i:c.items())if(lib.state(i)==DONE)n++;
        label(info,(c.builtin?c.topics.size()+" 个知识点":c.saved.size()+" 个片段")+"  ·  "+clock(c.ms+500),13,MUTED,false);
        gap(info,7);label(info,total==0?"点开可设 A–B 循环":"已掌握  "+n+" / "+total,12,GREEN,true);
        symbol(card,"right",18,DIM);
    }
    void mini(){
        LinearLayout m=put(root,row(),MATCH,74);pad(m,18,8,14,8);m.setBackground(ripple(this,PAPER,0));m.setElevation(d(4));
        m.setOnClickListener(v->showPlayer());put(m,new Landscape(this,svc.item.course.theme,false),38,46);gap(m,12);
        LinearLayout info=put(m,vertical(),0,WRAP,1);
        add(info,one(svc.item.title,14,INK,true));gap(info,4);miniPos=add(info,one("",12,MUTED,false));gap(m,6);
        toggleIcon=put(m,icon("play","播放或暂停",20,PAPER,GREEN,svc::toggle),40,40);
        gap(m,3);put(m,icon("next","下一段",21,INK,0,()->svc.move(1,true)),40,42);
    }
    void details(){
        Course c=course;
        LinearLayout head=header("课程目录",this::goBack);
        put(head,icon("search","搜索本课",21,INK,0,this::openSearch),42,42);
        put(head,icon("more","管理课程",22,INK,0,()->manage(c)),42,42);
        LinearLayout p=body(),intro=add(p,row());pad(intro,0,6);
        put(intro,new Landscape(this,c.theme,false),58,76);gap(intro,14);
        LinearLayout v=put(intro,vertical(),0,WRAP,1);
        TextView title=label(v,c.title,21,INK,true);title.setMaxLines(3);title.setEllipsize(TextUtils.TruncateAt.END);
        gap(v,7);label(v,clock(c.ms+500)+"  ·  "+(c.builtin?c.topics.size()+" 个知识点  ·  ":"")+c.saved.size()+" 个自存片段",13,MUTED,false);
        gap(p,12);LinearLayout actions=add(p,row());
        put(actions,pill("play","整篇播放",GREEN,PAPER,()->start(c.all,FULL,false)),0,44,1);gap(actions,9);
        Cut last=lib.find(lib.prefs.getString("last."+c.id,""));
        put(actions,pill(last==null?(c.builtin?"book":"pen"):"wave",last==null?(c.builtin?"看朗读稿":"划定片段"):"接着听",SOFT,GREEN,()->{
            if(last!=null)start(last,Library.scope(last),true);
            else if(c.builtin)openScript(c.all);
            else {refreshing=true;svc.choose(c.all,FULL,false,false);refreshing=false;showPlayer();editBounds(null);}
        }),0,44,1);
        if(!c.saved.isEmpty()){
            gap(p,21);section(p,"我的片段","长按可编辑");
            for(Cut cut:c.saved){topicRow(p,cut,CUSTOM,false);gap(p,6);}
        }
        if(!c.builtin&&c.saved.isEmpty()){
            gap(p,24);label(p,"把重点存成片段",17,INK,true);gap(p,10);
            label(p,"播放到开头时点「设 A」，到结尾时点「设 B」。点「保存」输入名称和笔记，以后就可以直接循环这一段。",15,MUTED,false).setLineSpacing(d(4),1.12f);
            gap(p,14);add(p,btn("导入知识点索引",14,GREEN,SOFT,()->pickIndex(c)));
        }
        if(c.builtin){
            gap(p,18);label(p,"点章名听整章，点知识点听本节。朗读稿可以点读。",13,MUTED,false);
            for(Cut g:c.groups){
                gap(p,17);LinearLayout bar=add(p,row());
                put(bar,tx(g.title,15,INK,true),0,WRAP,1);gap(bar,4);
                bar.setOnClickListener(view->start(g,CHAPTER,false));
                put(bar,icon("loop","循环"+g.title,19,GREEN,SOFT,()->{
                    remember();hideKeyboard();returnScreen=screen;screen=PLAYER;refreshing=true;
                    svc.readRange(g,null,g.a,0);refreshing=false;render();
                }),38,38);
                gap(p,8);
                for(Cut i:c.topics)if(i.chapter==g.chapter){topicRow(p,i,COURSE,false);gap(p,6);}
            }
        }
        mini();
    }
    void topicRow(LinearLayout p,Cut i,String mode,boolean source){
        boolean current=i==svc.item;
        LinearLayout card=add(p,row());pad(card,10,10,3,10);card.setMinimumHeight(d(68));card.setBackground(ripple(this,current?SOFT:PAPER,15));
        card.setOnClickListener(v->{if(STAR.equals(mode)||REVIEW.equals(mode)||MASTER.equals(mode))svc.repeats=0;start(i,mode,false);});
        card.setOnLongClickListener(v->{topicOptions(i);return true;});
        if(i.num>0){
            TextView n=put(card,one(number(i.num),13,current?GREEN:MUTED,true),26,32);n.setGravity(Gravity.CENTER);gap(card,7);
        }else{symbol(card,"wave",20,GREEN);gap(card,10);}
        LinearLayout info=put(card,vertical(),0,WRAP,1);
        TextView title=label(info,i.title,15,current?GREEN:INK,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);gap(info,6);
        String status=lib.state(i)>0?"  ·  "+states[lib.state(i)]:"";
        add(info,one((source?i.course.title+"  ·  "+clock(i.b-i.a):clock(i.a)+" – "+clock(i.b))+status,12,lib.state(i)==TODO?AMBER:MUTED,false));
        boolean fav=lib.star(i);
        put(card,icon(fav?"saved":"save",fav?"取消收藏":"收藏片段",20,fav?GREEN:DIM,0,()->{lib.flip(i);refresh();}),42,46);
    }
    void search(){
        LinearLayout box=put(root,row(),MATCH,62);pad(box,9,8);
        put(box,icon("back","返回",23,INK,0,this::goBack),42,42);
        queryView=put(box,new EditText(this),0,44,1);queryView.setHint(outer==DETAIL?"搜索本课知识点或原文":"搜索课程、知识点或原文");
        queryView.setTextColor(INK);queryView.setTextSize(15);queryView.setSingleLine();queryView.setBackground(fill(this,PAPER,15));
        queryView.setImeOptions(EditorInfo.IME_ACTION_SEARCH);pad(queryView,12,6);queryView.setText(query);queryView.setSelection(query.length());
        put(box,icon("x","清空搜索",19,INK,0,()->queryView.setText("")),40,42);
        body();results();
        queryView.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){query=s.toString();results();}
        });
        queryView.setOnEditorActionListener((v,a,e)->{hideKeyboard();return true;});
    }
    void results(){
        LinearLayout p=page;p.removeAllViews();String q=query.trim();int num=0;
        if(q.isEmpty()){gap(p,16);label(p,"可搜索标题和朗读稿中的关键词",15,MUTED,false);return;}
        for(Course c:lib.courses){
            if(outer==DETAIL&&course!=c)continue;
            if(c.title.toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT))&&outer!=DETAIL){
                courseCard(p,c);gap(p,10);num++;
            }
            for(Cut i:c.items())if(i.matches(q)){
                topicRow(p,i,Library.scope(i),true);gap(p,6);num++;
            }
        }
        if(num==0)empty(p,"没有找到相关内容","可以换一个关键词试试。");
        scroll.scrollTo(0,0);
    }
    boolean hideWords(){
        return concealed || (svc.waiting && revealGap!=svc.gapEnd);
    }
    void changeVisibility(){
        if(svc.waiting && !concealed){
            revealGap=hideWords()?svc.gapEnd:-1;
        }else{
            concealed=!concealed;
            if(!concealed&&svc.waiting)revealGap=svc.gapEnd;
            lib.prefs.edit().putBoolean("concealed",concealed).apply();
        }
        lastWords="";tick();
    }
    void openScript(Cut t){
        if(svc.item!=t){
            refreshing=true;svc.repeats=t.full()?-1:svc.preferredMode();
            svc.choose(t,Library.scope(t),false,false);refreshing=false;
        }
        showPlayer();
    }
    void player(){
        Cut t=svc.item;Course c=t.course;
        boolean compact=getResources().getConfiguration().screenHeightDp<690;
        LinearLayout bar=put(root,row(),MATCH,54);pad(bar,10,0);
        put(bar,icon("down","收起播放器",23,INK,0,this::goBack),42,42);
        gap(bar,38);
        TextView title=put(bar,one(c.title,16,INK,true),0,WRAP,1);title.setGravity(Gravity.CENTER);
        sleepIcon=put(bar,icon("clock","定时暂停",20,svc.sleepEnd>0?GREEN:MUTED,0,this::sleepOptions),38,42);
        put(bar,icon("list","播放列表",23,INK,0,this::queueSheet),42,42);
        LinearLayout box=vertical();
        boolean low=getResources().getConfiguration().screenHeightDp<580;
        if(low){
            ScrollView all=put(root,new ScrollView(this),MATCH,0,1);
            all.addView(box,MATCH,WRAP);
        }else put(root,box,MATCH,0,1);
        pad(box,17,2,17,compact?7:15);
        LinearLayout meta=add(box,row());
        String place=t.location();
        if(t.num>0)place="第 "+t.num+" / "+c.topics.size()+" 节   ·   "+place;
        put(meta,one(place,12,GREEN,true),0,26,1);
        if(!t.full()&&!t.group()){
            int st=lib.state(t);
            markText=put(meta,btn(states[st]+" ▾",12,st==TODO?AMBER:GREEN,st==TODO?TAN:SOFT,()->mark(t)),WRAP,30);
            put(meta,saveIcon=icon(lib.star(t)?"saved":"save","收藏知识点",21,GREEN,0,()->{
                lib.flip(t);saveIcon.icon(lib.star(t)?"saved":"save",GREEN);message(lib.star(t)?"已加入复习夹":"已取消收藏");
            }),36,36);
        }else put(meta,icon("more","课程选项",22,INK,0,()->manage(c)),40,36);
        gap(box,3);
        liveLabel=label(box,t.title,compact?19:21,INK,true);liveLabel.setMaxLines(2);liveLabel.setEllipsize(TextUtils.TruncateAt.END);
        gap(box,compact?8:13);
        LinearLayout panel=put(box,vertical(),MATCH,low?230:0,low?0:1);panel.setBackground(fill(this,PAPER,20));pad(panel,14,6,10,10);
        LinearLayout tools=add(panel,row());
        TextView scriptHead=put(tools,one(t.custom()?"片段笔记":"朗读稿",13,GREEN,true),0,36,1);
        if(t.timed()){
            TextView tip=put(tools,one("点读 · 长按循环",11,MUTED,false),WRAP,32);
            gap(tools,7);
            scriptHead.setOnClickListener(v->{if(document!=null)document.locate(false);});
            scriptHead.setContentDescription("朗读稿，回到当前段落");
            tip.setOnClickListener(v->{if(document!=null)document.locate(false);});
        }
        if(t.custom())put(tools,icon("pen","编辑笔记",18,MUTED,0,()->saveDialog(t)),38,36);
        else if(!t.note.isEmpty())put(tools,btn("看例子",12,GREEN,SOFT,()->info(t.tip,t.note+"\n\n课件原页  "+t.ref)),WRAP,29);
        put(tools,btn(bigText?"A−":"A+",14,MUTED,0,()->{bigText=!bigText;lib.prefs.edit().putBoolean("big",bigText).apply();render();}),43,36);
        eye=put(tools,icon(concealed?"noeye":"eye","显示或隐藏朗读稿",20,MUTED,0,this::changeVisibility),37,36);
        if(t.timed()){
            document=put(panel,new ReadAlong(this,t,bigText,(owner,ln,repeat)->{
                if(svc==null||svc.item!=t||hideWords())return;
                if(ln!=null)svc.readParagraph(owner,ln,repeat);
                else if(repeat)svc.readRange(owner,null,owner.a,0);
                else svc.readRange(t,null,owner.a,svc.repeats);
            }),MATCH,0,1);
        }
        words=put(panel,new ScrollView(this),MATCH,0,1);words.setFillViewport(true);
        transcript=tx("",bigText?21:17,INK,false);transcript.setLineSpacing(d(5),1.15f);pad(transcript,1,4,5,3);
        words.addView(transcript,new ScrollView.LayoutParams(MATCH,WRAP));
        transcript.setOnClickListener(v->{
            if(hideWords())eye.performClick();
            else if(t.custom()&&t.text.isEmpty())saveDialog(t);
            else if(t.custom()){svc.define(t.a,t.b);svc.play();}
        });
        gap(box,compact?6:11);
        LinearLayout timing=add(box,row());
        posTime=put(timing,one("",13,GREEN,true),WRAP,28);
        nowHint=put(timing,one("",13,MUTED,true),0,28,1);nowHint.setGravity(Gravity.CENTER);
        nowHint.setOnClickListener(v->{if(svc.waiting)svc.skipGap();else if(document!=null)document.locate(false);else editBounds(null);});
        endTime=put(timing,one("",13,MUTED,false),WRAP,28);
        wave=put(box,new Wave(this,svc::seek),MATCH,compact?40:54);
        gap(box,6);
        LinearLayout controls=add(box,row());
        if(t.timed()){
            String[] names={"本段循环","本节循环","本章循环"};
            loopButtons=new TextView[3];
            for(int i=0;i<names.length;i++){
                final int k=i;
                loopButtons[i]=put(controls,btn(names[i],13,GREEN,SOFT,()->loopUnit(k)),0,40,1);
                loopButtons[i].setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                gap(controls,5);
            }
            put(controls,icon("more","更多播放选项、保存和微调",21,INK,PAPER,this::rangeOptions),40,40);
        }else if(t.custom()){
            put(controls,btn("从头听",13,GREEN,SOFT,()->{svc.seek(svc.left);svc.play();}),0,40,1);
            gap(controls,5);
            put(controls,btn("片段循环",13,GREEN,SOFT,()->{svc.define(t.a,t.b);svc.play();}),0,40,1);
            gap(controls,5);
            put(controls,btn("微调",13,INK,PAPER,()->editBounds(null)),60,40);
            gap(controls,5);put(controls,btn("保存",13,PAPER,GREEN,()->saveDialog(null)),55,40);
        }else{
            timeA=put(controls,btn("设 A",13,GREEN,SOFT,()->setPoint(true)),0,39,1);
            gap(controls,5);
            timeB=put(controls,btn("设 B",13,GREEN,SOFT,()->setPoint(false)),0,39,1);
            gap(controls,5);
            put(controls,btn("微调",13,INK,PAPER,()->editBounds(null)),54,39);
            gap(controls,5);
            put(controls,btn("保存",13,PAPER,GREEN,()->saveDialog(null)),54,39);
            timeA.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            timeB.setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            timeA.setOnLongClickListener(v->{editBounds(null);return true;});timeB.setOnLongClickListener(v->{editBounds(null);return true;});
        }
        gap(box,compact?9:15);
        LinearLayout playback=add(box,row());playback.setGravity(Gravity.CENTER);
        put(playback,icon("undo","后退五秒",25,MUTED,0,()->svc.jump(-5000)),0,48,1);
        put(playback,icon("prev","上一段",26,INK,0,()->svc.move(-1,svc.playing)),0,54,1);
        gap(playback,10);
        int circle=compact?57:66;
        toggleIcon=put(playback,icon("play","播放或暂停",31,PAPER,GREEN,svc::toggle),circle,circle);
        gap(playback,10);
        put(playback,icon("next","下一段",26,INK,0,()->svc.move(1,svc.playing)),0,54,1);
        put(playback,icon("redo","前进五秒",25,MUTED,0,()->svc.jump(5000)),0,48,1);
        gap(box,compact?10:16);
        LinearLayout settings=add(box,row());
        speedText=put(settings,btn("",13,INK,PAPER,this::rates),0,43,1);
        gap(settings,6);modeText=put(settings,btn("",13,GREEN,SOFT,this::modes),0,43,1.55f);
        gap(settings,6);gapText=put(settings,btn("",13,INK,PAPER,this::gaps),0,43,1.15f);
    }
    void loopUnit(int which){
        if(svc==null||!svc.item.timed())return;
        Cut base=svc.item;Course c=base.course;
        int at=clamp(svc.position,svc.left,svc.right-1);
        Cut t=c.topicNear(at);
        if(t==null||t.lines.isEmpty())return;
        if(which==0){
            Line ln=t.lineAt(at);if(ln==null)ln=t.lines.get(0);
            svc.readParagraph(t,ln,true);
        }else{
            Cut unit=which==1?t:c.chapterOf(t);
            if(unit!=null)svc.readRange(unit,null,unit.a,0);
        }
    }
    void rangeOptions(){
        Cut t=svc.item;
        choices("更多播放选项",new String[]{"整篇播放","分段听","保存当前片段","微调区间与起播保护","查看课程目录"},-1,n->{
            if(n==0)svc.readRange(t.course.all,null,0,-1);
            else if(n==1)passages();
            else if(n==2)saveDialog(null);
            else if(n==3)editBounds(null);
            else {returnScreen=LIBRARY;openCourse(t.course);}
        });
    }
    void updateLoopButtons(){
        if(loopButtons==null)return;
        int chosen=svc.repeats!=0||svc.previewing()?-1:svc.byParagraph?0:svc.modified()?-1:
                svc.item.num>0?1:svc.item.group()?2:-1;
        if(chosen==shownLoop)return;
        shownLoop=chosen;
        for(int n=0;n<loopButtons.length;n++){
            boolean on=chosen==n;
            loopButtons[n].setTextColor(on?PAPER:GREEN);
            loopButtons[n].setBackground(ripple(this,on?GREEN:SOFT,14));
            loopButtons[n].setSelected(on);
        }
    }
    void passages(){
        Cut base=svc.item;
        int at=clamp(svc.position,svc.left,svc.right-1);
        Cut t=base.num>0?base:base.course.at(at);
        if(t==null){
            for(Cut next:base.course.topics)if(next.a>=at&&next.a<base.b){t=next;break;}
        }
        if(t==null||t.lines.isEmpty()){message("这段录音没有配套语段");return;}
        Cut chosen=t;
        LinearLayout pane=vertical();pad(pane,16,10,16,4);
        ScrollView sc=new ScrollView(this);sc.addView(pane);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("选择要循环的内容").setView(sc)
                .setNegativeButton("取消",null).create();
        int count=chosen.lines.size()>1?chosen.lines.size():0;
        for(int i=0;i<=count;i++){
            Line ln=i==0?null:chosen.lines.get(i-1);
            int start=ln==null?chosen.a:ln.ms,stop=ln==null?chosen.b:ln.end;
            boolean picked=svc.left==start&&svc.right==stop;
            LinearLayout card=add(pane,vertical());pad(card,12,11);
            card.setBackground(ripple(this,picked?SOFT:BG,14));
            LinearLayout line=add(card,row());
            put(line,one(i==0?"整个知识点":"第 "+i+" 段",15,picked?GREEN:INK,true),0,25,1);
            put(line,one(clock(stop-start+500),13,picked?GREEN:MUTED,false),WRAP,25);
            gap(line,10);symbol(line,picked?"check":"loop",18,GREEN);
            String text=i==0?chosen.title:ln.text;
            TextView excerpt=label(card,text,13,MUTED,false);
            excerpt.setMaxLines(i==0?1:2);excerpt.setEllipsize(TextUtils.TruncateAt.END);
            gap(pane,7);
            card.setOnClickListener(v->{
                dlg.dismiss();
                if(ln==null)svc.readRange(chosen,null,chosen.a,0);
                else svc.readRange(base,ln,ln.ms,0);
            });
        }
        if(base!=chosen)put(pane,btn(base.full()?"恢复整篇播放":"恢复整章循环",14,GREEN,SOFT,()->{
            dlg.dismiss();
            svc.readRange(base,null,base.a,base.full()?-1:0);
        }),MATCH,42);
        dlg.show();
    }
    void setPoint(boolean a){
        int v=a?svc.liveStart():svc.position;
        if(a&&svc.right-v<500||!a&&v-svc.left<500){message("请先移动进度，A、B 至少相隔半秒");return;}
        int backed=svc.position-v;
        if(a)svc.markStart(v);else svc.define(svc.left,v);
        message(a?(backed>0?"A 已前移 "+backed+" 毫秒，听到结尾点「设 B」":"起点已设置，听到结尾点「设 B」"):"终点已设置，已选单段循环");
    }
    void text(TextView v,String x){if(!x.contentEquals(v.getText()))v.setText(x);}
    void tick(){
        if(svc==null||toggleIcon==null||isDestroyed())return;
        String icon=svc.playing?"pause":"play";
        if(!icon.equals(toggleIcon.name)){toggleIcon.icon(icon,toggleIcon.tint);}
        toggleIcon.setContentDescription(svc.playing?"暂停":"播放");
        int a=svc.left,b=svc.right,pos=svc.position;
        if(screen!=PLAYER){
            if(miniPos!=null)text(miniPos,(svc.waiting?svc.hint():clock(pos-a)+" / "+clock(b-a))+"    "+svc.modeLabel());
            if(heroProgress!=null)heroProgress.setProgress((int)((long)(pos-a)*1000/Math.max(b-a,1)));
            return;
        }
        if(wave==null)return;
        Cut t=svc.item;
        wave.frame(a,b,pos,t.course.peaks);
        int clockColor=svc.sleepEnd>0?GREEN:MUTED;
        if(sleepIcon!=null&&sleepIcon.tint!=clockColor)sleepIcon.icon("clock",clockColor);
        text(posTime,wave.dragging?precise(wave.temp):clock(pos));text(endTime,clock(b));
        text(nowHint,svc.hint()+(svc.waiting?"  ·  跳过":""));nowHint.setTextColor(svc.waiting?AMBER:MUTED);
        if(timeA!=null){
            text(timeA,"设 A "+(a<3600000?precise(a):clock(a)));text(timeB,"设 B "+(b<3600000?precise(b):clock(b)));
        }
        updateLoopButtons();
        text(speedText,speed(svc.rate)+" 倍速");
        text(modeText,svc.repeats==0&&t.timed()&&shownLoop!=-1?"循环播放 ▾":svc.modeLabel());
        text(gapText,svc.delay==0?"复述停顿":svc.delay==-1?"等时停顿":"停顿 "+svc.delay+"s");
        boolean follow=t.full()||t.group()||(svc.modified()&&!t.custom());
        int reading=clamp(pos,a,b-1);
        Cut active=follow?t.course.at(reading):t;
        String tit=t.title;
        if(follow)tit=active==null?t.course.chapterAt(reading):active.title;
        text(liveLabel,tit);
        boolean hidden=hideWords();
        if(document!=null&&document.base==t&&!hidden){
            boolean wasHidden=document.getVisibility()!=View.VISIBLE;
            document.setVisibility(View.VISIBLE);words.setVisibility(View.GONE);
            if(wasHidden)document.relocated();
            document.follow(reading);
            if(!lastWords.equals("visible")){lastWords="visible";eye.icon("eye",MUTED);}
            return;
        }
        String key=t.id+":"+hidden+":"+svc.waiting;
        if(key.equals(lastWords))return;lastWords=key;
        if(document!=null)document.setVisibility(View.GONE);
        words.setVisibility(View.VISIBLE);
        eye.icon(hidden?"noeye":"eye",MUTED);
        transcript.setGravity(Gravity.CENTER);transcript.setTextColor(MUTED);transcript.setTextSize(bigText?21:17);
        if(hidden){
            transcript.setText(svc.waiting?"轮到你复述了\n轻点这里查看提示":"试着自己背一遍\n轻点这里显示原文");
        }else if(t.custom()&&!t.text.isEmpty()){
            transcript.setGravity(Gravity.TOP);transcript.setTextColor(INK);transcript.setText(t.text);
        }else{
            transcript.setText(t.custom()?"点击这里给这段音频添加笔记":"这份音频还没有朗读稿\n设置 A、B 后，保存片段即可添加笔记。");
            transcript.setTextSize(15);
        }
    }
    void message(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    void info(String title,String body){new AlertDialog.Builder(this).setTitle(title).setMessage(body).setPositiveButton("知道了",null).show();}
    interface Select {void picked(int n);}
    void choices(String title,String[] names,int selected,Select pick){
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(title);
        DialogInterface.OnClickListener l=(dialog,n)->{dialog.dismiss();pick.picked(n);};
        if(selected>=0)b.setSingleChoiceItems(names,selected,l);else b.setItems(names,l);
        b.setNegativeButton("取消",null);b.show();
    }
    int index(int[] list,int v){for(int i=0;i<list.length;i++)if(list[i]==v)return i;return 0;}
    void modes(){
        int[] r={0,-1,1,3,5,10};
        choices("播放方式",new String[]{"单段无限循环","听一遍后暂停","每段 1 遍，顺序播放","每段 3 遍，再播下一段","每段 5 遍，再播下一段","每段 10 遍，再播下一段"},index(r,svc.repeats),i->{
            svc.mode(r[i]);if(svc.queue.size()==1&&r[i]>0)message("列表只有一段，播放指定次数后停止");
        });
    }
    void sleepOptions(){
        int[] minutes={0,5,10,15,20,30,45,60};
        String[] choices=new String[minutes.length];choices[0]="关闭定时";
        for(int k=1;k<minutes.length;k++)choices[k]=minutes[k]+" 分钟后暂停";
        long left=svc.sleepEnd-SystemClock.elapsedRealtime();
        choices(left>0?"定时暂停  ·  剩余 "+clock(left+999):"定时暂停",choices,-1,i->{
            svc.sleepAfter(minutes[i]*60000L);
            message(i==0?"已关闭定时":choices[i]);tick();
        });
    }
    void rates(){
        float[] r={.6f,.75f,.8f,.9f,1f,1.1f,1.2f,1.25f,1.5f,1.75f,2f};
        int on=4;String[] items=new String[r.length];
        for(int i=0;i<r.length;i++){items[i]=speed(r[i]);if(svc.rate==r[i])on=i;}
        choices("播放速度",items,on,i->svc.setRate(r[i]));
    }
    void gaps(){
        int[] d={0,2,3,5,10,15,30,-1};
        choices("每遍结束后留出复述时间",new String[]{"不留停顿","2 秒","3 秒","5 秒","10 秒","15 秒","30 秒","与本段播放时长相同"},index(d,svc.delay),i->{
            svc.gap(d[i]);if(d[i]!=0&&svc.repeats<0)message("播完暂停时不会自动继续，请选择循环或顺序播放");
        });
    }
    void queueSheet(){
        List<Cut> items=svc.queue;
        String[] names=new String[items.size()];int j=0;
        for(Cut t:items)names[j++]=((t.num>0?number(t.num)+"   ":"")+t.title);
        choices("播放列表  ·  "+items.size()+" 段",names,items.indexOf(svc.item),i->svc.choose(items.get(i),svc.scope,svc.playing,false));
    }
    void mark(Cut item){
        choices("学习状态",states,lib.state(item),n->{lib.set(item,n);if(screen==PLAYER)render();else refresh();});
    }
    void topicOptions(Cut i){
        String[] items=i.custom()?new String[]{"学习状态","修改名称和笔记","修改起止时间","删除这个片段"}:new String[]{"学习状态","查看朗读稿","查看例子"};
        choices(i.title,items,-1,n->{
            if(n==0)mark(i);
            else if(!i.custom()){if(n==1)openScript(i);else info(i.tip,i.note);}
            else if(n==1)saveDialog(i);
            else if(n==2)editBounds(i);
            else confirm("删除片段？","仅删除「"+i.title+"」及其标记，原音频不受影响。",()->{
                if(svc.item==i)svc.choose(i.course.all,FULL,false,false);
                lib.remove(i);svc.queue.remove(i);refresh();
            });
        });
    }
    void confirm(String title,String note,Runnable fn){
        new AlertDialog.Builder(this).setTitle(title).setMessage(note).setNegativeButton("取消",null).setPositiveButton("确定",(dialog,i)->fn.run()).show();
    }
    EditText field(String value,String hint,int max,boolean single){
        EditText e=new EditText(this);e.setTextColor(INK);e.setTextSize(16);e.setSingleLine(single);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});e.setHint(hint);e.setText(value);
        e.setSelection(e.length());if(!single){e.setMaxLines(6);e.setMinLines(2);}
        return e;
    }
    void saveDialog(Cut old){
        Cut t=old==null?svc.item:old;Course c=t.course;
        int a=old==null?svc.left:old.a,b=old==null?svc.right:old.b;
        LinearLayout p=vertical();pad(p,21,6);
        label(p,precise(a)+" — "+precise(b),14,GREEN,true);
        String initial=t.full()||t.group()?"片段 "+(c.saved.size()+1):t.title;
        if(old==null&&c.builtin){
            Cut hit=c.at(a);
            if(hit!=null&&hit.lines.size()>1)for(int j=0;j<hit.lines.size();j++){
                Line ln=hit.lines.get(j);
                if(ln.ms==a&&ln.end==b)initial=hit.title+" · 第 "+(j+1)+" 段";
            }
        }
        EditText name=add(p,field(initial,"知识点名称",120,true));name.selectAll();
        Cut related=(t.full()||t.group()||svc.modified()&&!t.custom())?c.at(a):t;
        String initialNote=old!=null?t.text:related!=null&&b<=related.b+600?related.text:"";
        if(old==null&&related!=null&&!related.lines.isEmpty()&&b<=related.b+600){
            StringBuilder selection=new StringBuilder();
            for(Line ln:related.lines)if(ln.end>a&&ln.ms<b)selection.append(ln.text);
            initialNote=selection.toString();
        }
        EditText body=add(p,field(initialNote,"可选，写下这段的原文或复习提示",8000,false));
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(old==null?"保存为新片段":"修改片段").setView(p)
            .setPositiveButton("保存",null).setNegativeButton("取消",null).show();
        dlg.getButton(-1).setOnClickListener(v->{
            String title=clean(name.getText().toString());
            if(title.isEmpty()){name.setError("请输入片段名称");return;}
            Cut fresh=lib.save(c,title,a,b,body.getText().toString(),old);
            dlg.dismiss();if(old==null||svc.item==old){
                boolean was=svc.playing;
                if(old==null)svc.repeats=0;
                svc.choose(fresh,CUSTOM,was,false);
            }else{int idx=svc.queue.indexOf(old);if(idx>=0)svc.queue.set(idx,fresh);}
            message("已保存到「"+c.title+"」的我的片段");refresh();
        });
    }
    static int parseTime(String x){
        String[] parts=x.trim().replace('：',':').replace('。','.').split(":",-1);
        if(parts.length>3)throw new IllegalArgumentException();
        double t=0;
        for(int a=0;a<parts.length;a++){
            if(!parts[a].matches(a==parts.length-1?"\\d+(\\.\\d{1,3})?":"\\d+"))throw new IllegalArgumentException();
            double u=Double.parseDouble(parts[a]);if(a>0&&u>=60)throw new IllegalArgumentException();
            t=t*60+u;
        }
        if(t>Integer.MAX_VALUE/1000.)throw new IllegalArgumentException();
        return (int)Math.round(t*1000);
    }
    String exact(int u){return clock(u)+String.format(Locale.ROOT,".%03d",u%1000);}
    EditText rangeRow(LinearLayout p,String tag,int value,int max){
        LinearLayout v=add(p,row());
        put(v,one(tag,14,GREEN,true),64,40);
        EditText e=put(v,field(exact(value),"分:秒.毫秒",15,true),0,48,1);
        e.setInputType(InputType.TYPE_CLASS_DATETIME|InputType.TYPE_DATETIME_VARIATION_NORMAL);
        e.setGravity(Gravity.CENTER);e.setSelectAllOnFocus(true);
        LinearLayout bar=add(p,row());int[] delta={-1000,-100,100,1000};
        for(int k:delta){
            if(k!=-1000)gap(bar,5);
            put(bar,btn((k<0?"−":"+")+(Math.abs(k)==1000?"1":"0.1")+"s",13,GREEN,SOFT,()->{
                try{e.setText(exact(clamp(parseTime(e.getText().toString())+k,0,max)));}
                catch(Exception bad){e.setError("请检查时间");}
            }),0,38,1);
        }
        return e;
    }
    int[] readRange(EditText first,EditText end,int total){
        try{
            int a=parseTime(first.getText().toString()),b=parseTime(end.getText().toString());
            if(a>=0&&b-a>=500&&b<=total)return new int[]{a,b};
            message("终点须在音频内，且比起点晚至少 0.5 秒");
        }catch(Exception ex){message("时间格式可用 01:23.500 或 83.5");}
        return null;
    }
    void audition(EditText first,EditText end,Cut t,boolean head){
        if(svc.item!=t){message("当前播放内容已切换，请重新打开微调");return;}
        int[] ab=readRange(first,end,t.course.ms);if(ab==null)return;
        int span=Math.min(ab[1]-ab[0],3000);
        svc.preview(head?ab[0]:ab[1]-span,head?ab[0]+span:ab[1]);
    }
    String warmLabel(){return "起播保护   "+(svc.warmup()>0?svc.warmup()+" 毫秒":"关闭")+"  ▾";}
    void editBounds(Cut old){
        Cut t=old==null?svc.item:old;Course c=t.course;
        boolean current=svc.item==t,was=svc.playing&&current;
        if(was)svc.pause();
        LinearLayout p=vertical();pad(p,20,5,20,5);
        label(p,"音频总长  "+exact(c.ms)+"     最短片段 0.5 秒",12,MUTED,false);
        gap(p,6);EditText first=rangeRow(p,"A  起点",old==null?svc.left:t.a,c.ms);
        gap(p,6);EditText end=rangeRow(p,"B  终点",old==null?svc.right:t.b,c.ms);
        if(current){
            gap(p,13);LinearLayout hear=add(p,row());
            put(hear,btn("试听开头",13,PAPER,GREEN,()->audition(first,end,t,true)),0,40,1);
            gap(hear,7);
            put(hear,btn("试听结尾",13,PAPER,GREEN,()->audition(first,end,t,false)),0,40,1);
        }
        if(c.builtin){
            gap(p,6);
            put(p,btn("对齐附近的停顿",13,GREEN,SOFT,()->{
                int[] ab=readRange(first,end,c.ms);if(ab==null)return;
                svc.stopPreview();
                int a=c.quietNear(ab[0],true,950,180),b=c.quietNear(ab[1],false,180,950);
                if(b-a<500||a==ab[0]&&b==ab[1]){message("未找到更合适的停顿，已保留当前范围");return;}
                first.setText(exact(a));end.setText(exact(b));
                message("已对齐，确认前可试听");
            }),MATCH,37);
        }
        gap(p,9);
        TextView shield=put(p,btn(warmLabel(),13,INK,BG,()->{}),MATCH,38);
        shield.setOnClickListener(view->{
            int[] times={0,150,260,450,700};
            choices("播放前先送出短暂静音",new String[]{"关闭","150 毫秒","260 毫秒 · 默认","450 毫秒","700 毫秒"},index(times,svc.warmup()),n->{
                svc.warmup(times[n]);shield.setText(warmLabel());
            });
        });
        gap(p,5);
        label(p,"蓝牙耳机漏听首字时可加长保护时间。连续循环只在开始时预留静音。",12,MUTED,false);
        ScrollView sv=new ScrollView(this);sv.addView(p);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("调整循环区间").setView(sv).setPositiveButton(old==null?"应用循环":"保存",null)
            .setNegativeButton("取消",null).setNeutralButton(old==null?"恢复原段":"重置",null).show();
        dlg.setOnDismissListener(d->{if(svc!=null)svc.stopPreview();});
        Runnable cancel=()->{svc.stopPreview();if(was&&svc.item==t)svc.play();};
        dlg.setOnCancelListener(d->cancel.run());
        dlg.getButton(-2).setOnClickListener(v->{dlg.dismiss();cancel.run();});
        dlg.getButton(-3).setOnClickListener(v->{svc.stopPreview();first.setText(exact(t.a));end.setText(exact(t.b));});
        dlg.getButton(-1).setOnClickListener(v->{
            int[] ab=readRange(first,end,c.ms);if(ab==null)return;
            int a=ab[0],b=ab[1];
            svc.stopPreview();dlg.dismiss();
            if(old==null){
                if(svc.item!=t)svc.choose(t,Library.scope(t),false,false);
                svc.define(a,b);if(was)svc.play();
            }else{
                Cut fresh=lib.save(c,t.title,a,b,t.text,t);
                if(svc.item==old)svc.choose(fresh,CUSTOM,was||svc.playing,false);
                else {int idx=svc.queue.indexOf(old);if(idx>=0)svc.queue.set(idx,fresh);}
                refresh();
            }
        });
    }
    void manage(Course c){
        String[] opts=c.builtin?new String[]{"查看课程目录","导入知识点索引","使用说明","导出复习记录","恢复复习记录"}:new String[]{"查看课程目录","导入知识点索引","使用说明","导出复习记录","恢复复习记录","修改课程名","移除这门课"};
        choices(c.title,opts,-1,n->{
            if(n==0){if(screen==PLAYER)returnScreen=LIBRARY;openCourse(c);}
            else if(n==1)pickIndex(c);
            else if(n==2)info("如何用听记复习","点朗读稿里的段落，从开头朗读。长按只循环这一段。听整章时可滑动查看全章，点「朗读稿」回到正在读的段落。\n\n内置课程已标好每段、每节和每章。可直接点波形下方的循环按钮，更多菜单里可以保存和微调。未分段的外部录音可以手动设 A、B。\n\n播放页下方可设置倍速、次数和复述停顿。复述时自动隐藏原文，轻点查看提示，点倒计时跳过停顿。\n\n长按片段可设置学习状态或编辑自存片段。复习夹可以跨课程播放。课程菜单可导出本课记录，原始音频请另行保存。");
            else if(n==3)reviewFile(c,true);
            else if(n==4)reviewFile(c,false);
            else if(n==5){
                EditText e=field(c.title,"课程名",100,true);LinearLayout p=vertical();pad(p,20,4);add(p,e);
                new AlertDialog.Builder(this).setTitle("修改课程名").setView(p).setNegativeButton("取消",null).setPositiveButton("保存",(dialog,k)->{
                    String t=clean(e.getText().toString());if(t.isEmpty()){message("课程名不能为空");return;}
                    c.title=t;lib.writeImports();svc.update(false);refresh();
                }).show();
            }else{
                confirm("移除「"+c.title+"」？","会移除本应用内的音频副本、片段和学习记录。手机上的源文件会保留。",()->{
                    if(svc.item.course==c){svc.choose(lib.courses.get(0).topics.get(0),COURSE,false,false);svc.releasePlayer();}
                    svc.queue.removeIf(t->t.course==c);lib.removeCourse(c);screen=LIBRARY;course=null;tab=0;render();
                });
            }
        });
    }
    void reviewFile(Course c,boolean write){
        if(importing)return;
        Runnable pick=()->{
            importTarget=c;
            Intent i=new Intent(write?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType(write?"application/json":"*/*")
                    .putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            if(write)i.putExtra(Intent.EXTRA_TITLE,c.title.replace('/','_')+"·复习记录.json");
            try{startActivityForResult(i,write?443:444);}catch(Exception ex){message("手机未提供系统文件选择器");}
        };
        if(write)pick.run();
        else confirm("恢复本课复习记录","选择本课导出的 JSON 文件。只补充缺少的片段、笔记、进度和标记，保留当前记录。外部录音请先导入同一份文件。",pick);
    }
    void reviewResult(Course c,Uri file,boolean write){
        if(file==null||c==null)return;
        try{
            if(svc!=null)svc.save();
            byte[] snapshot=write?ReviewBackup.encode(lib,c):null;
            io.execute(()->{
                try{
                    if(write){
                        try(OutputStream out=getContentResolver().openOutputStream(file,"wt")){
                            if(out==null)throw new IOException();
                            out.write(snapshot);
                        }
                        ui.post(()->message("复习记录已导出，不含音频文件"));
                    }else{
                        byte[] raw=Library.bytes(getContentResolver().openInputStream(file),ReviewBackup.LIMIT);
                        ui.post(()->{
                            if(svc==null||isDestroyed()||!lib.courses.contains(c))return;
                            try{
                                int n=ReviewBackup.merge(lib,c,raw);
                                if(svc.item.course==c){
                                    List<Cut> list=lib.list(svc.scope,c);
                                    if(list.contains(svc.item))svc.queue=list;
                                }
                                message(n==0?"复习记录已是最新":"已补充 "+n+" 条复习记录");refresh();
                            }catch(Exception ex){message("恢复失败，请确认是本课导出的复习记录");}
                        });
                    }
                }catch(Exception ex){ui.post(()->message("无法读写文件，请检查文件或保存位置"));}
            });
        }catch(Exception ex){message("无法导出复习记录");}
    }
    void pickAudio(){
        if(importing)return;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("audio/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try{startActivityForResult(i,441);}catch(Exception e){message("手机未提供系统文件选择器");}
    }
    void pickIndex(Course c){
        if(importing)return;
        confirm("导入片段索引","选择与这条音频配套的 JSON 文件。新片段将追加到「我的片段」，已有内容会保留。",()->{
            importTarget=c;
            Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            try{startActivityForResult(i,442);}catch(Exception e){message("手机未提供系统文件选择器");}
        });
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null||lib==null)return;
        if(request==443||request==444){reviewResult(importTarget,data.getData(),request==443);return;}
        if(request==442&&importTarget!=null&&data.getData()!=null){
            Course c=importTarget;
            try{
                List<Cut> list=lib.parseIndex(data.getData(),c);
                int count=0;Set<String> known=new HashSet<>();
                for(Cut t:c.items())known.add(t.a+"/"+t.b+"/"+t.title);
                for(Cut t:list)if(known.add(t.a+"/"+t.b+"/"+t.title)){count++;c.saved.add(t);}
                c.saved.sort((x,y)->Integer.compare(x.a,y.a));lib.writeCuts(c);
                message("已新增 "+count+" 个片段");openCourse(c);
            }catch(Exception e){message("索引无效，请核对音频时长和 JSON 格式");}
        }else if(request==441){
            List<Uri> uris=new ArrayList<>();
            if(data.getClipData()!=null){
                for(int j=0;j<data.getClipData().getItemCount();j++)uris.add(data.getClipData().getItemAt(j).getUri());
            }else if(data.getData()!=null)uris.add(data.getData());
            if(uris.isEmpty())return;
            importing=true;render();message("正在导入 "+uris.size()+" 条音频");
            io.execute(()->{
                ArrayList<Course> ok=new ArrayList<>();
                for(Uri uri:uris)try{ok.add(lib.importAudio(uri));}catch(Exception ignored){}
                ui.post(()->{
                    importing=false;
                    for(Course c:ok)lib.addCourse(c);
                    if(isDestroyed()||isFinishing())return;
                    int fail=uris.size()-ok.size();
                    message("已导入 "+ok.size()+" 条"+(fail>0?"，"+fail+" 条无法读取，请检查格式和剩余空间":""));
                    tab=0;
                    if(ok.size()==1)openCourse(ok.get(0));else render();
                });
            });
        }
    }
}
