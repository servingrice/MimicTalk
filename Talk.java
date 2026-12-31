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

public class Talk extends LabScreen {
    MessengerApp a;
    LinearLayout root,home;
    TabPager pager;
    SettingsScreen options;
    boolean returnToMirror,dirtyList;
    TextView who,detail;
    Button setupAI;
    ImageButton send;
    EditText draft;
    ListView feed;
    boolean room,visible,ai,prepareStart;
    Lab lab;
    LineImport importer;
    static final int SCAN=783;
    protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        options.onActivityResult(request,result,data);
        if(request==SCAN&&result==RESULT_OK&&data!=null)setup(false,data.getStringExtra("invite"));
        if(request==LineImport.PICK&&result==RESULT_OK&&data!=null)importer.read(data.getData());
    }
    final Map<String,String> drafts=new HashMap<>();
    String draftKey;
    String pendingAI;
    void stash(){
        pendingAI=null;
        if(draftKey!=null&&draft!=null)drafts.put(draftKey,draft.getText().toString());
        draftKey=null;
    }
    boolean running(){return lab.busy(a.id);}
    void showAI(String key){
        Runnable go=()->{a.select(key);if(key.equals(a.id))conversation(true);else list();};
        if(a.wire!=null&&!key.equals(a.id))new AlertDialog.Builder(this).setMessage("現在の接続を終了して別のトークのAIを開きますか？")
            .setPositiveButton("開く",(d,i)->go.run()).setNegativeButton("戻る",null).show();
        else go.run();
    }
    int revision=-1;
    final Runnable observer=this::refresh;
    @Override void imported(String key){
        if(visible&&!room)showAI(key);else a.publish();
    }
    public void onCreate(Bundle b){
        super.onCreate(b);lab=(Lab)getApplication();a=MessengerApp.get(this);importer=new LineImport(this);
        root=col();background(root);
        home=col();pager=new TabPager(this);tabs(home,pager);
        home.addView(pager,new LinearLayout.LayoutParams(-1,0,1));
        options=new SettingsScreen(this,pager.settings);
        pager.select(false,false);
        if(b==null)notificationPermission(lab,false);
        String key=b==null?getIntent().getStringExtra("open"):b.getString("room");
        String target=b==null?getIntent().getStringExtra("mirror"):b.getString("mirror");
        if(target!=null){list();showAI(target);}
        else if(key!=null&&!key.isEmpty()){list();open(key);}else{
            list();
            if(b==null?getIntent().getBooleanExtra("settings",false):b.getBoolean("settings"))pager.select(true,false);
        }
    }
    protected void onNewIntent(Intent i){
        super.onNewIntent(i);
        if(i.hasExtra("mirror"))showAI(i.getStringExtra("mirror"));
        else if(i.hasExtra("open"))open(i.getStringExtra("open"));
        else{list();pager.select(i.getBooleanExtra("settings",false),false);}
    }
    protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);if(room)b.putString(ai?"mirror":"room",a.id);else b.putBoolean("settings",pager.selected);}
    public void onBackPressed(){
        if(room)list();
        else if(returnToMirror&&pager.selected)conversation(true);
        else if(pager.selected)pager.select(false,true);
        else super.onBackPressed();
    }
    public void onStart(){super.onStart();a.mirror.timer.tick();visible=true;a.update=observer;options.active(!room&&pager.selected);refresh();if(!ai)a.delivery.all(()->{});}
    public void onStop(){visible=false;options.active(false);if(a.update==observer){a.update=null;a.visible=a.aiVisible="";}super.onStop();}
    LinearLayout headerAvatar;
    ScrollView rooms;
    TextView singleLineLabel(LinearLayout parent,String text,int size){
        TextView v=label(parent,text,size,ink);
        v.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
        v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);v.setIncludeFontPadding(false);
        v.setGravity(Gravity.CENTER_VERTICAL);return v;
    }
    void settings(){
        boolean fromMirror=room&&ai;
        list();returnToMirror=fromMirror;pager.select(true,false);
    }
    void pageChanged(){
        if(!pager.selected){
            returnToMirror=false;
            options.entry.clearFocus();
            getSystemService(android.view.inputmethod.InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(),0);
        }
        options.active(visible&&!room&&pager.selected);
        if(!room&&!pager.selected&&dirtyList&&home.isAttachedToWindow())refreshList();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);
        if(options!=null)options.showNotice();
    }
    void addTalk(){
        String[] items={"新規トークを作成","QRコードを読み取って参加","招待コードで参加","LINEのトーク履歴を読み込む"};
        Glyph.Kind[] symbols={Glyph.Kind.NEW,Glyph.Kind.QR,Glyph.Kind.KEY,Glyph.Kind.CHAT};
        int[] fills={0xffdfe5ff,0xffe8e4ff,0xffd9efff,0xffd5fae8};
        int[] tones={0xff4354b6,0xff5a4cbc,0xff3379b3,0xff219b77};
        Dialog dialog=new Dialog(this);dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=col();scroll.addView(box);pad(box,20,20);
        strong(label(box,"トークを追加",19,ink));
        box.addView(new View(this),-1,dp(10));
        for(int i=0;i<items.length;i++){
            final int index=i;
            if(i>0)divider(box);
            LinearLayout option=row(box);option.setMinimumHeight(dp(58));
            glyph(option,symbols[i],20,34,tones[i]).setBackground(bg(fills[i],9));
            TextView name=label(option,items[i],15,ink);strong(name);weight(name);pad(name,10,6);
            glyph(option,Glyph.Kind.NEXT,16,18,0xffaab2bf);
            option.setOnClickListener(v->{
                dialog.dismiss();
                switch(index){
                    case 0:setup(true);break;
                    case 1:startActivityForResult(new Intent(this,QrScan.class),SCAN);break;
                    case 2:setup(false);break;
                    case 3:importer.choose();break;
                }
            });
        }
        TextView close=label(box,"閉じる",15,muted);strong(close);close.setGravity(Gravity.CENTER);
        close.setBackground(bg(SOFT,10));close.setMinHeight(dp(42));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(12);close.setLayoutParams(lp);
        close.setOnClickListener(v->dialog.dismiss());
        dialog.setContentView(scroll);dialog.setCanceledOnTouchOutside(true);
        Window w=dialog.getWindow();w.setBackgroundDrawable(bg(white,20));w.setDimAmount(.54f);
        dialog.show();w.setLayout(Math.min(dp(400),getResources().getDisplayMetrics().widthPixels-dp(48)),-2);
    }
    void list(){
        stash();room=false;ai=false;a.visible=a.aiVisible="";root.removeAllViews();
        headerAvatar=null;peerIcon=null;
        root.addView(home,-1,-1);
        pager.select(false,false);
        refreshList();
    }
    void refreshList(){
        dirtyList=false;
        int offset=rooms!=null?rooms.getScrollY():0;
        LinearLayout root=pager.talks;
        root.removeAllViews();
        TextView add=label(root,"＋ トークを追加",15,white);strong(add);
        LinearLayout.LayoutParams button=new LinearLayout.LayoutParams(-1,-2);
        button.setMargins(dp(16),dp(4),dp(16),0);add.setLayoutParams(button);add.setGravity(Gravity.CENTER);
        add.setMinHeight(dp(48));add.setBackground(primary(12));shade(add,7,0xff4560df);add.setOnClickListener(v->addTalk());
        rooms=new ScrollView(this);root.addView(rooms,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout items=col();rooms.addView(items);pad(items,16,24);items.setClipToPadding(false);
        divider(root);
        TextView tip=label(root,"トーク相手をタップすると会話を始められます",12,muted);
        tip.setGravity(Gravity.CENTER);tip.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));pad(tip,8,12);
        try(Cursor q=a.db.rawQuery("SELECT id,name,unread,image FROM rooms LEFT JOIN room_icons ON room=id ORDER BY stamp DESC",null)){
            if(q.getCount()==0){
                TextView blank=label(items,"「＋トークを追加」から始めましょう",14,muted);
                blank.setGravity(Gravity.CENTER);pad(blank,10,48);
            }
            while(q.moveToNext())contact(items,q.getString(0),q.getString(1),q.getInt(2),q.getBlob(3));
        }
        ScrollView current=rooms;
        if(offset>0)current.post(()->current.scrollTo(0,offset));
    }
    Bitmap peerIcon;
    static Bitmap decodeIcon(byte[] bytes){
        return bytes==null?null:BitmapFactory.decodeByteArray(bytes,0,bytes.length);
    }
    void avatar(LinearLayout parent,String name,Bitmap image,int size,int font,boolean local){
        if(image!=null){
            RoomIcon.circle(this,parent,size).setImageBitmap(image);
            return;
        }
        TextView initial=singleLineLabel(parent,name.isEmpty()?"?":Persona.clip(name,1),font);
        initial.setGravity(Gravity.CENTER);initial.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));
        initial.setTextColor(white);strong(initial);pad(initial,0,0);
        initial.setBackground(local?gradient(0xffffcb82,0xffef5583,size/2):gradient(0xff8ad6fc,0xff7356ee,size/2));
        initial.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    void markedAvatar(LinearLayout parent,String name,Bitmap image,int size,String key){
        FrameLayout frame=new FrameLayout(this);parent.addView(frame,dp(size),dp(size));
        LinearLayout photo=new LinearLayout(this);frame.addView(photo,-1,-1);
        avatar(photo,name,image,size,size==48?19:13,key.startsWith("line-"));
        View dot=new View(this);
        int d=dp(size==48?12:10);
        GradientDrawable mark=bg(a.mirror.automatic(key)?GREEN:0xffaeb6c4,12);
        mark.setStroke(dp(1),white);dot.setBackground(mark);
        frame.addView(dot,new FrameLayout.LayoutParams(d,d,Gravity.BOTTOM|Gravity.END));
    }
    void showHeaderIcon(){
        headerAvatar.removeAllViews();
        markedAvatar(headerAvatar,a.peer,peerIcon,32,a.id);
        headerAvatar.setTag(a.peer+a.mirror.automatic(a.id));
    }
    void reloadIcon(){
        if(!room)return;
        peerIcon=decodeIcon(RoomIcon.read(a,a.id));
        if(headerAvatar!=null)showHeaderIcon();
        if(feed!=null&&feed.getAdapter() instanceof BaseAdapter)
            ((BaseAdapter)feed.getAdapter()).notifyDataSetChanged();
    }
    void contact(LinearLayout items,String key,String name,int unread,byte[] icon){
        boolean local=key.startsWith("line-");
        LinearLayout card=col();sectionCard(card);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        if(items.getChildCount()>0)lp.topMargin=dp(16);items.addView(card,lp);
        LinearLayout human=row(card);human.setMinimumHeight(dp(80));pad(human,15,10);
        markedAvatar(human,name,decodeIcon(icon),48,key);
        TextView person=singleLineLabel(human,name,17);strong(person);weight(person);pad(person,10,0);
        person.setHorizontallyScrolling(false);
        person.setAutoSizeTextTypeUniformWithConfiguration(14,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        if(local){
            LinearLayout tag=col();tag.setGravity(Gravity.END);human.addView(tag,-2,-2);
            TextView source=singleLineLabel(tag,key.startsWith(LineContinuation.PREFIX)?"引き継ぎ済み":"LINE履歴から作成",11);
            source.setMaxWidth(dp(112));source.setTextColor(0xff216d5a);source.setBackground(border(0xffe5fbf2,13,0xffb5e8d4));pad(source,8,3);
            tag.addView(new View(this),1,dp(4));
            TextView unavailable=singleLineLabel(tag,"トーク不可",11);unavailable.setTextColor(muted);
            unavailable.setBackground(outline(0xfff6f6f9,13));pad(unavailable,8,3);
            human.setContentDescription(name+"のLINE履歴を表示、本人への送信不可");
            human.setOnClickListener(v->{
                Runnable read=()->{a.select(key);if(key.equals(a.id))conversation(false);};
                if(a.wire!=null&&!key.equals(a.id))new AlertDialog.Builder(this).setMessage("現在の接続を終了して履歴を開きますか？")
                    .setPositiveButton("開く",(d,i)->read.run()).setNegativeButton("戻る",null).show();
                else read.run();
            });
        }else{
            if(unread>0){
                TextView badge=label(human,unread>99?"99+":""+unread,12,white);
                badge.setBackground(bg(0xff006bac,18));pad(badge,9,3);
            }
            TextView go=label(human,"トークへ移動",13,muted);pad(go,6,0);
            glyph(human,Glyph.Kind.NEXT,15,16,0xff9aa2ad);
            human.setOnClickListener(v->open(key));
        }
        divider(card);
        LinearLayout lower=row(card);pad(lower,15,7);lower.setMinimumHeight(dp(72));
        lower.setBackgroundColor(local?MINT:SKY);
        TextView mimic=singleLineLabel(lower,name+"のミミック",15);weight(mimic);strong(mimic);
        mimic.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        lower.setOnClickListener(v->showAI(key));
        LinearLayout control=col();control.setGravity(Gravity.END);lower.addView(control,-2,-2);
        TextView title=singleLineLabel(control,"ミミック発信",11);title.setTextColor(muted);pad(title,0,0);
        CompoundButton toggle=slider(local);toggle.setContentDescription(name+"のミミック発信");
        toggle.setChecked(a.mirror.automatic(key));
        control.addView(toggle,dp(44),dp(36));
        toggle.setOnClickListener(v->a.mirror.toggle(key));
        control.setOnClickListener(v->toggle.performClick());
    }

    void continueLine(String source){
        String[] choices={"ミミックと続ける（端末内のみ）","本人を招待して新規トーク"};
        new AlertDialog.Builder(this).setTitle("LINE履歴を引き継ぐ")
            .setItems(choices,(d,i)->{
                if(i==1){setup(true,null,source);return;}
                try{showAI(LineContinuation.create(a,source,null));}
                catch(Exception failure){note("履歴を引き継げませんでした");}
            }).setNegativeButton("キャンセル",null).show();
    }
    void setup(boolean host){setup(host,null);}
    void setup(boolean host,String scanned){setup(host,scanned,null);}
    void setup(boolean host,String scanned,String source){
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=col();scroll.addView(form);pad(form,21,12);
        if(source!=null)label(form,"LINE履歴はこの端末にだけコピーします。招待相手に過去の履歴は届きません。参加後の新しい発言と表示名は相手に届きます。",14,ink);
        RoomIcon icon=new RoomIcon(this,form,source==null?null:RoomIcon.read(a,source));
        label(form,"この端末の一覧と会話に表示する画像（任意）",12,muted);
        label(form,"自分の表示名",14,muted);
        EditText nick=field(form,"表示名",a.name(),24);nick.setSingleLine();
        if(scanned!=null){
            String destination=scanned.startsWith("LAB42-")?"自動検索（LAB42）":scanned.split("#")[0];
            strong(label(form,"招待QRを読み取りました",16,teal));
            label(form,"接続先　"+destination,15,ink);
        }else label(form,host?"Termux サーバーの URL":"相手から受け取った招待コード",14,muted);
        EditText spec=field(form,host?"http://192.168.1.10:8787":"URL#コード",host?a.pref.getString("base",""):"",512);
        if(scanned!=null)spec.setVisibility(View.GONE);
        spec.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);spec.setMaxLines(3);spec.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        label(form,host?"同じWi-FiはURL、別回線は --auto で表示される LAB42- から始まる文字列。自動検索にntfy.shを使います。":"信頼できる相手の招待だけを使用してください。LAB42はntfy.shで中継先を検索します。直接接続では相手とIPアドレスを交換します。",13,muted);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(host?"トークを作成":"トークに参加").setView(scroll)
            .setNegativeButton("戻る",null).setPositiveButton(host?"作成":"参加",null).create();
        dialog.show();dialog.getButton(-1).setOnClickListener(v->{
            if(!icon.ready())return;
            String name=nick.getText().toString().trim();
            if(name.isEmpty()){nick.setError("表示名を入力");return;}
            try{
                String input=scanned!=null?scanned:spec.getText().toString().trim();
                String code=host?Wire.invite(input):Wire.verify(input);
                boolean relay=code.startsWith("LAB42-")||code.substring(code.indexOf('#')+1).length()==65;
                String key=source==null?a.add(code,host):LineContinuation.create(a,source,code);icon.save(a,key);
                a.pref.edit().putString("nick",name).putString("base",relay?"":code.split("#")[0]).apply();
                dialog.dismiss();open(key,host);
            }catch(Exception e){if(scanned!=null){note("招待を確認できませんでした");return;}spec.setError(host?"URLまたはLAB42から始まるサーバー設定を確認してください":"招待コードを確認してください");}
        });
    }
    void open(String key){open(key,false);}
    void open(String key,boolean showQr){
        if(key.startsWith("line-")){showAI(key);return;}
        Runnable go=()->{a.select(key);if(!a.id.equals(key)){list();return;}conversation(false);if(a.wire==null)a.open(true);if(showQr&&a.owner)showInvite();};
        if(a.wire!=null&&!a.id.equals(key))new AlertDialog.Builder(this).setMessage("現在の相手と切断して切り替えますか？")
            .setPositiveButton("切り替え",(d,i)->go.run()).setNegativeButton("戻る",null).show();
        else go.run();
    }
    void showInvite(){
        if(!a.owner||a.imported())return;
        String code=a.code;
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=col();pad(form,18,8);form.setBackgroundColor(white);scroll.addView(form);
        label(form,"相手のトーク一覧で「QRコードを読み取って参加」を選んでください。",15,ink);
        try{
            int size=Math.min(dp(280),getResources().getDisplayMetrics().widthPixels-dp(100));
            ImageView qr=new ImageView(this);qr.setContentDescription("トーク招待QRコード");
            qr.setImageBitmap(InviteQr.render(code,size));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(size,size);lp.gravity=Gravity.CENTER;
            form.addView(qr,lp);
        }catch(Exception e){label(form,"QRコードを作れません。コピーして招待してください。",14,muted);}
        strong(label(form,"招待は信頼できる相手1人だけに見せてください。",14,teal));
        TextView raw=label(form,code,13,muted);raw.setVisibility(View.GONE);
        button(form,"招待コードを表示",false,v->{
            boolean show=raw.getVisibility()!=View.VISIBLE;
            raw.setVisibility(show?View.VISIBLE:View.GONE);
            ((Button)v).setText(show?"招待コードを隠す":"招待コードを表示");
        });
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("QRコードで招待").setView(scroll)
            .setPositiveButton("コピー",(d,i)->copyInvite(code)).setNegativeButton("閉じる",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
    }
    void copyInvite(String code){
        ClipData clip=ClipData.newPlainText("P2P 招待",code);
        PersistableBundle extra=new PersistableBundle();extra.putBoolean("android.content.extra.IS_SENSITIVE",true);clip.getDescription().setExtras(extra);
        getSystemService(android.content.ClipboardManager.class).setPrimaryClip(clip);note("招待コードをコピーしました。相手1人だけに渡してください。");
    }
    void migrate(){
        LinearLayout form=col();pad(form,20,10);
        label(form,"両方の端末で同じサーバー設定を1回入力します。履歴は残ります。以降はntfy.shで暗号化された中継先を検索します。",14,muted);
        EditText config=field(form,"LAB42-…","",80);
        config.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        config.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("中継先の自動検索").setView(form)
            .setNegativeButton("戻る",null).setPositiveButton("保存して接続",null).create();
        dlg.show();dlg.getButton(-1).setOnClickListener(v->{
            try{a.upgradeRelay(config.getText().toString().trim());dlg.dismiss();}
            catch(Exception ex){config.setError("TermuxのLAB42設定を確認してください");}
        });
    }
    void menu(){
        ArrayList<String> choices=new ArrayList<>();
        if(a.owner)choices.add("QRコードで招待");
        if(a.isRelay())choices.add("中継先の自動検索");
        choices.add("アイコンを設定");
        choices.add("この端末からトークを削除");
        String[] options=choices.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle(a.peer).setItems(options,(d,i)->{
            if(options[i].equals("中継先の自動検索")){migrate();return;}
            if(options[i].equals("アイコンを設定")){RoomIcon.edit(this,a,a.id);return;}
            if(a.owner&&i==0){showInvite();return;}
            new AlertDialog.Builder(this).setTitle("このトークを削除しますか？").setMessage(a.imported()?"取り込んだ履歴・学習内容・AIの会話と予約を削除します。元のファイルは残ります。":"この端末の履歴・送信待ち・招待が消えます。中継に預けたメッセージは削除後も届く場合があります。")
                .setPositiveButton("削除",(b,k)->{if(running()){note("返信処理の終了後に削除できます");return;}
                    stash();drafts.remove(a.id+"true");drafts.remove(a.id+"false");a.remove();list();}).setNegativeButton("戻る",null).show();
        }).show();
    }
    EditText termField(LinearLayout form,String title,String value,String automatic){
        TextView caption=label(form,title,14,ink);
        strong(caption);
        EditText input=field(form,"自動で判定",value,64);
        input.setId(View.generateViewId());caption.setLabelFor(input.getId());
        input.setSingleLine();
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        label(form,"自動抽出　"+(automatic.isEmpty()?"該当なし（省略）":automatic),13,muted);
        return input;
    }
    String editValue(EditText field,String automatic,String current){
        String value=field.getText().toString().trim();
        if(!AddressTerms.validEdit(value)){
            field.setError("各10文字以内の呼び方を「・」区切りで2つまで入力してください");
            field.requestFocus();return null;
        }
        return current.isEmpty()&&value.equals(automatic)?"":value;
    }
    void timingRow(LinearLayout parent,String title,Rhythm.Stats stats,boolean imported){
        LinearLayout line=row(parent);
        label(line,title,13,ink).setWidth(dp(60));
        TextView read=label(line,stats==null?"既読まで":stats.readText(imported),13,muted);
        TextView reply=label(line,stats==null?"返信まで":Rhythm.summary(stats.replies),13,ink);
        weight(read);weight(reply);
        if(stats==null){strong(read);strong(reply);}
    }
    void showTiming(LinearLayout form,Rhythm rhythm,boolean imported){
        strong(label(form,"\n送信からの時間（中央値）",16,ink));
        label(form,"直近"+lab.window()+"通を送信時刻で分類。最初の発言と45分以上の空白後は「開始」、それ以外は「途中」です。1分以内の連投は先頭の区分を引き継ぎます。",13,muted);
        if(imported)label(form,"LINE履歴に既読時刻はありません。既読は返信時間の約1/4で推定し、同じ分の発言の秒数は補間しています。",13,muted);
        timingRow(form,"",null,imported);
        timingRow(form,"全体",rhythm.stats(null,false),imported);
        for(Rhythm.Period period:Rhythm.Period.values()){
            TextView header=label(form,period.label+"　"+period.hours,14,purple);
            strong(header);header.setBackground(bg(pale,8));pad(header,8,5);
            header.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            timingRow(form,"開始",rhythm.stats(period,true),imported);
            timingRow(form,"途中",rhythm.stats(period,false),imported);
        }
        label(form,"記録がない場合は近い条件の履歴を使い、履歴もなければ推定します。",13,muted);
    }
    void showStyle(Persona p){
        String roomKey=a.id;
        ScrollView scroll=new ScrollView(this);
        LinearLayout form=col();pad(form,20,10);scroll.addView(form);
        form.setBackgroundColor(white);
        label(form,"空欄で保存すると自動抽出に戻ります。2つ指定するときは「・」で区切ります。",13,muted);
        EditText first=termField(form,"AIの自分の呼び方（一人称）",p.firstPerson(),p.autoFirst());
        EditText second=termField(form,"ユーザーへの呼び方（二人称）",p.secondPerson(),p.autoSecond());
        if(p.n>0){
            strong(label(form,"\n方言の傾向",16,ink));
            label(form,p.dialect.report(p.n),14,ink);
            label(form,"相手の文面に現れた語句を集計しています。出身地や発音は判定できません。",12,muted);
        }
        showTiming(form,a.mirror.timer.rhythm(roomKey),a.imported());
        label(form,a.mirror.timer.flow(roomKey).report()+"\n\n"+p.report(),14,ink);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("話し方と会話のリズム").setView(scroll)
            .setNeutralButton(a.mirror.automatic(roomKey)?"AI発信をオフ":"AI発信をオン",null)
            .setNegativeButton("閉じる",null).setPositiveButton("保存",null).create();
        dialog.show();
        dialog.getButton(-3).setOnClickListener(v->{
            if(!roomKey.equals(a.id))return;
            a.mirror.toggle();
            dialog.getButton(-3).setText(a.mirror.automatic(roomKey)?"AI発信をオフ":"AI発信をオン");
        });
        dialog.getButton(-1).setOnClickListener(v->{
            String one=editValue(first,p.autoFirst(),p.edits.first);
            if(one==null)return;
            String two=editValue(second,p.autoSecond(),p.edits.second);
            if(two==null||!roomKey.equals(a.id))return;
            try{
                a.mirror.memory.saveNames(roomKey,one,two);
            }catch(android.database.sqlite.SQLiteException e){
                note("呼び方を保存できませんでした");return;
            }
            p.edits=new Persona.Overrides(one,two);
            if(a.mirror.profile!=p)a.mirror.learn();
            dialog.dismiss();note("呼び方を保存しました");
        });
    }
    void options(){
        ArrayList<String> actions=new ArrayList<>();
        if(ai){actions.add("学習内容");actions.add(a.imported()?"LINE履歴を見る":"本人とトーク");actions.add("AI履歴を消去");}
        else{
            actions.add("ミミックを開く");
            if(!a.imported())actions.add(a.wire==null?"再接続":"切断");
        }
        if(a.owner&&!a.imported())actions.add("QRコードで招待");
        if(a.imported())actions.add("履歴を引き継いで新規トーク");
        actions.add("トーク設定");
        new AlertDialog.Builder(this).setTitle(a.peer).setMessage(null)
            .setItems(actions.toArray(new String[0]),(d,i)->{
                switch(actions.get(i)){
                    case "学習内容":if(a.mirror.profile!=null)showStyle(a.mirror.profile);else note("履歴を確認中です");break;
                    case "本人とトーク":open(a.id);break;
                    case "LINE履歴を見る":conversation(false);break;
                    case "ミミックを開く":conversation(true);break;
                    case "再接続":a.open(true);break;
                    case "切断":a.pause();break;
                    case "QRコードで招待":showInvite();break;
                    case "履歴を引き継いで新規トーク":continueLine(a.id);break;
                    case "トーク設定":menu();break;
                    case "AI履歴を消去":
                        new AlertDialog.Builder(this).setMessage("この相手とのAI履歴だけを削除しますか？ 本人のトークと学習内容は残ります。")
                            .setPositiveButton("削除",(x,k)->{if(running()){note("返信処理の終了後に削除できます");return;}
                                a.mirror.erase();draft.setText("");revision=-1;refresh();}).setNegativeButton("戻る",null).show();
                        break;
                }
            }).show();
    }
    void conversation(boolean simulate){
        stash();ai=simulate;prepareStart=ai;draftKey=a.id+ai;a.visible=a.aiVisible="";
        room=true;returnToMirror=false;options.active(false);
        root.removeAllViews();revision=-1;
        peerIcon=decodeIcon(RoomIcon.read(a,a.id));
        LinearLayout top=row(root);top.setBackgroundColor(white);top.setMinimumHeight(dp(62));
        shade(top,4,0xff586171);pad(top,4,0);
        iconAction(glyph(top,Glyph.Kind.BACK,21,44,muted),"一覧に戻る",v->list());
        headerAvatar=new LinearLayout(this);top.addView(headerAvatar);showHeaderIcon();
        headerAvatar.setOnClickListener(v->options());
        who=singleLineLabel(top,"",17);strong(who);weight(who);pad(who,8,0);
        who.setEllipsize(TextUtils.TruncateAt.MIDDLE);who.setOnClickListener(v->options());
        iconAction(glyph(top,Glyph.Kind.MORE,21,48,muted),"トークメニュー",v->options());
        detail=label(root,"",12,muted);pad(detail,12,7);detail.setVisibility(View.GONE);
        LinearLayout.LayoutParams chip=new LinearLayout.LayoutParams(-2,-2);
        chip.gravity=Gravity.CENTER_HORIZONTAL;chip.setMargins(dp(16),dp(15),dp(16),dp(4));detail.setLayoutParams(chip);
        detail.setBackground(bg(0xffebf2fb,22));detail.setGravity(Gravity.CENTER);
        if(!ai){
            detail.setCompoundDrawablesWithIntrinsicBounds(new Glyph(Glyph.Kind.PEOPLE,muted,dp(16)),null,null,null);
            detail.setCompoundDrawablePadding(dp(6));
        }
        detail.setOnClickListener(v->options());
        if(ai){
            setupAI=button(row(root),"",false,v->{
                if(lab.state!=Lab.IDLE)return;
                if(lab.engine==0||lab.embedding.isEmpty())settings();
                else if(a.mirror.profile!=null){a.mirror.profile.failure="";refreshAI();}
            });
            setupAI.setTypeface(Typeface.DEFAULT);setupAI.setTextSize(13);weight(setupAI);
        }
        feed=new ListView(this);feed.setDivider(null);feed.setSelector(android.R.color.transparent);
        feed.setPadding(0,dp(8),0,dp(6));feed.setClipToPadding(false);

        if(!ai)feed.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScroll(AbsListView v,int first,int count,int total){queueCheck();}
            public void onScrollStateChanged(AbsListView v,int state){queueCheck();}
        });
        feed.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        root.addView(feed,new LinearLayout.LayoutParams(-1,0,1));
        if(!ai&&a.imported()){
            draft=null;draftKey=null;send=null;
            LinearLayout create=row(root);pad(create,16,4);
            weight(button(create,"＋ 履歴を引き継いで新規トーク",true,v->continueLine(a.id)));
            divider(root);
            TextView readOnly=label(root,"読み取り専用  ·  LINEへの送信はできません",12,muted);
            readOnly.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));readOnly.setGravity(Gravity.CENTER);pad(readOnly,12,14);
            refresh();return;
        }
        LinearLayout dock=dock(root);
        LinearLayout compose=row(dock);panel(compose,white,24,5);compose.setMinimumHeight(dp(44));
        draft=field(compose,ai?"ミミックにメッセージ":"メッセージを入力",drafts.getOrDefault(draftKey,""),ai?400:2000);
        draft.setTypeface(Typeface.DEFAULT);draft.setTextSize(14);draft.setMaxLines(4);draft.setBackground(null);draft.setTextColor(ink);
        draft.setHintTextColor(0xff9099a9);pad(draft,13,8);weight(draft);
        send=new ImageButton(this);
        send.setImageDrawable(new Glyph(Glyph.Kind.SEND,white,dp(16)));
        send.setScaleType(ImageView.ScaleType.CENTER);
        send.setBackground(new InsetDrawable(primary(16),dp(8)));
        send.setPadding(0,0,0,0);send.setContentDescription(ai?"ミミックに送信":"本人に送信");
        compose.addView(send,dp(44),dp(44));
        send.setOnClickListener(v->{
            String m=draft.getText().toString().trim();
            if(m.isEmpty())return;
            if(ai){
                if(pendingAI!=null)return;
                lab.restoreModel();
                if(lab.restoring){
                    a.mirror.cancelStarter(a.id);
                    pendingAI=m;refreshAI();
                }else if(canSend(a.mirror.profile)){
                    draft.setText("");a.mirror.send(m);
                }
            }else if(a.send(m))draft.setText("");else note("送信できません。接続を確認してください");
        });
        refresh();
    }

    void refresh(){
        if(!room){
            if(visible){
                if(pager.selected)dirtyList=true;
                else refreshList();
            }
            return;
        }
        who.setText(a.peer+(ai?"のミミック":a.imported()?"のLINE履歴":"とトーク"));
        if(!(a.peer+a.mirror.automatic(a.id)).equals(headerAvatar.getTag()))showHeaderIcon();
        if(ai){if(visible){a.aiVisible=a.id;a.nm.cancel(a.id,45);}refreshAI();return;}
        if(visible){
            a.visible=a.id;
            a.db.execSQL("UPDATE rooms SET unread=0 WHERE id=?",new Object[]{a.id});a.nm.cancel(52);a.nm.cancel(a.id,52);
        }
        if(a.imported()){
            detail.setVisibility(View.GONE);
        }else{
        detail.setText(a.status);detail.setVisibility(a.live()?View.GONE:View.VISIBLE);
        send.setEnabled(!a.id.isEmpty());
        }
        if(revision==a.rev)return;
        revision=a.rev;
        ArrayList<String[]> data=new ArrayList<>();
        try(Cursor c=a.db.rawQuery("SELECT mine,body,stamp,delivered,mid FROM msgs WHERE room=? AND delivered<>-1 ORDER BY stamp,rowid",new String[]{a.id})){
            SimpleDateFormat df=new SimpleDateFormat("M/d HH:mm",Locale.JAPAN);
            while(c.moveToNext())data.add(new String[]{c.getString(0),c.getString(1),df.format(new Date(c.getLong(2))),c.getString(3),c.getString(4)});
        }
        LineContinuation.prepend(a.db,a.id,data);
        display(data);
    }
    boolean canSend(Persona p){
        return a.mirror.ready(p)&&p.n>0&&(lab.state==Lab.IDLE||lab.job!=null&&!lab.job.training);
    }
    void refreshAI(){
        Persona p=a.mirror.profile;
        boolean ready=a.mirror.ready(p);
        if(pendingAI!=null){
            if(!pendingAI.equals(draft.getText().toString().trim())||
                lab.state==Lab.IDLE&&(lab.engine==0||lab.embedding.isEmpty()||p!=null&&(p.n==0||!p.failure.isEmpty()))){
                pendingAI=null;
            }else if(visible&&canSend(p)){
                String input=pendingAI;pendingAI=null;
                draft.setText("");a.mirror.send(input);
                return;
            }
        }
        if(visible&&!ready&&p!=null&&p.n>0&&p.failure.isEmpty()&&lab.engine!=0&&!lab.embedding.isEmpty()&&lab.state==Lab.IDLE){
            String key=a.id;
            root.post(()->{if(visible&&room&&ai)a.mirror.train(key,p);});
        }
        if(visible&&prepareStart&&ready&&p.n>0&&lab.state==Lab.IDLE){
            prepareStart=false;
            String key=a.id;
            root.post(()->{if(visible&&room&&ai&&key.equals(a.id)&&lab.state==Lab.IDLE)a.mirror.prepare(key,p);});
        }
        String info=p==null?"履歴を確認中…":p.n==0?"本人の発言を待っています":ready?p.n+" 件を学習済み"
            :!p.failure.isEmpty()?p.failure:!p.progress.isEmpty()?p.progress:"学習の準備中";
        if(lab.restoring)info=pendingAI==null?"モデルを復元中…":"復元後に送信します";
        detail.setText(info+"\n"+(lab.restoring?lab.title:lab.engine==0?lab.status:lab.embedding.isEmpty()?"Qwen3-Embedding が必要です":lab.title));
        detail.setVisibility(ready?View.GONE:View.VISIBLE);
        boolean retry=p!=null&&!p.failure.isEmpty();
        setupAI.setVisibility(!ready&&(lab.engine==0||lab.embedding.isEmpty()||retry)&&lab.state==Lab.IDLE?View.VISIBLE:View.GONE);
        setupAI.setText(lab.engine==0?"「設定」で生成用モデルを選択":lab.embedding.isEmpty()?"「設定」で検索用モデルを選択":"学習を再試行");
        boolean enabled=pendingAI==null&&(canSend(p)||lab.engine==0&&lab.canRestore()&&!lab.embedding.isEmpty());
        send.setEnabled(enabled);send.setAlpha(enabled?1f:.4f);
        if(revision==a.mirror.timer.version)return;
        revision=a.mirror.timer.version;
        ArrayList<String[]> turns=new ArrayList<>();
        String sql="SELECT 1 AS mine,q AS body,sent AS stamp,seen,seq FROM ai_turns WHERE room=? AND kind=0 UNION ALL "+
            "SELECT 0,reply,due,ok,seq FROM ai_turns WHERE room=? AND ok IN (0,1) ORDER BY stamp,seq,mine DESC";
        SimpleDateFormat fmt=new SimpleDateFormat("HH:mm",Locale.JAPAN);
        try(Cursor c=a.db.rawQuery(sql,new String[]{a.id,a.id})){
            while(c.moveToNext()){
                boolean mine=c.getInt(0)==1;
                String time=c.getLong(2)==0?"":"  "+fmt.format(new Date(c.getLong(2)));
                String label=mine?"自分"+time+(c.getInt(3)==1?"  ·  既読":""):(c.getInt(3)==1?"AI":"生成状況")+time;
                turns.add(new String[]{c.getString(0),c.getString(1),label});
            }
        }
        LineContinuation.prepend(a.db,a.id,turns);
        display(turns);
    }
    void display(ArrayList<String[]> data){
        final boolean simulated=ai;
        int first=feed.getFirstVisiblePosition();
        boolean keep=feed.getChildCount()>0&&(feed.getLastVisiblePosition()<feed.getCount()-1||
            feed.getChildAt(feed.getChildCount()-1).getBottom()>feed.getHeight()+dp(6));
        int offset=keep?feed.getChildAt(0).getTop():0;
        feed.setAdapter(new BaseAdapter(){
            public int getCount(){return data.size();}
            public Object getItem(int p){return data.get(p);}
            public long getItemId(int p){return p;}
            public View getView(int p,View recycled,ViewGroup parent){
                String[] m=data.get(p);boolean me=m[0].equals("1");
                LinearLayout line=new LinearLayout(Talk.this);
                line.setGravity(Gravity.TOP);
                line.setPadding(dp(me?54:12),dp(6),dp(me?16:24),0);line.setClipToPadding(false);
                if(!me)avatar(line,a.peer,peerIcon,30,13,a.imported());
                LinearLayout block=col();block.setGravity(me?Gravity.END:Gravity.START);block.setClipChildren(false);line.setClipChildren(false);
                LinearLayout.LayoutParams content=new LinearLayout.LayoutParams(0,-2,1);
                if(!me)content.leftMargin=dp(8);
                line.addView(block,content);
                TextView text=label(block,m[1],14,me?white:ink);text.setIncludeFontPadding(false);
                text.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));text.setBackground(me?primary(12):outline(white,12));
                shade(text,3,0xff62697d);text.setTextIsSelectable(true);pad(text,16,10);
                TextView caption=label(block,m[2]+(!simulated&&!a.imported()&&me&&!"-1".equals(m[3])?(m[3].equals("5")?"  ·  既読":m[3].equals("1")?"  ·  配信済み":m[3].equals("2")?"  ·  送信待ち":m[3].equals("3")?"  ·  サーバー保管中":m[3].equals("4")?"  ·  配信確認期限切れ":"  ·  配信未確認"):""),10,0xff778398);caption.setGravity(me?Gravity.END:Gravity.START);
                // Read receipts depend on the visible message body, not its avatar.
                line.setTag(text);
                return line;
            }
        });
        if(keep)feed.setSelectionFromTop(first,offset);else if(!data.isEmpty())feed.setSelection(data.size()-1);
        if(!ai)queueCheck();
    }
    boolean resumed;
    final Runnable checkRead=this::checkVisible;
    void queueCheck(){
        root.removeCallbacks(checkRead);
        if(resumed&&room&&!ai&&!a.imported())root.postDelayed(checkRead,250);
    }
    protected void onResume(){super.onResume();resumed=true;lab.restoreModel();options.showNotice();queueCheck();}
    protected void onPause(){resumed=false;root.removeCallbacks(checkRead);super.onPause();}
    public void onWindowFocusChanged(boolean focus){
        super.onWindowFocusChanged(focus);if(root!=null&&focus)queueCheck();
    }
    void checkVisible(){
        if(!resumed||!visible||!room||ai||a.imported()||!hasWindowFocus()||!a.id.equals(a.visible)||
           !feed.isShown()||!getSystemService(PowerManager.class).isInteractive()||
           getSystemService(KeyguardManager.class).isKeyguardLocked())return;
        List<String> ids=new ArrayList<>();
        Rect bounds=new Rect();
        for(int i=0;i<feed.getChildCount();i++){
            View row=feed.getChildAt(i);
            int pos=feed.getFirstVisiblePosition()+i;
            if(pos>=feed.getCount())break;
            String[] m=(String[])feed.getItemAtPosition(pos);
            if(!"0".equals(m[0])||!"6".equals(m[3]))continue;
            View body=(View)row.getTag();
            if(body.getGlobalVisibleRect(bounds)&&bounds.height()>=Math.min(body.getHeight(),feed.getHeight())/2){
                ids.add(m[4]);m[3]="7";
            }
        }
        a.viewed(a.id,ids);
    }
}
