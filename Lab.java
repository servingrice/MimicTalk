package jp.local.probe;
import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.database.Cursor;
import android.provider.OpenableColumns;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

public class Lab extends Application {
    static { System.loadLibrary("probe"); }
    native long load(int fd,boolean embedding);
    native float[] embed(long h,byte[] text);
    native int run(long h,byte[] text,int limit,boolean fresh,float temperature,float repeatPenalty);
    native void pauseCompute(boolean paused);
    ComputeLifecycle lifecycle;
    ComputePolicy costs;
    int maxWorkers;
    boolean instantReplies(){return prefs.getBoolean("instantReplies",false);}
    void setInstantReplies(boolean enabled){
        if(enabled==instantReplies())return;
        prefs.edit().putBoolean("instantReplies",enabled).apply();
        // Turning it off only affects new messages. Never delay an expedited reply again.
        if(enabled)MessengerApp.get(this).mirror.expediteReplies();
    }
    int window(){return ComputePolicy.window(prefs.getInt("sampleWindow",60));}
    void changeWindow(int value){
        int n=ComputePolicy.window(value);
        if(n==window())return;
        prefs.edit().putInt("sampleWindow",n).apply();
        MessengerApp app=MessengerApp.instance;
        if(app!=null)app.mirror.windowChanged();
    }
    native boolean healthy(long h);
    native void release(long h);
    native void stopRun(long h);
    native void resetRun(long h);
    native boolean isJP(long h); native boolean isGemma(long h); native int threads(long h);
    final ExecutorService worker=Executors.newSingleThreadExecutor();
    final Handler main=new Handler(Looper.getMainLooper());
    static final int IDLE=0,LOADING=1,PENDING=2,RUNNING=3;
    int state,revision;
    volatile long engine;
    private long searchEngine;
    private String searchURI="";
    volatile String embedding="";
    volatile boolean stop;
    ChatFormat format=ChatFormat.QWEN;
    String status="モデルを選択してください",meta="端末内で処理  /  外部通信なし",metrics="初回応答  —      生成速度  —";
    String model="",title="Mimic Talk",draft="";
    final ArrayList<String> chat=new ArrayList<>();
    final ArrayDeque<String> history=new ArrayDeque<>();
    Runnable observer;
    SharedPreferences prefs;
    final Map<String,String> library=new LinkedHashMap<>();
    @Override public void onCreate(){
        super.onCreate();prefs=getSharedPreferences("models",MODE_PRIVATE);
        embedding=prefs.getString("embedding","");
        for(Map.Entry<String,?> x:prefs.getAll().entrySet())if(x.getKey().startsWith("content://"))
            library.put(x.getKey(),(String)x.getValue());
        lifecycle=new ComputeLifecycle(this);
        InferService.channels(this);
    }
    String lastModel(){
        String uri=prefs.getString("last","");
        return library.containsKey(uri)?uri:"";
    }
    boolean restoring;
    boolean canRestore(){return restoring||state==IDLE&&!lastModel().isEmpty();}
    void restoreModel(){
        if(state!=IDLE||healthy(engine))return;
        String last=lastModel();
        if(!last.isEmpty())select(last,true);
    }
    Mirror.Job job;
    void publish(){
        if(observer!=null)observer.run();
        if(MessengerApp.instance!=null)MessengerApp.instance.publish();
    }
    final ArrayDeque<Mirror.Job> queue=new ArrayDeque<>();
    String previousStatus;
    boolean busy(String key){
        if(job!=null&&job.key.equals(key))return true;
        for(Mirror.Job j:queue)if(j.key.equals(key))return true;
        return false;
    }
    void simulate(Mirror.Job j){
        if(job!=null){queue.add(j);publish();return;}
        previousStatus=status;
        job=j;stop=false;state=PENDING;
        resetRun(engine);publish();
        try{startForegroundService(new Intent(this,InferService.class));}
        catch(RuntimeException ex){generate(null);}
    }
    void clear(){
        history.clear();chat.clear();draft="";revision++;
        metrics="初回応答  —      生成速度  —";
        if(engine!=0)status="準備完了";
        getSystemService(NotificationManager.class).cancel(42);
    }
    static String shortName(String name){
        String n=name.toLowerCase(Locale.ROOT);
        if(n.contains("qwen3-swallow-8b"))return "Qwen3-Swallow  8B";
        if(n.contains("gemma-4-e4b"))return "Gemma 4  E4B";
        if(n.equals("qwen3-0.6b-q4_0.gguf"))return "Qwen3  0.6B";
        if(n.equals("qwen3-1.7b-q4_0.gguf"))return "Qwen3  1.7B";
        if(n.equals("llm-jp-4-8b-instruct-q3_k_m.gguf"))return "LLM-jp-4  8B";
        return name.replaceFirst("(?i)\\.gguf$","");
    }
    static String mode(String name){
        String n=name.toLowerCase(Locale.ROOT);
        if(n.contains("0.6b"))return "最速";
        if(n.contains("1.7b"))return "バランス";
        if(n.contains("gemma-4")||n.contains("swallow"))return "大容量・高負荷";
        if(n.contains("llm-jp"))return "日本語・高負荷";
        return "追加モデル";
    }
    // These two methods run on the same worker that owns the chat context.
    void closeEncoder(){
        if(searchEngine!=0)release(searchEngine);
        searchEngine=0;searchURI="";
    }
    long encoder(){
        String uri=embedding;
        if(uri.isEmpty())return 0;
        if(!searchURI.equals(uri)){
            closeEncoder();
            try(ParcelFileDescriptor f=getContentResolver().openFileDescriptor(Uri.parse(uri),"r")){
                searchEngine=load(f.getFd(),true);
                if(searchEngine!=0)searchURI=uri;
            }catch(Exception ignored){return 0;}
        }
        return searchEngine;
    }
    // Called on the inference worker, once per actual llama.cpp batch.
    void restartDecode(){text="";count=0;first=lastPost=0;}
    int beforeBatch(int prompt,int generated){
        if(job==null||job.training||job.instant||costs==null)return maxWorkers;
        int expected=Math.max(3,job.expected-generated);
        ComputePolicy.Pace pace=costs.plan(job.deadline-SystemClock.elapsedRealtime(),prompt,expected,job.attempt);
        return pace.threads|(pace.rest<<8);
    }
    void batchDone(boolean prompt,int units,long elapsed,int workers){
        if(costs!=null)costs.observe(prompt,units,elapsed,workers);
    }
    // The serial worker owns the native handle while RUNNING. Retry only the
    // decode, never the send, database insert, read timer or whole training job.
    private boolean retried;
    private boolean cancelled(){return stop||job!=null&&job.cancelled;}
    int runChecked(byte[] input,int limit,boolean fresh,float temperature,float penalty){
        if(cancelled())return 2;
        int rc=healthy(engine)?run(engine,input,limit,fresh,temperature,penalty):-2;
        if(retried||cancelled()||model.isEmpty()||!(rc==-2||rc==0&&count==0))return rc;
        retried=true;
        try(ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(Uri.parse(model),"r")){
            if(fd==null||cancelled())return rc;
            long old=engine;engine=0;
            closeEncoder();
            release(old);
            restartDecode();
            engine=load(fd.getFd(),false);
            if(cancelled())return 2;
            if(!healthy(engine))return -2;
            maxWorkers=threads(engine);
            costs=new ComputePolicy(fd.getStatSize(),maxWorkers);
            return run(engine,input,limit,true,temperature,penalty);
        }catch(Exception failed){return -2;}
    }
    JapaneseReply.Result decode(String prompt,int limit,float temperature,float penalty){
        text="";count=0;
        int code=runChecked(prompt.getBytes(StandardCharsets.UTF_8),limit,false,temperature,penalty);
        return new JapaneseReply.Result(code,text,count);
    }
    String register(Uri u,boolean searchOnly){
        try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c==null||!c.moveToFirst())return null;
            String n=c.getString(0);
            if(n==null||!n.toLowerCase(Locale.ROOT).endsWith(".gguf"))return null;
            boolean search=n.toLowerCase(Locale.ROOT).contains("qwen3-embedding");
            if(searchOnly&&!search)return null;
            getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if(search){
                library.remove(u.toString());
                prefs.edit().remove(u.toString()).apply();
                String old=embedding;
                embedding=u.toString();
                prefs.edit().putString("embedding",embedding).apply();
                if(!old.isEmpty()&&!old.equals(embedding))forget(old);
                worker.execute(this::closeEncoder);
                if(MessengerApp.instance!=null)MessengerApp.instance.mirror.modelChanged();
                return embedding;
            }
            library.put(u.toString(),n);
            prefs.edit().putString(u.toString(),n).apply();
            return u.toString();
        }catch(Exception ignored){return null;}
    }
    void forget(String key){
        if(key.equals(embedding)){
            embedding="";prefs.edit().remove("embedding").apply();
            worker.execute(this::closeEncoder);
            if(MessengerApp.instance!=null)MessengerApp.instance.mirror.modelChanged();
        }
        if(key.equals(lastModel()))prefs.edit().remove("last").apply();
        library.remove(key);prefs.edit().remove(key).apply();
        try{getContentResolver().releasePersistableUriPermission(Uri.parse(key),Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(Exception ignored){}
    }
    void select(String uri){select(uri,false);}
    private void select(String uri,boolean automatic){
        if(state!=IDLE)return;
        long old=engine;engine=0;model="";restoring=automatic;
        if(!automatic){
            prefs.edit().remove("last").apply();
            clear();
        }
        state=LOADING;
        String name=library.get(uri);title=uri.isEmpty()?"Mimic Talk":shortName(name);
        status=uri.isEmpty()?"解放中…":automatic?"モデルを復元中…":"読み込み中…";
        meta=uri.isEmpty()?"端末内で処理  /  外部通信なし":name;publish();
        worker.execute(()->{
            closeEncoder();
            release(old);
            long time=SystemClock.elapsedRealtime();long h=0,size=0;
            if(!uri.isEmpty()){
                try(ParcelFileDescriptor f=getContentResolver().openFileDescriptor(Uri.parse(uri),"r")){
                    size=f.getStatSize();h=load(f.getFd(),false);
                }catch(Exception ignored){}
            }
            long got=h,bytes=size;
            main.post(()->{
                state=IDLE;engine=got;restoring=false;revision++;
                if(got!=0){
                    maxWorkers=threads(got);costs=new ComputePolicy(bytes,maxWorkers);
                    model=uri;format=isGemma(got)?ChatFormat.GEMMA:isJP(got)?ChatFormat.LLM_JP:ChatFormat.QWEN;status="準備完了";
                    prefs.edit().putString("last",uri).apply();
                    meta=String.format(Locale.US,"%.2f GB    /    読込 %.2f 秒    /    CPU × %d",bytes/1e9,(SystemClock.elapsedRealtime()-time)/1000.0,threads(got));
                }else if(!uri.isEmpty()){
                    status="読み込み失敗";
                    meta="Qwen3 / Qwen3-Swallow / Gemma 4 / LLM-jp-4 の対応GGUFを再選択";
                    if(automatic)status="復元できません。GGUFを再選択してください";
                }else{status="モデルを解放しました";prefs.edit().remove("last").apply();}
                if(MessengerApp.instance!=null)MessengerApp.instance.mirror.modelChanged();
                publish();
            });
        });
    }
    String turn;
    boolean fresh,benchmark;
    void begin(String msg,boolean standard){
        if(state!=IDLE||engine==0||msg.isEmpty())return;
        benchmark=standard;
        if(standard)clear();
        turn=format.question(msg);
        fresh=history.isEmpty();draft="";stop=false;
        state=PENDING;status="生成を開始…";metrics="最初のトークンを待っています";
        chat.add(msg);chat.add("…");revision++;
        getSystemService(NotificationManager.class).cancel(42);
        resetRun(engine);publish();
        try{startForegroundService(new Intent(this,InferService.class));}
        catch(RuntimeException ex){generate(null);}
    }
    void cancel(){
        if(state==RUNNING||state==PENDING){stop=true;stopRun(engine);status="停止中…";publish();}
    }
    long beginNanos,first,lastPost;
    int count;
    String text;
    void emit(byte[] bytes,int n){
        long now=System.nanoTime();if(n==1)first=now;
        count=n;last=now;
        text=new String(bytes,StandardCharsets.UTF_8);
        if(job!=null)return;
        if(n!=1 && now-lastPost<55000000L)return;
        push(now);
    }
    long last;
    void push(long now){
        lastPost=now;
        String current=text.endsWith("\uFFFD")?text.substring(0,text.length()-1):text;
        String speed=count<2?"—":String.format(Locale.US,"%.2f",(count-1)*1e9/(now-first));
        String result=String.format(Locale.US,"初回 %.2f 秒   /   %s tok/s   /   %d tok",(first-beginNanos)/1e9,speed,count);
        main.post(()->{
            if(job!=null)return;
            metrics=result;
            if(!current.trim().isEmpty())chat.set(chat.size()-1,current.trim());
            publish();
        });
    }
    void generate(InferService service){
        if(state!=PENDING)return;
        state=RUNNING;if(job==null)status=service==null?"画面内で生成中":"生成中";publish();
        ArrayDeque<String> prev=new ArrayDeque<>(history);
        worker.execute(()->{
            retried=false;count=0;text="";lastPost=first=0;beginNanos=System.nanoTime();
            int rc;
            if(job!=null){try{rc=job.infer();}catch(RuntimeException e){rc=-2;}}else do{
                String prompt=(format==ChatFormat.LLM_JP?"":format.system("自然な日本語で短く答えて。返信文だけを書いて。"))+String.join("",prev)+turn;
                rc=runChecked(prompt.getBytes(StandardCharsets.UTF_8),64,fresh,
                    benchmark?0f:JapaneseReply.TEMPERATURE,benchmark?1f:JapaneseReply.REPEAT_PENALTY);
                if(rc!=-1||prev.isEmpty())break;
                prev.removeFirst();
            }while(true);
            if(count>0&&job==null)push(last);
            int code=rc;
            main.post(()->{
                boolean success=(code==0||code==1)&&((job!=null&&job.training)||count>0&&!text.trim().isEmpty())&&!stop;
                if(stop||code==2)status="停止しました";
                else if(code==-1)status="入力が長すぎます";
                else if(code==JapaneseReply.INVALID)status="自然な日本語の返信を作れませんでした。質問を言い換えるか、別のモデルを試してください。";
                else if(code<0)status=engine==0?"復元できません。設定でGGUFを再選択してください":"推論エラー";
                else if(!success)status="出力なし";
                else status=code==1?"生成完了  ·  64トークン上限":"生成完了";
                if(count==0&&job==null)metrics="計測値なし";
                if(job!=null)job.finish(success);else if(text.trim().isEmpty())chat.set(chat.size()-1,status);
                if(success&&job==null){
                    history.clear();history.addAll(prev);
                    history.add(turn+text+format.end());
                }
                if(job!=null){
                    if(engine!=0)status=previousStatus;
                    if(!queue.isEmpty()){
                        job=queue.remove();state=PENDING;stop=false;resetRun(engine);publish();generate(service);return;
                    }
                }
                if(service!=null)service.complete(success,stop||code==2);
                job=null;state=IDLE;publish();
            });
        });
    }
}
