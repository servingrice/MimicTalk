package jp.local.probe;
import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;

public final class ReplyAlarm extends BroadcastReceiver {
    public void onReceive(Context c,Intent i){MessengerApp.get(c).mirror.timer.tick();}
    static final class Timer {
        final MessengerApp app;
        final SQLiteDatabase db;
        final Lab lab;
        final AlarmManager alarms;
        final PendingIntent alarm;
        final Runnable wake=this::tick;
        long scheduled;
        int version;
        Timer(MessengerApp a){
            app=a;lab=(Lab)a.ctx;db=a.db;
            alarms=lab.getSystemService(AlarmManager.class);
            alarm=PendingIntent.getBroadcast(lab,45,new Intent(lab,ReplyAlarm.class),PendingIntent.FLAG_IMMUTABLE);
            db.beginTransaction();
            try{
                if(db.getVersion()<45){
                    db.execSQL("ALTER TABLE msgs ADD COLUMN seen_at INTEGER DEFAULT 0");
                    for(String col:new String[]{"sent","opened","due","seen"})
                        db.execSQL("ALTER TABLE ai_turns ADD COLUMN "+col+" INTEGER DEFAULT 0");
                    db.execSQL("CREATE INDEX ai_pending ON ai_turns(ok,room)");
                    db.setVersion(45);
                }
                if(db.getVersion()<46){
                    db.execSQL("ALTER TABLE ai_turns ADD COLUMN kind INTEGER DEFAULT 0");
                    db.setVersion(46);
                }
                db.execSQL("UPDATE ai_turns SET ok=0,reply='生成が中断されました。もう一度送信してください。',due=? WHERE ok=2",new Object[]{System.currentTimeMillis()});
                db.setTransactionSuccessful();
            }finally{db.endTransaction();}
            lab.main.post(wake);
        }
        // Walk backwards over an outgoing burst. Older timestamps supply context
        // only, so the first of the sampled messages isn't always a new chat.
        static boolean opening(Cursor previous,long sent){
            while(previous.moveToNext()){
                long stamp=previous.getLong(1),gap=sent-stamp;
                if(gap<0)continue;
                if(!Rhythm.burst(previous.getInt(0)==1,gap))return gap>=Conversation.BREAK;
                sent=stamp;
            }
            return true;
        }
        static boolean aiOpening(SQLiteDatabase db,String key,long sent){
            // Only a delivered answer counts as an incoming event. A pending
            // reply's due time, a cancelled starter or a read receipt does not.
            try(Cursor c=db.rawQuery("SELECT ok<>1,CASE WHEN ok=1 THEN MAX(sent,due) ELSE sent END "
                +"FROM ai_turns WHERE room=? AND (kind=0 OR ok=1) ORDER BY seq DESC",new String[]{key})){
                return opening(c,sent);
            }
        }
        Rhythm rhythm(String key){return rhythm(db,key,lab.window());}
        static Rhythm rhythm(SQLiteDatabase db,String key,int window){
            Rhythm r=new Rhythm();
            String source=" FROM msgs m LEFT JOIN line_clock t ON t.room=m.room AND t.mid=m.mid WHERE m.room=?";
            String clock="COALESCE(t.original,m.stamp)";
            String sql="SELECT * FROM (SELECT m.rowid AS seq,m.mine,m.stamp,m.seen_at,length(m.body),"
                +clock+source+" ORDER BY m.rowid DESC LIMIT "+window+") ORDER BY seq";
            try(Cursor c=db.rawQuery(sql,new String[]{key})){
                while(c.moveToNext()){
                    boolean mine=c.getInt(1)==1;
                    if(c.isFirst()&&mine&&c.getCount()==window){
                        try(Cursor prior=db.rawQuery("SELECT m.mine,"+clock+source+" AND m.rowid<? ORDER BY m.rowid DESC",
                                new String[]{key,c.getString(0)})){
                            r.firstOpening=opening(prior,c.getLong(5));
                        }
                    }
                    r.observe(mine,c.getLong(2),c.getLong(3),c.getInt(4),c.getLong(5));
                }
            }
            return r;
        }
        long enqueue(String key,String q,long sent,long read,long due){
            ContentValues v=new ContentValues();v.put("room",key);v.put("q",q);v.put("sent",sent);v.put("reply","");v.put("ok",2);
            v.put("opened",read);v.put("due",due);version++;
            return db.insertOrThrow("ai_turns",null,v);
        }
        Conversation flow(String key){
            int window=lab.window();Conversation f=new Conversation();
            try(Cursor c=db.rawQuery("SELECT mine,body,stamp FROM (SELECT rowid AS seq,mine,body,stamp FROM msgs WHERE room=? ORDER BY rowid DESC LIMIT "+window+") ORDER BY seq",new String[]{key})){
                while(c.moveToNext())f.observe(c.getInt(0)==1,c.getString(1),c.getLong(2));
            }
            return f;
        }
        void extra(String room,String body,long due,int kind){
            db.execSQL("INSERT INTO ai_turns(room,q,reply,ok,sent,opened,due,seen,kind) VALUES(?,'',?,3,?,0,?,1,?)",new Object[]{room,body,due,due,kind});
        }
        void expediteReplies(long now){
            // Keep scheduled conversation starters (kind 1) independent of user replies.
            // A follow-up bubble (kind 2) uses its release time as its sent time too.
            db.execSQL("UPDATE ai_turns SET opened=MIN(opened,?),due=MIN(due,?),"+
                "sent=CASE WHEN kind=2 THEN MIN(sent,?) ELSE sent END "+
                "WHERE (kind=0 AND ok IN (2,3,4)) OR (kind=2 AND ok=3)",new Object[]{now,now,now});
            tick();
        }
        void finish(Mirror.Job job,boolean ok){
            long now=System.currentTimeMillis();
            if(ok){
                String body=job.silent?"":lab.text.trim();
                long[] times={job.readAt,job.instant?now:Math.max(now,job.dueAt)};
                db.beginTransaction();
                try{
                    if(job.silent){
                        db.execSQL("UPDATE ai_turns SET ok=4,opened=? WHERE seq=? AND ok=2",new Object[]{times[0],job.seq});
                    }else{
                        List<String> parts=Conversation.split(body,job.count);
                        db.execSQL("UPDATE ai_turns SET ok=3,reply=?,opened=?,due=? WHERE seq=? AND ok=2",new Object[]{parts.get(0),times[0],times[1],job.seq});
                        long when=times[1];
                        for(int i=1;i<parts.size();i++){
                            if(!job.instant)when+=job.style.bubbleDelay(parts.get(i));
                            extra(job.key,parts.get(i),when,2);
                        }
                    }
                    db.execSQL("UPDATE ai_turns SET opened=MIN(opened,?) WHERE room=? AND ok=4",new Object[]{times[0],job.key});
                    db.setTransactionSuccessful();
                }finally{db.endTransaction();}
            }else{
                db.execSQL("UPDATE ai_turns SET ok=0,reply=?,due=? WHERE seq=? AND ok=2",new Object[]{lab.status,now,job.seq});version++;
            }
            tick();
        }

