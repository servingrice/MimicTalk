package jp.local.probe;

import android.app.AlertDialog;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;

/** A local thumbnail. Neither the source URI nor the original photo is retained. */
final class RoomIcon {
    static final int PICK=791, SIZE=160;
    final LabScreen host;
    final ImageView preview;
    final Button choose,remove;
    byte[] image;
    boolean loading,changed;

    static byte[] read(MessengerApp app,String key){
        try(Cursor c=app.db.rawQuery("SELECT image FROM room_icons WHERE room=?",new String[]{key})){
            return c.moveToFirst()?c.getBlob(0):null;
        }
    }
    static ImageView circle(LabScreen host,LinearLayout parent,int size){
        ImageView view=new ImageView(host);
        parent.addView(view,host.dp(size),host.dp(size));
        view.setScaleType(ImageView.ScaleType.CENTER_CROP);
        host.panel(view,Color.WHITE,size/2,3);
        view.setClipToOutline(true);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }
    RoomIcon(LabScreen host,LinearLayout form,byte[] initial){
        this.host=host;
        LinearLayout row=host.row(form);host.pad(row,0,6);
        preview=circle(host,row,48);
        choose=host.button(row,"",false,v->pick());host.weight(choose);
        remove=host.button(row,"外す",false,v->{changed=true;show(null);});
        remove.setLayoutParams(new LinearLayout.LayoutParams(host.dp(60),host.dp(48)));
        show(initial);
    }
    void show(byte[] bytes){
        image=bytes;
        if(bytes==null)preview.setImageResource(android.R.drawable.ic_menu_gallery);
        else preview.setImageBitmap(BitmapFactory.decodeByteArray(bytes,0,bytes.length));
        choose.setText(bytes==null?"アイコンを追加":"アイコンを変更");
        remove.setVisibility(bytes==null?View.GONE:View.VISIBLE);
    }
    void pick(){
        Intent i=new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        if(Build.VERSION.SDK_INT<33||i.resolveActivity(host.getPackageManager())==null)
            i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*");
        host.pickingIcon=this;
        try{host.startActivityForResult(i,PICK);}
        catch(ActivityNotFoundException e){host.pickingIcon=null;host.note("画像を選べるアプリがありません");}
    }
    static byte[] thumbnail(ContentResolver resolver,Uri uri)throws IOException{
        if(!"content".equals(uri.getScheme()))throw new IOException();
        Bitmap cropped=ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver,uri),(decoder,info,src)->{
            int w=info.getSize().getWidth(),h=info.getSize().getHeight();
            int min=Math.min(w,h);
            if(min<1||Math.max(w,h)>32L*min)throw new IllegalArgumentException();
            int width=(int)((long)w*SIZE/min),height=(int)((long)h*SIZE/min);
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            decoder.setTargetSize(width,height);
            int x=(width-SIZE)/2,y=(height-SIZE)/2;
            decoder.setCrop(new Rect(x,y,x+SIZE,y+SIZE));
        });
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        if(!cropped.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException();
        return out.toByteArray();
    }
    void load(Uri uri){
        loading=true;choose.setEnabled(false);remove.setEnabled(false);
        choose.setText("読み込み中…");
        new Thread(()->{
            byte[] result=null;
            try{result=thumbnail(host.getContentResolver(),uri);}catch(IOException|RuntimeException ignored){}
            byte[] bytes=result;
            host.runOnUiThread(()->{
                if(host.isDestroyed()||host.isFinishing()||!preview.isAttachedToWindow())return;
                loading=false;choose.setEnabled(true);remove.setEnabled(true);
                if(bytes==null){show(image);host.note("画像を読み込めませんでした");}
                else{changed=true;show(bytes);}
            });
        },"room-icon").start();
    }
    boolean ready(){
        if(loading)host.note("画像の読み込みをお待ちください");
        return !loading;
    }
    boolean save(MessengerApp app,String key){
        if(!changed)return true;
        try{
            if(image==null)app.db.delete("room_icons","room=?",new String[]{key});
            else app.db.execSQL("INSERT OR REPLACE INTO room_icons(room,image) SELECT id,? FROM rooms WHERE id=?",new Object[]{image,key});
            return true;
        }catch(android.database.SQLException e){host.note("アイコンを保存できませんでした");return false;}
    }
    static void edit(Talk host,MessengerApp app,String key){
        LinearLayout form=host.col();host.pad(form,20,10);
        RoomIcon icon=new RoomIcon(host,form,read(app,key));
        host.label(form,"この端末のトーク一覧と会話に表示します。",13,host.muted);
        AlertDialog dialog=new AlertDialog.Builder(host).setTitle("トークのアイコン").setView(form)
            .setNegativeButton("キャンセル",null).setPositiveButton("保存",null).show();
        dialog.getButton(-1).setOnClickListener(v->{
            if(!icon.ready()||!icon.save(app,key))return;
            dialog.dismiss();host.reloadIcon();app.publish();
        });
    }
}
