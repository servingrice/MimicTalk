package jp.local.probe;

import android.app.Activity;
import android.app.Notification;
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
        app.mirror.erase();
        app.pref.edit().remove("starter-"+source).apply();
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
        followUps(app,source);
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
    static void message(Notification n,String title,String body){
        check(n.visibility==Notification.VISIBILITY_PRIVATE&&n.contentIntent!=null);
        check(title.contentEquals(n.extras.getCharSequence(Notification.EXTRA_TITLE)));
        check(body.contentEquals(n.extras.getCharSequence(Notification.EXTRA_TEXT)));
        check("Mimic Talk".contentEquals(n.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)));
        check("新着メッセージ".contentEquals(n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT)));
    }
    static Mirror.Job planned(MessengerApp app,String key){
        Lab lab=(Lab)app.ctx;
        Mirror.Job normal=app.mirror.new Job("明日集まろう");
        lab.job=normal;normal.count=2;
        lab.text="いいね||何時に集合する？";
        normal.finish(true);
        lab.job=null;
        check(lab.queue.size()==1);
        Mirror.Job checkIn=lab.queue.remove();
        check(checkIn.follow!=null&&checkIn.key.equals(key));
        lab.text=checkIn.follow.select("1");
        return checkIn;
    }
    static void followUps(MessengerApp app,String key){
        Lab lab=(Lab)app.ctx;
        SQLiteDatabase db=app.db;
        Mirror mirror=app.mirror;
        ReplyAlarm.Timer timer=mirror.timer;
        lab.changeWindow(20);
        mirror.profile=mirror.memory.read(key,"アオ","",20,()->false);
        message(app.messageNotice(key,true,"本文"),"アオのミミック","本文");
        message(app.messageNotice(key,false,"本文"),"アオ","本文");
        String pending="SELECT count(*) FROM ai_turns WHERE room=? AND kind=3 AND ok=3";
        String arrived="SELECT count(*) FROM ai_turns WHERE room=? AND kind=3 AND ok=1";
        Mirror.Job job=planned(app,key);
        job.finish(true);
        check(value(db,pending+" AND due=0",key)==1);
        db.execSQL("UPDATE ai_turns SET opened=1,due=2 WHERE room=? AND kind=0",new Object[]{key});
        timer.tick();
        check(value(db,pending+" AND due=0",key)==1);
        long before=System.currentTimeMillis();
        lab.setInstantReplies(true);
        timer.expediteReplies(before);
        check(value(db,pending+" AND due>="+(before+FollowUp.WAIT),key)==1);
        check(value(db,arrived,key)==0);
        db.execSQL("UPDATE ai_turns SET due=? WHERE room=? AND kind=3",new Object[]{before,key});
        timer.tick();timer.tick();
        check(value(db,arrived,key)==1&&value(db,pending,key)==0);
        mirror.erase();

        Mirror.Job immediate=planned(app,key);
        immediate.finish(true);
        check(value(db,pending+" AND due="+(immediate.sent+FollowUp.WAIT),key)==1);
        mirror.toggle(key);
        check(value(db,pending,key)==0);
        mirror.erase();
        mirror.toggle(key);
        Mirror.Job cancel=planned(app,key);
        lab.job=cancel;
        mirror.send("10時にしよう");
        check(cancel.cancelled&&lab.queue.size()==1);
        cancel.finish(true);
        lab.queue.clear();lab.job=null;
        check(value(db,pending,key)==0);
        mirror.erase();

        planned(app,key).finish(true);
        check(value(db,pending,key)==1);
        lab.job=mirror.new Job(key,mirror.profile,System.currentTimeMillis()+10000);
        mirror.send("10時にしよう");
        check(value(db,pending,key)==0);
        lab.queue.clear();lab.job=null;
        mirror.erase();
        planned(app,key).finish(true);
        db.execSQL("UPDATE ai_turns SET due=1 WHERE room=? AND kind=3",new Object[]{key});
        timer.tick();
        check(value(db,pending,key)==0&&value(db,arrived,key)==0);
        mirror.erase();
        lab.setInstantReplies(false);
    }
    // Simulate native failures without loading a multi-GB model in the test suite.
    static final class RecoveryLab extends Lab {
        int loads,runs,failures;
        RecoveryLab(Lab app,int failures){
            attachBaseContext(app);
            prefs=app.getSharedPreferences("recovery-test",MODE_PRIVATE);
            this.failures=failures;
            model=android.net.Uri.fromFile(new java.io.File(app.getApplicationInfo().sourceDir)).toString();
            engine=1;
        }
        @Override boolean healthy(long h){return h!=0;}
        @Override int threads(long h){return 2;}
        @Override void release(long h){}
        @Override long load(int fd,boolean search){loads++;return 2;}
        @Override int run(long h,byte[] input,int limit,boolean fresh,float temperature,float penalty){
            runs++;
            if(runs<=failures)return -2;
            count=1;return 0;
        }
        int checkRun(){return runChecked(new byte[]{1},4,true,0,1);}
    }
    static void recovery(Lab app){
        check(!app.healthy(0));
        RecoveryLab retry=new RecoveryLab(app,1);
        check(retry.checkRun()==0&&retry.loads==1&&retry.runs==2);
        RecoveryLab broken=new RecoveryLab(app,3);
        check(broken.checkRun()==-2&&broken.loads==1&&broken.runs==2);
        RecoveryLab ready=new RecoveryLab(app,0);
        ready.restoreModel();
        check(ready.checkRun()==0&&ready.loads==0&&ready.runs==1);
        RecoveryLab missing=new RecoveryLab(app,0);
        missing.engine=0;
        check(missing.checkRun()==0&&missing.loads==1&&missing.runs==1);
        missing.stop=true;
        check(missing.checkRun()==2&&missing.runs==1);
        missing.engine=0;
        missing.prefs.edit().remove("last").apply();
        missing.restoreModel();
        check(!missing.canRestore()&&missing.state==Lab.IDLE);
    }
    // Optional emulator check with a local Qwen GGUF, notification permission and a synthetic plan.
    void checkModel(MessengerApp app,String run){
        Lab lab=(Lab)app.ctx;
        String key=app.id;
        lab.changeWindow(20);
        app.mirror.profile=app.mirror.memory.read(key,"アオ","",20,()->false);
        lab.setInstantReplies(true);
        Mirror.Job job=planned(app,key);
        lab.job=job;
        lab.worker.execute(()->{
            try(android.os.ParcelFileDescriptor fd=android.os.ParcelFileDescriptor.open(
                    new java.io.File(getExternalFilesDir(null),"choice.gguf"),android.os.ParcelFileDescriptor.MODE_READ_ONLY)){
                lab.engine=lab.load(fd.getFd(),false);
                check(lab.healthy(lab.engine));
                lab.maxWorkers=lab.threads(lab.engine);
                lab.resetRun(lab.engine);
                int rc=job.infer();
                check(rc==0&&!lab.text.isEmpty());
                lab.release(lab.engine);lab.engine=0;
                lab.main.post(()->{
                    job.finish(true);lab.job=null;
                    app.db.execSQL("UPDATE ai_turns SET due=? WHERE room=? AND kind=3 AND ok=3",new Object[]{System.currentTimeMillis()-1,key});
                    app.mirror.timer.tick();
                    lab.main.postDelayed(()->{
                        try{
                            boolean found=false;
                            for(android.service.notification.StatusBarNotification item:app.nm.getActiveNotifications()){
                                if(item.getId()==45&&key.equals(item.getTag())){
                                    message(item.getNotification(),"アオのミミック",lab.text);
                                    found=true;
                                }
                            }
                            check(found);
                            app.mirror.erase();lab.setInstantReplies(false);
                            Log.i("MTCheck",run+" PASS Qwen local selection and posted message");
                        }catch(Throwable e){Log.e("MTCheck",run+" FAIL notification",e);}
                    },1500);
                });
            }catch(Throwable e){Log.e("MTCheck",run+" FAIL local selection",e);}
        });
    }
    public void onCreate(Bundle b){
        super.onCreate(b);
        if(!getPackageName().equals("jp.local.probe.nextcheck"))throw new SecurityException();
        String run=getIntent().getStringExtra("run");
        TextView out=new TextView(this);setContentView(out);
        try{
            test(MessengerApp.get(this));
            recovery((Lab)getApplication());
            if(getIntent().getBooleanExtra("followModel",false)){checkModel(MessengerApp.get(this),run);return;}
            Log.i("MTCheck",run+" PASS follow-ups, private message notifications, recovery, snapshots, roles, queue isolation, windows, timing, dialect, standard Japanese and instant replies");out.setText("PASS");
        }catch(Throwable error){Log.e("MTCheck",run+" FAIL",error);out.setText("FAIL");}
    }
}
