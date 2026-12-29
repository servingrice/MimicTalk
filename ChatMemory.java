package jp.local.probe;

import android.database.Cursor;
import android.database.sqlite.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.*;

/** Local, room-scoped, replaceable data. No AI output is a training sample. */
final class ChatMemory {
    final SQLiteDatabase db;
    ChatMemory(SQLiteDatabase db){
        this.db=db;
        db.execSQL("CREATE TABLE IF NOT EXISTS line_clock(room TEXT,mid TEXT,original INTEGER,PRIMARY KEY(room,mid))");
        db.execSQL("CREATE TABLE IF NOT EXISTS voice_profile(room TEXT PRIMARY KEY,signature TEXT,guide TEXT,samples INTEGER,entries INTEGER)");
        db.execSQL("CREATE TABLE IF NOT EXISTS voice_pairs(room TEXT,ord INTEGER,trigger_text TEXT,reply TEXT,vec BLOB,PRIMARY KEY(room,ord))");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS forget_voice AFTER DELETE ON rooms BEGIN "
            +"DELETE FROM voice_profile WHERE room=OLD.id; DELETE FROM voice_pairs WHERE room=OLD.id; "
            +"DELETE FROM line_clock WHERE room=OLD.id; END");
    }
    static String encoderKey(String uri){return "qwen3-emb-v1/"+uri+"|";}
    String revision(String room){
        try(Cursor c=db.rawQuery("SELECT count(*),max(rowid),(SELECT count(*) FROM line_clock WHERE room=?) FROM msgs WHERE room=?",new String[]{room,room})){
            c.moveToFirst();return c.getLong(0)+"/"+c.getLong(1)+"/"+c.getLong(2);
        }
    }
    Persona read(String room,String name,BooleanSupplier cancelled){
        Persona p=new Persona(name);
        p.source=revision(room);
        String sql="SELECT mine,body,ts FROM (SELECT m.rowid AS seq,m.mine,m.body,COALESCE(t.original,m.stamp) AS ts "
            +"FROM msgs m LEFT JOIN line_clock t ON t.room=m.room AND t.mid=m.mid "
            +"WHERE m.room=? ORDER BY m.rowid DESC LIMIT "+Persona.WINDOW+") ORDER BY seq";
        try(Cursor c=db.rawQuery(sql,new String[]{room})){
            while(c.moveToNext()){
                if(cancelled.getAsBoolean())return null;
                p.observe(c.getInt(0)!=0,c.getString(1),c.getLong(2));
            }
        }
        try(Cursor c=db.rawQuery("SELECT signature,guide,samples,entries,(SELECT count(*) FROM voice_pairs WHERE room=?) FROM voice_profile WHERE room=?",new String[]{room,room})){
            if(c.moveToFirst()&&c.getInt(3)==c.getInt(4)){
                p.signature=c.getString(0);p.manual=c.getString(1);p.samples=c.getInt(2);
            }
        }
        return p;
    }
    // Only the inference worker calls native code, never the DB transaction or UI thread.
    static float[] vector(Lab lab,String text){
        long ptr=lab.encoder();
        if(ptr==0)throw new IllegalStateException("encoder");
        float[] result=lab.embed(ptr,JapaneseReply.tail(Persona.clean(text),512).getBytes(StandardCharsets.UTF_8));
        if(result==null)throw new IllegalStateException("embedding");
        return result;
    }
    static final class Trained {
        final String guide;
        final int samples;
        Trained(String guide,int samples){this.guide=guide;this.samples=samples;}
    }
    Trained train(String room,String signature,Persona p,Lab lab,BooleanSupplier cancelled,Consumer<String> progress){
        List<Retrieval.Pair> pairs=p.corpus.pairs();
        List<String> rows=StyleGuide.samples(p,pairs);
        progress.accept("口調を分析中  "+rows.size()+"件");
        String guide=StyleGuide.create(p,rows,lab.format,prompt->{
            if(cancelled.getAsBoolean())throw new IllegalStateException("cancel");
            return lab.decode(prompt,StyleGuide.LIMIT,StyleGuide.TEMPERATURE,1f);
        });
        Map<String,byte[]> vectors=new HashMap<>();
        // A new message normally changes only the last few triggers.
        if(p.signature.startsWith(encoderKey(lab.embedding))){
            try(Cursor c=db.rawQuery("SELECT trigger_text,vec FROM voice_pairs WHERE room=?",new String[]{room})){
                while(c.moveToNext())vectors.put(c.getString(0),c.getBlob(1));
            }
        }
        int number=0;
        for(Retrieval.Pair pair:pairs){
            if(cancelled.getAsBoolean())return null;
            if(number%5==0)progress.accept("検索用データを作成中  "+number+" / "+pairs.size());
            vectors.computeIfAbsent(pair.trigger,s->Retrieval.serialize(vector(lab,s)));
            number++;
        }
        if(cancelled.getAsBoolean())return null;
        db.beginTransaction();
        try{
            if(cancelled.getAsBoolean()||!revision(room).equals(p.source))return null;
            db.delete("voice_pairs","room=?",new String[]{room});
            try(SQLiteStatement insert=db.compileStatement("INSERT INTO voice_pairs VALUES(?,?,?,?,?)")){
                for(int i=0;i<pairs.size();i++){
                    Retrieval.Pair pair=pairs.get(i);
                    insert.bindString(1,room);insert.bindLong(2,i);
                    insert.bindString(3,pair.trigger);insert.bindString(4,pair.reply);
                    insert.bindBlob(5,vectors.get(pair.trigger));insert.executeInsert();
                }
            }
            db.execSQL("INSERT OR REPLACE INTO voice_profile VALUES(?,?,?,?,?)",
                new Object[]{room,signature,guide,rows.size(),pairs.size()});
            db.setTransactionSuccessful();
            return new Trained(guide,rows.size());
        }finally{db.endTransaction();}
    }
    static JapaneseReply.Judge judge(Lab lab,float[] query){
        return text->Retrieval.cosine(query,Retrieval.serialize(vector(lab,text.replace("||"," "))));
    }
    List<Retrieval.Pair> search(String room,String signature,float[] query){
        Retrieval.Nearest best=new Retrieval.Nearest(query);
        try(Cursor c=db.rawQuery("SELECT v.trigger_text,v.reply,v.vec FROM voice_pairs v JOIN voice_profile p "
            +"ON p.room=v.room WHERE v.room=? AND p.signature=? ORDER BY v.ord DESC",new String[]{room,signature})){
            while(c.moveToNext())best.consider(c.getString(0),c.getString(1),c.getBlob(2));
        }
        return best.pairs;
    }
}
