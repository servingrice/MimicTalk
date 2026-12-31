package jp.local.probe;
import android.database.Cursor;
import java.util.*;
import java.util.concurrent.*;

final class Mirror {
    final MessengerApp app;
    final Lab lab;
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    volatile int generation;
    Persona profile;
    final ChatMemory memory;
    final ReplyAlarm.Timer timer;
    Mirror(MessengerApp a){
        app=a;lab=(Lab)a.ctx;
        a.db.execSQL("CREATE TABLE IF NOT EXISTS ai_turns(seq INTEGER PRIMARY KEY,room TEXT,q TEXT,reply TEXT,ok INTEGER)");
        a.db.execSQL("CREATE INDEX IF NOT EXISTS ai_room ON ai_turns(room,seq)");
        timer=new ReplyAlarm.Timer(a);
        memory=new ChatMemory(a.db);
    }
    void learn(){
        String key=app.id,name=app.peer,user=app.imported()?"":app.name();
        int token=++generation,window=lab.window();
        profile=null;
        worker.execute(()->{
            if(token!=generation)return;
            Persona p=memory.read(key,name,user,window,()->token!=generation);
            lab.main.post(()->{
                if(token!=generation||p==null)return;
                if(!p.signature.startsWith(guideKey(p))){p.manual="";p.samples=0;}
                profile=p;app.publish();
            });
        });
    }
    void windowChanged(){
        lab.queue.removeIf(j->j.training||j.starter);
        if(lab.job!=null&&(lab.job.training||lab.job.starter))lab.job.cancel();
        app.db.delete("ai_turns","kind IN (1,3) AND ok=3",null);
        if(!app.id.isEmpty())learn();
        timer.version++;timer.tick();app.publish();
    }
    String guideKey(Persona p){return ChatMemory.encoderKey(lab.embedding)+"guide7|"+p.window+"|";}
    String signature(Persona p){
        return guideKey(p)+lab.model+"|"+p.source+"|"+p.name;
    }
    boolean ready(Persona p){
        return p!=null&&p.window==lab.window()&&lab.engine!=0&&!lab.embedding.isEmpty()&&!p.manual.isEmpty()&&signature(p).equals(p.signature);
    }
    void modelChanged(){
        if(profile!=null)profile.failure="";
        app.publish();
    }
    void train(String key,Persona p){
        if(p!=profile||!key.equals(app.id)||p==null||p.n==0||lab.engine==0||lab.embedding.isEmpty()
            ||lab.state!=Lab.IDLE||ready(p)||!p.failure.isEmpty())return;
        p.manual="";p.progress="学習の準備中";
        lab.simulate(new Job(key,p));
    }
    void erase(){
        cancelStarter(app.id);
        app.db.delete("ai_turns","room=?",new String[]{app.id});
        app.nm.cancel(43);app.nm.cancel(app.id,45);timer.version++;timer.tick();
    }
    boolean automatic(String key){return app.pref.getBoolean("starter-"+key,true);}
    void toggle(){toggle(app.id);}
    void toggle(String key){
        app.pref.edit().putBoolean("starter-"+key,!automatic(key)).apply();
        if(!automatic(key))cancelStarter(key);else if(key.equals(app.id))prepare(key,profile);
        timer.tick();app.publish();
    }
    void cancelStarter(String key){
        app.db.delete("ai_turns","room=? AND kind IN (1,3) AND ok=3",new String[]{key});
        lab.queue.removeIf(j->j.key.equals(key)&&j.starter);
        if(lab.job!=null&&lab.job.key.equals(key)&&lab.job.starter)lab.job.cancel();
    }
    void prepare(String key,Persona p){
        if(!ready(p)||!automatic(key)||p==null||p.n==0||lab.engine==0||lab.state!=Lab.IDLE&&lab.job==null)return;
        if(lab.job!=null&&lab.job.starter&&!lab.job.cancelled&&lab.job.key.equals(key))return;
        for(Job j:lab.queue)if(j.key.equals(key))return;
        long last=System.currentTimeMillis();
        try(Cursor c=app.db.rawQuery("SELECT kind,ok,due,opened FROM ai_turns WHERE room=? ORDER BY seq DESC LIMIT 1",new String[]{key})){
            if(c.moveToFirst()){
                if(c.getInt(0)==1||c.getInt(0)==3||c.getInt(1)==2||c.getInt(1)==0)return;
                last=Math.max(last,Math.max(c.getLong(2),c.getLong(3)));
            }
        }
        Conversation flow=timer.flow(key);
        lab.simulate(new Job(key,p,flow.nextStart(last,new Random())));
    }
    void expediteReplies(){
        long now=System.currentTimeMillis();
        if(lab.job!=null)lab.job.expedite(now);
        for(Job j:lab.queue)j.expedite(now);
        timer.expediteReplies(now);
    }
    void send(String q){
        String key=app.id;
        cancelStarter(key);
        lab.queue.removeIf(j->j.key.equals(key));
        if(lab.job!=null&&lab.job.key.equals(key))lab.job.cancel();
        Job j=new Job(q);
        if(j.silent){
            timer.finish(j,true);prepare(key,j.style);app.publish();
        }else lab.simulate(j);
    }
    final class Job {
        final String key,input;
        final Persona style;
        final long sent,seq;
        final boolean starter,silent,training;
        final int revision=generation;
        ChatMemory.Trained trained;
        String trainKey;
        volatile int found=-1;
        Job(String key,Persona p){
            this.key=key;style=p;trainKey=signature(p);input="";training=true;starter=silent=false;
            sent=seq=-1;count=0;
        }
        boolean outdated(){return cancelled||generation!=revision;}
        void progress(String message){
            lab.main.post(()->{if(!outdated()&&lab.job==this){style.progress=message;app.publish();}});
        }
        volatile boolean instant;
        void expedite(long now){
            if(starter||training||cancelled)return;
            readAt=Math.min(readAt,now);
            instant=true;
        }
        // Like a starter, a follow-up is optional, cancellable and unaffected by instant replies.
        FollowUp follow;
        String previousAnswer;
        Job(Job original,String answer,FollowUp plan){
            key=original.key;style=original.style;input=original.input;seq=original.seq;
            sent=System.currentTimeMillis();training=silent=false;starter=true;count=1;
            previousAnswer=answer;follow=plan;budget(sent+FollowUp.WAIT);
        }
        boolean opening;
        long readAt,dueAt,deadline;
        int expected,attempt;
        void budget(long due){
            dueAt=due;
            deadline=android.os.SystemClock.elapsedRealtime()+Math.max(0,due-System.currentTimeMillis());
        }
        int count;
        volatile boolean cancelled;
        void cancel(){cancelled=true;if(lab.state==Lab.RUNNING)lab.stopRun(lab.engine);}
        Job(String key,Persona p,long when){
            this.key=key;style=p;training=false;sent=when;seq=-1;starter=true;silent=false;count=1;budget(when);
            Calendar cal=Calendar.getInstance();cal.setTimeInMillis(when);
            int h=cal.get(Calendar.HOUR_OF_DAY);
            String period=h<5?"深夜":h<11?"朝":h<17?"昼":h<20?"夕方":"夜";
            input="しばらく会話が空いた"+period+"に、あなたから新しい話題で自然に声をかけて。短い一言だけ。前の返事の続きや催促、実際に起きた出来事や予定の断定、相手の個人情報は避けて。";
        }
        Job(String q){
            key=app.id;style=profile;training=false;sent=System.currentTimeMillis();starter=false;
            instant=lab.instantReplies();
            Conversation flow=instant?null:timer.flow(key);
            long collectUntil=instant?sent:sent+flow.collect();
            StringBuilder combined=new StringBuilder(q);
            int depth=0;
            app.db.beginTransaction();
            try{
                app.db.delete("ai_turns","room=? AND kind=2 AND ok=3",new String[]{key});
                try(Cursor c=app.db.rawQuery("SELECT seq,q,sent,ok FROM ai_turns WHERE room=? ORDER BY seq DESC LIMIT 12",new String[]{key})){
                    boolean chain=true;
                    while(c.moveToNext()){
                        long age=sent-c.getLong(2);
                        if(age>=Conversation.BREAK||age<0)break;
                        depth++;
                        int state=c.getInt(3);
                        if(chain&&(state==2||state==3||age<=Conversation.BURST&&(state==4||state==5))){
                            if(combined.length()<1100)combined.insert(0,c.getString(1)+"||");
                        }else chain=false;
                    }
                }
                app.db.execSQL("UPDATE ai_turns SET ok=4,reply='',opened=CASE WHEN opened=0 THEN ? ELSE MIN(opened,?) END,due=0 WHERE room=? AND kind=0 AND ok IN (2,3)",
                    new Object[]{collectUntil,collectUntil,key});
                if(instant){
                    readAt=sent;budget(sent);
                }else{
                    opening=ReplyAlarm.Timer.aiOpening(app.db,key,sent);
                    long[] plan=timer.rhythm(key).plan(sent,sent,combined.length(),style.average(),0,0,opening,new Random());
                    readAt=plan[0];budget(Math.max(collectUntil,plan[1]));
                }
                seq=timer.enqueue(key,q,sent,readAt,dueAt);
                app.db.setTransactionSuccessful();
            }finally{app.db.endTransaction();}
            input=combined.toString();timer.tick();
            Random random=new Random();
            int kind=Conversation.kind(input);
            silent=!instant&&(kind==1||kind==2)&&random.nextDouble()<flow.stopChance(q,depth);
        }
        Dialect.Choice dialect;
        int nextCount(List<Retrieval.Pair> examples){
            int replies=0,bursts=0,marked=0,seen=0;
            boolean extra=false;
            try(Cursor c=app.db.rawQuery("SELECT kind,reply FROM ai_turns WHERE room=? AND ok=1 ORDER BY seq DESC LIMIT "+(style.window*3),new String[]{key})){
                while(c.moveToNext()&&replies<style.window){
                    int kind=c.getInt(0);
                    if(seen<style.window){
                        seen++;
                        if(!Dialect.words(c.getString(1)).isEmpty())marked++;
                    }
                    if(kind==2){extra=true;continue;}
                    if(kind==0){replies++;if(extra)bursts++;}
                    extra=false;
                }
            }
            dialect=style.dialect.choose(style,input,examples,seen,marked);
            return style.bubbles(input,examples,replies,bursts);
        }
        int infer(){
            if(cancelled)return 2;
            if(training){
                trained=memory.train(key,trainKey,style,lab,this::outdated,this::progress);
                return trained==null?2:0;
            }
            if(follow!=null){
                expected=2;attempt=1;
                JapaneseReply.Result choice=lab.decode(follow.prompt(lab.format,input,previousAnswer),4,.1f,JapaneseReply.REPEAT_PENALTY);
                lab.text=follow.select(choice.text);
                return cancelled?2:choice.code;
            }
            LinkedList<String[]> history=new LinkedList<>();
            try(Cursor c=app.db.rawQuery("SELECT q,reply,ok,kind,sent FROM ai_turns WHERE room=? AND ok IN (1,4,5) ORDER BY seq DESC LIMIT 12",new String[]{key})){
                String q="",answer="";
                boolean includeParent=false;
                while(c.moveToNext()){
                    // A recent check-in belongs with its original question even across a session break.
                    if(!includeParent&&c.getLong(4)<sent-Conversation.BREAK)break;
                    if(c.getInt(3)==3)includeParent=true;
                    if(c.getInt(3)==0)includeParent=false;
                    if(c.getInt(2)==1){
                        if(!q.isEmpty())history.addFirst(new String[]{q,answer});
                        if(history.size()>=4){q="";break;}
                        answer=c.getString(1)+(q.isEmpty()&&!answer.isEmpty()?"||"+answer:"");
                        q=c.getInt(3)==1?"（会話の始まり）":c.getString(0);
                    }else if(!q.isEmpty()&&q.length()<800)q=c.getString(0)+"\n"+q;
                }
                if(!answer.isEmpty()&&history.size()<4)history.addFirst(new String[]{q,answer});
            }
            float[] query=starter?null:ChatMemory.vector(lab,input);
            List<Retrieval.Pair> examples=starter?Collections.emptyList():memory.search(key,style.signature,query);
            found=examples.size();
            if(starter)dialect=new Dialect.Choice("",style.dialect.useStandard(style.n));
            else count=nextCount(examples);
            expected=Math.min(style.tokenBudget(count),Math.max(8,(style.average()+6)*count));
            JapaneseReply.Result best=JapaneseReply.generate(style,input,lab.format,starter,history,examples,count,
                starter?null:ChatMemory.judge(lab,query),dialect,prompt->{
                if(cancelled)return new JapaneseReply.Result(2,"",0);
                attempt++;
                return lab.decode(prompt,style.tokenBudget(count),JapaneseReply.TEMPERATURE,JapaneseReply.REPEAT_PENALTY);
            });
            lab.text=best.text;lab.count=best.tokens;
            return cancelled?2:best.code;
        }
        void finish(boolean ok){
            if(cancelled)return;
            if(training){
                if(outdated())return;
                style.progress="";
                if(ok&&trained!=null){
                    style.signature=trainKey;style.manual=trained.guide;style.samples=trained.samples;
                }else style.failure="学習できませんでした。モデルを確認して再試行してください。";
                return;
            }
            if(!starter)style.hits=found;
            if(follow!=null){
                if(ok&&automatic(key)&&!lab.text.isEmpty())timer.reserve(this,lab.text);
            }else if(starter){
                if(ok&&automatic(key)){
                    long when=sent;
                    List<String> parts=Conversation.split(lab.text.trim(),1);
                    for(int i=0;i<parts.size();i++){
                        if(i>0)when+=style.bubbleDelay(parts.get(i));
                        timer.extra(key,parts.get(i),when,1);
                    }
                    timer.tick();
                }
            }else{
                String answer=lab.text.trim();
                timer.finish(this,ok);
                if(ok&&!cancelled&&automatic(key)&&style.window==lab.window()){
                    FollowUp plan=silent?null:FollowUp.plan(input,answer,style.pct(style.polite)>=70);
                    if(plan!=null)lab.simulate(new Job(this,answer,plan));
                    else prepare(key,style);
                }
            }
        }
    }
}
