package jp.local.probe;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;

/** A detached snapshot. Only fresh messages can enter a transport queue. */
final class LineContinuation {
    static final int ARCHIVE=-1;
    static final String PREFIX="line-copy-";
    static void init(SQLiteDatabase db){
        db.execSQL("CREATE TABLE IF NOT EXISTS line_branches(room TEXT PRIMARY KEY,source TEXT,peer TEXT)");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS forget_branch AFTER DELETE ON rooms BEGIN DELETE FROM line_branches WHERE room=OLD.id; END");
        db.execSQL("CREATE TRIGGER IF NOT EXISTS protect_archive BEFORE UPDATE ON msgs "+
            "WHEN OLD.delivered=-1 BEGIN SELECT RAISE(IGNORE); END");
    }
    static boolean has(SQLiteDatabase db,String id){
        try(Cursor c=db.rawQuery("SELECT 1 FROM line_branches WHERE room=?",new String[]{id})){return c.moveToFirst();}
    }
    static String create(MessengerApp app,String source,String invite)throws Exception {
        SQLiteDatabase db=app.db;
        if(!source.startsWith("line-"))throw new IllegalArgumentException();
        db.beginTransaction();
        try{
            String peer;
            try(Cursor c=db.rawQuery("SELECT name FROM rooms WHERE id=? AND code='LINE'",new String[]{source})){
                if(!c.moveToFirst())throw new IllegalArgumentException();
                peer=c.getString(0);
            }
            String key;
            if(invite==null){
                key=PREFIX+UUID.randomUUID();
                db.execSQL("INSERT INTO rooms(id,code,owner,name,stamp) VALUES(?,'LINE',0,?,?)",
                    new Object[]{key,peer,System.currentTimeMillis()});
            }else{
                try(Cursor c=db.rawQuery("SELECT 1 FROM rooms WHERE code=? OR id=?",new String[]{invite,Wire.room(invite)})){
                    if(c.moveToFirst())throw new IllegalArgumentException();
                }
                key=app.add(invite,true);
                db.execSQL("UPDATE rooms SET name=? WHERE id=?",new Object[]{peer,key});
            }
            Object[] args={key,source};
            db.execSQL("INSERT INTO line_branches VALUES(?,?,?)",new Object[]{key,source,peer});
            db.execSQL("INSERT INTO msgs(room,mid,mine,body,stamp,delivered,seen_at) "+
                "SELECT ?,mid,mine,body,stamp,-1,seen_at FROM msgs WHERE room=? ORDER BY rowid",args);
            db.execSQL("INSERT INTO line_clock SELECT ?,mid,original FROM line_clock WHERE room=?",args);
            db.execSQL("INSERT INTO voice_names SELECT ?,display,nicks,first_term,second_term FROM voice_names WHERE room=?",args);
            db.execSQL("INSERT INTO room_icons SELECT ?,image FROM room_icons WHERE room=?",args);
            db.setTransactionSuccessful();
            return key;
        }finally{db.endTransaction();}
    }
    static void prepend(SQLiteDatabase db,String key,List<String[]> turns){
        String self="自分",peer="相手";
        try(Cursor names=db.rawQuery("SELECT v.display,b.peer FROM line_branches b LEFT JOIN voice_names v ON v.room=b.room WHERE b.room=?",new String[]{key})){
            if(!names.moveToFirst())return;
            if(!names.isNull(0))self=names.getString(0);
            peer=names.getString(1);
        }
        try(Cursor c=db.rawQuery("SELECT mine,body,stamp FROM msgs WHERE room=? AND delivered=-1 ORDER BY rowid",new String[]{key})){
            java.text.SimpleDateFormat fmt=new java.text.SimpleDateFormat("M/d HH:mm",Locale.JAPAN);
            List<String[]> archive=new ArrayList<>();
            while(c.moveToNext()){
                String author=c.getInt(0)==1?self:peer;
                archive.add(new String[]{c.getString(0),c.getString(1),"LINE  ·  "+author+"  ·  "+fmt.format(new Date(c.getLong(2))),
                    Integer.toString(ARCHIVE),""});
            }
            turns.addAll(0,archive);
        }
    }
}
