package jp.local.probe;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.text.SimpleDateFormat;

abstract class LabScreen extends Activity {
    RoomIcon pickingIcon;
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==RoomIcon.PICK){
            RoomIcon editor=pickingIcon;pickingIcon=null;
            if(editor!=null&&result==RESULT_OK&&data!=null&&data.getData()!=null)editor.load(data.getData());
        }
    }
    abstract void imported(String key);
    void abandonImport(){}
    final int purple=0xff6241aa,pale=0xffefeaff;
    final int ink=0xff10182a,teal=0xff315fc2,muted=0xff515e70,white=0xffffffff,light=0xffeaf1ff;
    int dp(int x){return Math.round(getResources().getDisplayMetrics().density*x);}
    GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    LinearLayout col(){LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);return c;}
    LinearLayout row(LinearLayout parent){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);parent.addView(r,-1,-2);return r;}
    void weight(View v){v.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));}
    void pad(View v,int x,int y){v.setPadding(dp(x),dp(y),dp(x),dp(y));}
    TextView label(LinearLayout p,String t,int size,int color){
        TextView v=new TextView(this);v.setTextSize(size);v.setTextColor(color);v.setText(t);pad(v,0,4);p.addView(v);return v;
    }
    void strong(TextView t){t.setTypeface(Typeface.DEFAULT_BOLD);}
    Button button(LinearLayout p,String t,boolean active,View.OnClickListener fn){
        Button b=new Button(this);b.setMinWidth(0);b.setMinimumWidth(0);b.setAllCaps(false);
        b.setText(t);b.setTextColor(active?white:teal);b.setBackground(bg(active?teal:light,14));b.setTextSize(14);
        pad(b,12,0);b.setOnClickListener(fn);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,dp(46));lp.setMargins(dp(3),dp(5),dp(3),dp(5));p.addView(b,lp);return b;
    }
    EditText field(LinearLayout p,String hint,String value,int cap){
        EditText e=new EditText(this);e.setTextSize(16);e.setTextColor(ink);e.setHintTextColor(muted);e.setBackground(bg(0xfff1f5f7,12));
        pad(e,10,12);e.setHint(hint);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(cap)});e.setText(value);e.setSaveEnabled(false);p.addView(e,-1,-2);return e;
    }
    static final int PAGE=0xfff7f8fb,STROKE=0xffe1e4ea,SOFT=0xfff0f2f6,BLUE=0xff2865ea,
        SKY=0xffedf7ff,MINT=0xffedfbf3,GREEN=0xff24c46a;
    GradientDrawable border(int fill,int radius,int line){
        GradientDrawable shape=bg(fill,radius);shape.setStroke(Math.max(1,dp(1)/2),line);return shape;
    }
    GradientDrawable outline(int fill,int radius){return border(fill,radius,STROKE);}
    GradientDrawable gradient(int start,int end,int radius){
        GradientDrawable shape=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{start,end});
        shape.setCornerRadius(dp(radius));return shape;
    }
    GradientDrawable primary(int radius){
        GradientDrawable shape=gradient(BLUE,0xff5044e9,radius);
        shape.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);return shape;
    }
    void shade(View v,int depth,int color){
        v.setElevation(dp(depth));v.setOutlineSpotShadowColor(color);v.setOutlineAmbientShadowColor(color);
    }
    void panel(View v,int color,int radius,int depth){
        v.setBackground(outline(color,radius));shade(v,depth,0xff606879);
    }
    void sectionCard(View v){
        panel(v,white,16,5);v.setClipToOutline(true);
        v.setPadding(1,1,1,1);
    }
    void divider(LinearLayout parent){
        View line=new View(this);line.setBackgroundColor(STROKE);parent.addView(line,-1,Math.max(1,dp(1)/2));
    }
    void background(LinearLayout root){
        getWindow().setStatusBarColor(PAGE);getWindow().setNavigationBarColor(PAGE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root.setBackground(gradient(0xfffafbfc,0xfff4f5f9,0));setContentView(root);
    }
    ImageView glyph(LinearLayout parent,Glyph.Kind symbol,int size,int box,int color){
        ImageView v=new ImageView(this);v.setScaleType(ImageView.ScaleType.CENTER);
        v.setImageDrawable(new Glyph(symbol,color,dp(size)));parent.addView(v,dp(box),dp(box));return v;
    }
    void iconAction(View v,String name,View.OnClickListener click){
        v.setContentDescription(name);v.setOnClickListener(click);
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x20003180),null,bg(white,32)));
    }
    private View tabHeader;
    private Runnable switchTab;
    private boolean settingsTab,watchSwipe,draggingTab;
    private float startX,startY;

    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            startX=event.getRawX();startY=event.getRawY();
            draggingTab=false;
            // The conversation view replaces the tab header. Leave its gestures alone.
            watchSwipe=tabHeader!=null&&tabHeader.isShown()&&!editingTextAt((int)startX,(int)startY);
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL)watchSwipe=false;
        float dx=event.getRawX()-startX,dy=Math.abs(event.getRawY()-startY);
        if(watchSwipe&&!draggingTab){
            int slop=ViewConfiguration.get(this).getScaledTouchSlop();
            if(Math.max(Math.abs(dx),dy)>slop){
                if(Math.abs(dx)<dy*1.5f)watchSwipe=false;
                else{
                    // Cancel the pressed card/button before it can also register a click.
                    MotionEvent cancel=MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    draggingTab=true;
                }
            }
        }
        if(!draggingTab)return super.dispatchTouchEvent(event);
        if(action==MotionEvent.ACTION_UP&&watchSwipe&&tabHeader.isShown()
                &&(settingsTab?-dx:dx)>=Math.max(dp(64),dy*1.5f))switchTab.run();
        return true;
    }
    boolean editingTextAt(int x,int y){
        View focused=getCurrentFocus();
        Rect bounds=new Rect();
        return focused instanceof TextView&&((TextView)focused).isTextSelectable()
            &&focused.getGlobalVisibleRect(bounds)&&bounds.contains(x,y);
    }
    void tabs(LinearLayout root,boolean settings,Runnable change){
        LinearLayout head=row(root);head.setPadding(dp(16),dp(10),dp(6),dp(18));
        tabHeader=head;settingsTab=settings;switchTab=change;
        LinearLayout tabs=new LinearLayout(this);tabs.setBackground(outline(0xfff2f3f6,22));
        tabs.setGravity(Gravity.CENTER);pad(tabs,4,4);tabs.setClipToPadding(false);
        head.addView(tabs,-2,-2);
        for(int i=0;i<2;i++){
            boolean selected=(i==1)==settings;
            TextView tab=new TextView(this);
            tab.setText(i==0?"トーク":"設定");tab.setTextSize(15);tab.setSingleLine();
            tab.setTextColor(selected?ink:muted);tab.setSelected(selected);
            tab.setGravity(Gravity.CENTER);tab.setMinHeight(dp(32));tab.setMinWidth(dp(i==0?68:54));
            if(selected){strong(tab);tab.setBackground(bg(white,20));shade(tab,3,0xff72788a);}
            else tab.setOnClickListener(v->change.run());
            tabs.addView(tab,-2,-2);
        }
        head.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        iconAction(glyph(head,Glyph.Kind.SEARCH,23,44,muted),"トークを検索",v->searchTalk());
        iconAction(glyph(head,Glyph.Kind.PROFILE,23,44,muted),"自分の表示名",v->profile());
    }
    CompoundButton slider(boolean green){
        CompoundButton sw=new CompoundButton(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas c){
                float x=getWidth()/2f,y=getHeight()/2f;
                p.setColor(isChecked()?(green?GREEN:BLUE):0xffc9ced8);
                c.drawRoundRect(x-dp(22),y-dp(13),x+dp(22),y+dp(13),dp(13),dp(13),p);
                float tx=x+(isChecked()?dp(9):-dp(9));
                p.setColor(0x22000000);c.drawCircle(tx,y+dp(1),dp(11),p);
                p.setColor(white);c.drawCircle(tx,y,dp(11),p);
            }
            @Override public CharSequence getAccessibilityClassName(){return Switch.class.getName();}
        };
        sw.setButtonDrawable(null);sw.setBackground(null);sw.setMinWidth(0);sw.setMinHeight(0);
        return sw;
    }
    LinearLayout dock(LinearLayout root){
        divider(root);LinearLayout bar=row(root);bar.setBackgroundColor(0xfffafbfd);
        pad(bar,16,9);bar.setClipToPadding(false);return bar;
    }
    private void profile(){
        MessengerApp app=MessengerApp.get(this);
        LinearLayout content=col();pad(content,22,10);
        EditText name=field(content,"表示名",app.name(),24);name.setSingleLine();
        label(content,"次回のトーク作成・参加時に使う表示名です。",13,muted);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("自分の表示名").setView(content)
            .setPositiveButton("保存",null).setNegativeButton("キャンセル",null).show();
        d.getButton(-1).setOnClickListener(v->{
            String value=name.getText().toString().trim();
            if(value.isEmpty()){name.setError("表示名を入力してください");return;}
            app.pref.edit().putString("nick",value).apply();d.dismiss();
        });
    }
    private void searchTalk(){
        ArrayList<String> ids=new ArrayList<>(),names=new ArrayList<>();
        try(Cursor c=MessengerApp.get(this).db.rawQuery("SELECT id,name FROM rooms ORDER BY stamp DESC",null)){
            while(c.moveToNext()){ids.add(c.getString(0));names.add(c.getString(1));}
        }
        LinearLayout content=col();pad(content,18,8);
        EditText query=field(content,"相手の名前", "",64);query.setSingleLine();
        ScrollView scroll=new ScrollView(this);content.addView(scroll,-1,-2);
        LinearLayout rows=col();scroll.addView(rows);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("トークを検索").setView(content).setNegativeButton("閉じる",null).create();
        for(int i=0;i<ids.size();i++){
            String id=ids.get(i);
            TextView item=label(rows,names.get(i)+(id.startsWith("line-")?" のミミック":""),15,ink);
            item.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));item.setMinHeight(dp(48));item.setGravity(Gravity.CENTER_VERTICAL);
            item.setOnClickListener(v->{
                d.dismiss();
                startActivity(new Intent(this,Talk.class).putExtra("open",id)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
            });
        }
        TextView empty=label(rows,"該当するトークはありません",14,muted);pad(empty,4,16);
        empty.setVisibility(ids.isEmpty()?View.VISIBLE:View.GONE);
        query.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void afterTextChanged(Editable e){}
            public void onTextChanged(CharSequence s,int start,int before,int count){
                boolean found=false;
                String filter=s.toString().trim().toLowerCase(Locale.ROOT);
                for(int i=0;i<names.size();i++){
                    boolean match=names.get(i).toLowerCase(Locale.ROOT).contains(filter);
                    rows.getChildAt(i).setVisibility(match?View.VISIBLE:View.GONE);
                    found|=match;
                }
                empty.setVisibility(found?View.GONE:View.VISIBLE);
            }
        });
        d.show();
    }
    void notificationPermission(Lab lab,boolean user){
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED
            && !lab.prefs.getBoolean("asked",false)){
            lab.prefs.edit().putBoolean("asked",true).apply();
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},17);
        }else if(user){
            startActivity(new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName()));
        }
    }
    void note(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
