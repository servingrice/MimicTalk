package jp.local.probe;

import android.app.Activity;
import android.os.Bundle;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Log;
import android.widget.TextView;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

// Only compiled into an isolated test APK. Never run on a user's database.
public final class DeviceFeaturesTest extends Activity {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static int value(SQLiteDatabase db,String sql,String key){
        try(Cursor c=db.rawQuery(sql,new String[]{key})){check(c.moveToFirst());return c.getInt(0);}
    }
    static void test(MessengerApp app)throws Exception{
        Lab lab=(Lab)app.ctx;
        SQLiteDatabase db=app.db;
        StringBuilder log=new StringBuilder("2026/04/10\n");
        for(int i=0;i<120;i++){
            String who=i%2==0?"自分":"アオ";
            String text=i%2==0?"何時に集まる？":i%4==1?"ほんまに行く？":"明日やで";
            log.append(String.format(Locale.ROOT,"%02d:%02d\t%s\t%s%d\n",8+i/60,i%60,who,i%2==0?text:"",i));
            if(i%2==1)log.insert(log.length()-1,text);
        }
        LineHistory file=LineHistory.read(new ByteArrayInputStream(log.toString().getBytes(StandardCharsets.UTF_8)));
        String source=LineImport.save(db,file,"自分","アオ");
        for(int n:ComputePolicy.WINDOWS){
            lab.changeWindow(n);
            Persona p=app.mirror.memory.read(source,"アオ","",lab.window(),()->false);
            check(p.n==n/2&&p.corpus.pairs().size()==n/2);
            check(p.corpus.pairs().get(0).trigger.endsWith(Integer.toString(120-n)));
            check(p.dialect.marked==n/2&&p.dialect.area(p.n).contains("関西"));
            check(app.mirror.timer.rhythm(source).samples.size()==n/2);
            check(StyleGuide.samples(p,p.corpus.pairs()).size()==n/2);
        }
        String local=LineContinuation.create(app,source,null);
        String network=LineContinuation.create(app,source,Wire.invite("http://127.0.0.1:18808"));
        for(String key:Arrays.asList(local,network)){
            db.execSQL("UPDATE rooms SET name='別の表示名' WHERE id=?",new Object[]{key});
            List<String[]> turns=new ArrayList<>();
            LineContinuation.prepend(db,key,turns);
            check(turns.size()==120);
            for(int i=0;i<120;i++){
                check(turns.get(i)[0].equals(i%2==0?"1":"0"));
                check(turns.get(i)[2].contains(i%2==0?"自分":"アオ"));
                check(turns.get(i)[1].equals(file.pair("自分","アオ").get(i).body));
            }
            db.execSQL("UPDATE msgs SET delivered=2 WHERE room=?",new Object[]{key});
            check(value(db,"SELECT count(*) FROM msgs WHERE room=? AND delivered=-1",key)==120);
            check(value(db,"SELECT count(*) FROM msgs WHERE room=? AND delivered IN (2,7,8)",key)==0);
            check(app.pendingReads(key).isEmpty());
            check(app.mirror.memory.read(key,"アオ","",20,()->false).inherited);
            db.execSQL("DELETE FROM msgs WHERE room=?",new Object[]{key});
            db.execSQL("DELETE FROM rooms WHERE id=?",new Object[]{key});
            check(!LineContinuation.has(db,key));
        }
        check(value(db,"SELECT count(*) FROM msgs WHERE room=?",source)==120);
        check(LineImport.save(db,file,"自分","アオ").equals(source));
        check(value(db,"SELECT count(*) FROM msgs WHERE room=?",source)==120);
        check(value(db,"SELECT count(*) FROM line_clock WHERE room=?",source)==120);
        lab.setInstantReplies(false);
        app.select(source);
        app.mirror.profile=app.mirror.memory.read(source,"アオ","",20,()->false);
        Mirror.Job job=app.mirror.new Job("今日は何時に集合？");
        check(job.dueAt>job.readAt&&job.readAt>job.sent);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND due>opened AND opened>sent AND ok=2",source)==1);
        Mirror.Job next=app.mirror.new Job("駅でいい？");
        check(next.input.equals(job.input+"||駅でいい？"));
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND ok=2",source)==1);
        next.dueAt=System.currentTimeMillis()-1000;
        next.readAt=next.dueAt-1000;
        next.count=1;
        lab.text="いいよ";
        app.mirror.timer.finish(next,true);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND ok=1 AND seen=1 AND due>=opened",source)==1);
        app.mirror.erase();
        replies(app,source);
        // Only the target's messages inside the selected window are evidence.
        StringBuilder history=new StringBuilder("2026/04/11\n");
        for(int i=0;i<20;i++){
            String reply=i<10?(i%2==0?"ほんまに楽しみ":"行くで、明日やで"):(i%2==0?"うん、行くよ":"楽しみだね");
            history.append(String.format(Locale.ROOT,"12:%02d\t自分\tほんまに行く？\n12:%02d\tミドリ\t%s\n",i*2,i*2+1,reply));
        }
        LineHistory sample=LineHistory.read(new ByteArrayInputStream(history.toString().getBytes(StandardCharsets.UTF_8)));
        String room=LineImport.save(db,sample,"自分","ミドリ");
        Persona recent=app.mirror.memory.read(room,"ミドリ","",20,()->false);
        Persona full=app.mirror.memory.read(room,"ミドリ","",40,()->false);
        check(recent.dialect.marked==0&&StyleGuide.system(recent).contains("標準語"));
        check(full.dialect.area(full.n).contains("関西")&&!StyleGuide.system(full).contains("標準語"));
    }
    static void replies(MessengerApp app,String key){
        Lab lab=(Lab)app.ctx;
        SQLiteDatabase db=app.db;
        Mirror mirror=app.mirror;
        ReplyAlarm.Timer timer=mirror.timer;

        // Deliver ready replies and their follow-ups now, but keep autonomous starters scheduled.
        Mirror.Job normal=mirror.new Job("何時に来る？");
        normal.count=2;
        lab.text="もう出るよ||あとでね";
        timer.finish(normal,true);
        long later=System.currentTimeMillis()+3600000;
        timer.extra(key,"おはよう",later,1);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND ok=3",key)==3);
        lab.setInstantReplies(true);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND ok=1 AND seen=1",key)==2);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND kind=1 AND ok=3 AND due="+later,key)==1);
        mirror.erase();

        // No wait for a read receipt, burst collection, or the second bubble.
        Mirror.Job quick=mirror.new Job("またね");
        check(quick.instant&&!quick.silent&&quick.readAt==quick.sent&&quick.dueAt==quick.sent);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND ok=2 AND seen=1",key)==1);
        quick.count=2;
        lab.text="うん||また明日";
        timer.finish(quick,true);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND ok=1",key)==2);
        check(value(db,"SELECT count(DISTINCT due) FROM ai_turns WHERE room=?",key)==1);
        timer.tick();
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=?",key)==2);
        mirror.erase();

        // A toggle during generation switches off pacing without losing the work.
        lab.setInstantReplies(false);
        Mirror.Job active=mirror.new Job("今から行ける？");
        check(!active.instant&&active.dueAt>active.sent);
        Mirror.Job starter=mirror.new Job(key,mirror.profile,later);
        lab.queue.add(starter);
        lab.job=active;
        lab.maxWorkers=4;lab.costs=new ComputePolicy(650000000L,4);
        active.expected=10;active.attempt=1;
        check(lab.beforeBatch(0,1)!=4);
        lab.setInstantReplies(true);
        check(active.instant&&!starter.instant&&lab.beforeBatch(0,1)==4);
        lab.setInstantReplies(false);
        check(active.instant&&!lab.instantReplies());
        lab.queue.remove(starter);lab.job=null;
        active.count=1;lab.text="いけるよ";
        timer.finish(active,true);
        check(value(db,"SELECT count(*) FROM ai_turns WHERE room=? AND ok=1 AND due<"+active.dueAt,key)==1);
        mirror.erase();
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        if(!getPackageName().equals("jp.local.probe.nextcheck"))throw new SecurityException();
        String run=getIntent().getStringExtra("run");
        TextView out=new TextView(this);setContentView(out);
        try{
            test(MessengerApp.get(this));
            Log.i("MTCheck",run+" PASS snapshots, roles, queue isolation, windows, timing, dialect, standard Japanese and instant replies");out.setText("PASS");
        }catch(Throwable error){Log.e("MTCheck",run+" FAIL",error);out.setText("FAIL");}
    }
}