        // kind 3 is a single check-in. Zero means the last normal bubble hasn't arrived yet.
        void reserve(Mirror.Job job,String body){
            long due;
            // A slow or background-paused selection must not restart an already running wait.
            try(Cursor c=db.rawQuery("SELECT ok,due,kind,(SELECT MAX(seq) FROM ai_turns WHERE room=? AND kind=0) "+
                    "FROM ai_turns WHERE room=? ORDER BY seq DESC LIMIT 1",new String[]{job.key,job.key})){
                if(!c.moveToFirst()||c.getLong(3)!=job.seq||(c.getInt(2)!=0&&c.getInt(2)!=2))return;
                if(c.getInt(0)==1)due=Math.max(job.sent,c.getLong(1))+FollowUp.WAIT;
                else if(c.getInt(0)==3)due=0;
                else return;
            }
            extra(job.key,body,due,3);
            tick();
        }
        long arm(String room,long id,long now){
            try(Cursor c=db.rawQuery("SELECT 1 FROM ai_turns WHERE room=? AND kind IN (0,2) AND ok=3 LIMIT 1",new String[]{room})){
                if(c.moveToFirst())return 0;
            }
            long due=now+FollowUp.WAIT;
            db.execSQL("UPDATE ai_turns SET due=?,sent=? WHERE seq=?",new Object[]{due,due,id});
            return due;
        }

        void tick(){
            long now=System.currentTimeMillis(),next=Long.MAX_VALUE;
            Map<String,StringJoiner> delivered=new LinkedHashMap<>();
            boolean changed=false;
            try(Cursor c=db.rawQuery("SELECT seq,room,opened,due,seen,ok,kind,reply FROM ai_turns WHERE ok IN (3,4) OR (ok=2 AND seen=0 AND opened>0) ORDER BY seq",null)){
                while(c.moveToNext()){
                    long id=c.getLong(0),read=c.getLong(2),reply=c.getLong(3);
                    String room=c.getString(1);
                    if(c.getInt(6)==3){
                        if(!app.mirror.automatic(room)||reply>0&&now-reply>FollowUp.GRACE||superseded(room,id)){
                            db.delete("ai_turns","seq=?",new String[]{""+id});
                            continue;
                        }
                        if(reply==0){
                            reply=arm(room,id,now);
                            if(reply==0)continue;
                        }
                    }
                    if(now<read&&c.getInt(4)==0){next=Math.min(next,read);continue;}
                    if(c.getInt(5)==2){
                        db.execSQL("UPDATE ai_turns SET seen=1 WHERE seq=? AND ok=2",new Object[]{id});
                        changed=true;
                    }else if(c.getInt(5)==4){
                        db.execSQL("UPDATE ai_turns SET ok=5,seen=1 WHERE seq=?",new Object[]{id});
                        changed=true;
                    }else if(now>=reply){
                        db.execSQL("UPDATE ai_turns SET ok=1,seen=1 WHERE seq=?",new Object[]{id});
                        delivered.computeIfAbsent(room,k->new StringJoiner("\n")).add(c.getString(7));changed=true;
                    }else{
                        if(c.getInt(4)==0){
                            db.execSQL("UPDATE ai_turns SET seen=1 WHERE seq=?",new Object[]{id});changed=true;
                        }
                        next=Math.min(next,reply);
                    }
                }
            }
            lab.main.removeCallbacks(wake);
            if(next!=Long.MAX_VALUE)lab.main.postDelayed(wake,Math.max(1,next-now));
            if(scheduled!=next){
                scheduled=next;
                if(next==Long.MAX_VALUE)alarms.cancel(alarm);
                else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next,alarm);
            }
            if(changed){version++;app.publish();}
            delivered.forEach((room,lines)->app.notifyMessage(room,true,lines.toString()));
        }
        boolean superseded(String room,long id){
            try(Cursor c=db.rawQuery("SELECT 1 FROM ai_turns WHERE room=? AND seq>? LIMIT 1",new String[]{room,""+id})){
                return c.moveToFirst();
            }
        }
    }
}
