package jp.local.probe;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.view.*;
import android.widget.*;
import android.text.*;
import java.util.*;

public class SettingsScreen extends LabScreen {
    @Override void imported(String key){}
    Lab lab;
    final int accent=0xff2656ae;
    final String test="友達から「明日ひま？ラーメン食べに行かない？」と来た。行けるとカジュアルに一言で返して。";
    final String travel="京都を日帰りで旅行する友達に、朝から夜までのおすすめの過ごし方を日本語で200文字ほどで紹介して。";
    Button send,bench,reset;
    CompoundButton notice;
    TextView noticeLabel;
    TextView model,status,stats,system,info,answer;
    LinearLayout chat,card;
    EditText entry;
    ScrollView scroll;
    int rev=-1;
    boolean visible;
    String pendingTest;
    final Runnable update=this::render;
    LinearLayout box(LinearLayout parent,boolean row){
        LinearLayout b=new LinearLayout(this);b.setOrientation(row?0:1);
        if(parent!=null)parent.addView(b,-1,-2);return b;
    }
    TextView label(LinearLayout p,String s,int size,int color){
        TextView t=new TextView(this);t.setTextSize(size);t.setTextColor(color);t.setText(s);
        t.setPadding(0,dp(2),0,dp(2));p.addView(t,-1,-2);return t;
    }
    Button button(LinearLayout p,String s,boolean strong,View.OnClickListener action){
        Button b=new Button(this);b.setText(s);b.setTypeface(Typeface.DEFAULT);b.setTextSize(14);b.setAllCaps(false);
        b.setMinimumWidth(0);b.setMinWidth(0);b.setPadding(dp(4),0,dp(4),0);
        b.setBackground(strong?primary(24):bg(SOFT,24));b.setTextColor(strong?white:muted);
        if(strong)shade(b,3,0xff59639a);
        b.setOnClickListener(action);
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(0,dp(42),1);
        l.setMargins(dp(3),dp(6),dp(3),dp(6));p.addView(b,l);return b;
    }
    void enable(View b,boolean active){b.setEnabled(active);b.setAlpha(active?1f:.65f);}
    void single(TextView t){t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);}
    void weighted(View v,int weight){v.setLayoutParams(new LinearLayout.LayoutParams(0,-2,weight));}
    @Override boolean editingTextAt(int x,int y){
        android.graphics.Rect bounds=new android.graphics.Rect();
        return (entry!=null&&entry.getGlobalVisibleRect(bounds)&&bounds.contains(x,y))||super.editingTextAt(x,y);
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);lab=(Lab)getApplication();
        LinearLayout root=col();background(root);
        tabs(root,true,()->{
            startActivity(new Intent(this,Talk.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
            finish();
        });
        scroll=new ScrollView(this);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout body=col();scroll.addView(body);body.setPadding(dp(16),dp(4),dp(16),dp(18));body.setClipToPadding(false);
        card=box(body,false);sectionCard(card);
        card.setOnClickListener(v->{if(lab.state==Lab.IDLE)choose();});
        LinearLayout face=box(card,false);pad(face,15,12);
        label(face,"ローカルAI",11,muted);
        LinearLayout top=box(face,true);top.setGravity(Gravity.CENTER_VERTICAL);
        model=label(top,"",19,ink);strong(model);single(model);weighted(model,1);
        TextView more=label(top,"選択  ▾",12,accent);more.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
        more.setBackground(bg(0xffebf2ff,18));pad(more,11,6);
        info=label(face,"",11,muted);single(info);
        divider(card);
        LinearLayout summary=box(card,false);summary.setBackgroundColor(SKY);pad(summary,15,11);
        status=label(summary,"",14,ink);strong(status);status.setCompoundDrawablePadding(dp(6));
        stats=label(summary,"",12,ink);
        system=label(summary,"",11,muted);
        LinearLayout notifications=section(body);
        LinearLayout line=row(notifications);line.setMinimumHeight(dp(46));
        TextView caption=label(line,"生成完了の通知",15,ink);strong(caption);weight(caption);
        noticeLabel=label(line,"",13,ink);noticeLabel.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));pad(noticeLabel,8,0);
        notice=slider(false);notice.setContentDescription("生成完了の通知");
        line.addView(notice,dp(44),dp(46));
        notice.setOnClickListener(v->{
            showNotice();
            if(getSystemService(NotificationManager.class).areNotificationsEnabled())
                startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()).putExtra(Settings.EXTRA_CHANNEL_ID,InferService.DONE));
            else notificationPermission(lab,true);
        });
        notifications.setOnClickListener(v->notice.performClick());
        LinearLayout compute=section(body);
        strong(label(compute,"ミミックと端末内AI",15,ink));
        LinearLayout quick=row(compute);
        weight(label(quick,"即レスモード",13,ink));
        CompoundButton instant=slider(false);
        instant.setContentDescription("即レスモード");
        instant.setChecked(lab.instantReplies());
        quick.addView(instant,dp(48),dp(48));
        instant.setOnCheckedChangeListener((v,checked)->lab.setInstantReplies(checked));
        quick.setOnClickListener(v->instant.performClick());
        label(compute,"すべてのミミックが生成完了後すぐに返信します。オンにすると、表示待ちの返信もすぐに届きます。",12,muted);
        divider(compute);
        TextView mode=preference(compute,"バックグラウンド計算",ComputePolicy.MODES[lab.lifecycle.mode()]);
        mode.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("バックグラウンド計算")
            .setSingleChoiceItems(ComputePolicy.MODES,lab.lifecycle.mode(),(d,index)->{
                lab.lifecycle.set(index);mode.setText(ComputePolicy.MODES[index]+"  ▾");d.dismiss();
            }).setNegativeButton("閉じる",null).show());
        label(compute,"オフの間は画面消灯時や他のアプリの使用中に計算を止め、戻ると再開します。",12,muted);
        divider(compute);
        TextView size=preference(compute,"学習する履歴",lab.window()+"通");
        size.setOnClickListener(v->{
            String[] choices=new String[ComputePolicy.WINDOWS.length];
            int selected=0;
            for(int i=0;i<choices.length;i++){
                choices[i]=ComputePolicy.WINDOWS[i]+"通";
                if(ComputePolicy.WINDOWS[i]==lab.window())selected=i;
            }
            new AlertDialog.Builder(this).setTitle("学習する履歴")
                .setSingleChoiceItems(choices,selected,(d,index)->{
                    lab.changeWindow(ComputePolicy.WINDOWS[index]);size.setText(choices[index]+"  ▾");d.dismiss();
                }).setNegativeButton("閉じる",null).show();
        });
        label(compute,"全トーク共通。双方の直近の発言を使います。変更後はミミックを開くと再学習します。",12,muted);
        LinearLayout tests=section(body);pad(tests,15,14);
        strong(label(tests,"文章生成テスト",15,ink));
        LinearLayout r=box(tests,true);r.setClipChildren(false);
        bench=button(r,"定型テスト",true,v->new AlertDialog.Builder(this).setTitle("履歴を消して計測")
            .setItems(new String[]{"短い返信  /  ラーメンの誘い","長めの文章  /  旅行の提案"},(d,i)->begin(i==0?test:travel,true)).show());
        reset=button(r,"会話を消去",false,v->{lab.clear();entry.setText("");render();});
        chat=box(tests,false);
        r=dock(root);
        entry=new EditText(this);entry.setTextSize(14);entry.setHint("メッセージを入力");entry.setTextColor(ink);
        entry.setHintTextColor(0xff9099a9);entry.setMaxLines(3);entry.setSaveEnabled(false);
        entry.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2048)});
        entry.setText(lab.draft);panel(entry,white,24,4);entry.setMinHeight(dp(42));entry.setPadding(dp(12),dp(11),dp(10),dp(11));
        entry.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){lab.draft=s.toString();}
            public void afterTextChanged(Editable s){}
        });
        r.addView(entry,new LinearLayout.LayoutParams(0,-2,3));
        send=button(r,"送信",true,v->{
            if(lab.job!=null)return;
            if(lab.state>=Lab.PENDING){lab.cancel();return;}
            if(lab.engine==0&&!lab.canRestore()){choose();return;}
            String msg=entry.getText().toString().trim();if(!msg.isEmpty())begin(msg,false);
        });
        LinearLayout.LayoutParams sendSize=new LinearLayout.LayoutParams(dp(75),dp(42));
        sendSize.leftMargin=dp(9);send.setLayoutParams(sendSize);
        render();
    }
    LinearLayout section(LinearLayout parent){
        LinearLayout section=box(parent,false);
        panel(section,white,16,5);pad(section,15,10);
        ((LinearLayout.LayoutParams)section.getLayoutParams()).topMargin=dp(16);
        return section;
    }
    TextView preference(LinearLayout parent,String title,String current){
        LinearLayout line=row(parent);line.setMinimumHeight(dp(48));
        TextView key=label(line,title,13,ink);weight(key);
        TextView value=label(line,current+"  ▾",13,accent);
        value.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
        value.setMaxWidth(dp(145));value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        value.setMinHeight(dp(46));pad(value,6,4);
        line.setOnClickListener(v->value.performClick());
        return value;
    }
    void showNotice(){
        NotificationManager m=getSystemService(NotificationManager.class);
        boolean on=m.areNotificationsEnabled()&&m.getNotificationChannel(InferService.DONE).getImportance()>0;
        noticeLabel.setText(on?"オン":"オフ");notice.setChecked(on);
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] r){super.onRequestPermissionsResult(code,p,r);showNotice();}
    @Override protected void onResume(){super.onResume();lab.restoreModel();showNotice();}
    @Override protected void onStart(){super.onStart();visible=true;lab.observer=update;render();system.post(health);}
    @Override protected void onStop(){
        visible=false;if(lab.observer==update)lab.observer=null;
        system.removeCallbacks(health);super.onStop();
    }
    final Runnable health=new Runnable(){public void run(){
        if(!visible)return;
        ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();
        getSystemService(ActivityManager.class).getMemoryInfo(m);
        int heat=getSystemService(PowerManager.class).getCurrentThermalStatus();
        String[] scale={"通常","軽微","中程度","高","重大","緊急","終了"};
        system.setText(String.format(Locale.US,"空き %.2f GB   /   アプリ PSS %.2f GB   /   熱 %s",m.availMem/1e9,Debug.getPss()*1024.0/1e9,scale[Math.min(6,Math.max(0,heat))]));
        system.postDelayed(this,3000);
    }};
    void begin(String msg,boolean standard){
        lab.restoreModel();
        if(lab.restoring){
            if(!standard){pendingTest=msg;render();}
            return;
        }
        if(lab.engine==0||lab.state!=Lab.IDLE)return;
        entry.setText("");lab.begin(msg,standard);
    }
    void render(){
        boolean idle=lab.state==Lab.IDLE,live=lab.job==null&&lab.state>=Lab.PENDING;
        if(pendingTest!=null&&idle&&visible){
            String msg=pendingTest;pendingTest=null;
            if(lab.engine!=0&&entry.getText().toString().trim().equals(msg)){
                begin(msg,false);return;
            }
        }
        model.setText(lab.model.isEmpty()&&idle?"モデル未選択":lab.title);
        boolean loaded=lab.engine!=0&&idle;
        GradientDrawable dot=bg(loaded?GREEN:idle?0xff9aa6b8:BLUE,8);dot.setSize(dp(8),dp(8));
        status.setCompoundDrawablesWithIntrinsicBounds(dot,null,null,null);
        status.setText("モデルを選択してください".equals(lab.status)?"セットアップ待ち":lab.status);info.setText(lab.meta);stats.setText(lab.metrics);stats.setVisibility(TextUtils.isEmpty(lab.metrics)?View.GONE:View.VISIBLE);
        card.setEnabled(idle);enable(bench,idle&&lab.engine!=0);enable(reset,idle&&!lab.chat.isEmpty());
        enable(send,pendingTest==null&&(idle||lab.restoring||live&&!lab.stop));entry.setEnabled(idle||lab.restoring);
        send.setText(pendingTest!=null?"送信待ち":live?"停止":lab.engine==0&&!lab.canRestore()?"選択":"送信");
        if(rev!=lab.revision){
            rev=lab.revision;chat.removeAllViews();answer=null;
            if(lab.chat.isEmpty()){
                if(lab.state==Lab.LOADING){label(chat,"モデルを準備しています…",14,muted);}else if(lab.engine==0){

                    label(chat,"「選択」から生成用のGGUFを追加してください。複数のモデルをまとめて登録できます。",13,muted);
                }else label(chat,"回答は端末内で生成します。テストの会話は保存しません。",13,muted);
            }
            for(int i=0;i<lab.chat.size();i++)answer=bubble(lab.chat.get(i),i%2==0);
            if(!lab.chat.isEmpty())bottom();
        }
        if(answer!=null&&!lab.chat.isEmpty()){
            String text=lab.chat.get(lab.chat.size()-1);
            if(!answer.getText().toString().equals(text)){answer.setText(text);bottom();}
        }
    }
    void choose(){
        ArrayList<String> ids=new ArrayList<>(lab.library.keySet());
        ids.sort(Comparator.comparing(i->rank(lab.library.get(i))));
        ArrayList<String> rows=new ArrayList<>();
        for(String id:ids){
            String name=lab.library.get(id);
            rows.add((id.equals(lab.model)?"✓  ":"")+Lab.shortName(name)+"\n"+Lab.mode(name)+"  ·  "+name);
        }
        rows.add("＋  GGUFを追加\n生成用 または Qwen3-Embedding");
        rows.add(lab.embedding.isEmpty()?"検索用モデルを選択…":"検索用  ✓  Qwen3-Embedding  ·  変更…");
        if(lab.engine!=0)rows.add("メモリからモデルを解放");
        if(!ids.isEmpty()||!lab.embedding.isEmpty())rows.add("登録を解除…");
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle("モデルを選択")
            .setNegativeButton("閉じる",null).create();
        ScrollView sv=new ScrollView(this);LinearLayout menu=box(null,false);sv.addView(menu);
        menu.setPadding(dp(16),dp(6),dp(16),dp(6));
        for(int index=0;index<rows.size();index++){
            final int pos=index;
            TextView line=label(menu,rows.get(pos),pos<ids.size()?14:15,ink);
            line.setPadding(dp(12),dp(13),dp(12),dp(13));line.setMinHeight(dp(48));
            if(pos==ids.size())line.setTextColor(accent);
            if(pos<ids.size()&&ids.get(pos).equals(lab.model))line.setBackground(bg(SKY,14));
            line.setOnClickListener(v->{
                dlg.dismiss();
                if(pos<ids.size()){String id=ids.get(pos);if(!id.equals(lab.model))switchTo(id);}
                else if(pos<=ids.size()+1)pick(pos>ids.size());
                else if(lab.engine!=0&&pos==ids.size()+2)switchTo("");
                else remove(ids);
            });
        }
        dlg.setView(sv);dlg.show();
    }
    int rank(String name){
        if(name.contains("0.6B"))return 0;
        if(name.contains("1.7B"))return 1;
        return 2;
    }
    void switchTo(String id){
        Runnable change=()->{entry.setText("");lab.select(id);};
        if(lab.chat.isEmpty()&&entry.length()==0)change.run();
        else new AlertDialog.Builder(this).setTitle("会話を消去しますか？")
            .setMessage("切り替えると、この画面の会話と入力内容が消えます。")
            .setPositiveButton("続ける",(d,i)->change.run()).setNegativeButton("戻る",null).show();
    }
    void remove(ArrayList<String> ids){
        ids.remove(lab.model);
        if(!lab.embedding.isEmpty())ids.add(lab.embedding);
        if(ids.isEmpty()){Toast.makeText(this,"使用中のモデルは先に解放してください",Toast.LENGTH_LONG).show();return;}
        String[] rows=new String[ids.size()];for(int i=0;i<rows.length;i++)rows[i]=ids.get(i).equals(lab.embedding)?"検索用  ·  Qwen3-Embedding":lab.library.get(ids.get(i));
        new AlertDialog.Builder(this).setTitle("登録だけを解除（ファイルは保持）")
            .setItems(rows,(d,i)->{lab.forget(ids.get(i));choose();}).setNegativeButton("戻る",null).show();
    }
    void pick(boolean searchOnly){
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
           .putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download/S24Lab"))
           .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
           .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,!searchOnly).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),searchOnly?12:11);
    }
    @Override protected void onActivityResult(int code,int rc,Intent data){
        super.onActivityResult(code,rc,data);if((code!=11&&code!=12)||rc!=RESULT_OK||data==null)return;
        if(lab.state!=Lab.IDLE){Toast.makeText(this,"処理の終了後にもう一度選んでください",Toast.LENGTH_LONG).show();return;}
        ArrayList<String> ids=new ArrayList<>();
        ClipData items=data.getClipData();
        if(items!=null){
            for(int i=0;i<items.getItemCount();i++)ids.add(lab.register(items.getItemAt(i).getUri(),code==12));
        }else if(data.getData()!=null)ids.add(lab.register(data.getData(),code==12));
        boolean registered=ids.contains(lab.embedding);
        ids.removeIf(id->!lab.library.containsKey(id));
        if(registered){
            Toast.makeText(this,"AIトークの検索用モデルを登録しました",Toast.LENGTH_SHORT).show();
            if(ids.isEmpty()){render();return;}
        }
        if(ids.isEmpty()){Toast.makeText(this,code==12?"検索用の Qwen3-Embedding-0.6B-Q8_0.gguf を選んでください":"端末内の .gguf を選択してください",Toast.LENGTH_LONG).show();return;}
        ids.sort(Comparator.comparing(i->rank(lab.library.get(i))));
        if(lab.engine==0||ids.size()==1)switchTo(ids.get(0));else choose();
    }
    TextView bubble(String text,boolean me){
        TextView t=label(chat,text,14,me?white:ink);t.setBackground(me?primary(12):outline(white,12));
        t.setPadding(dp(14),dp(10),dp(14),dp(10));t.setTextIsSelectable(true);
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-2,-2);l.gravity=me?Gravity.END:Gravity.START;
        l.setMargins(dp(me?32:0),dp(5),dp(me?0:32),dp(5));t.setLayoutParams(l);return t;
    }
    void bottom(){scroll.post(()->scroll.scrollTo(0,scroll.getChildAt(0).getHeight()));}
}
