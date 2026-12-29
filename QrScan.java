package jp.local.probe;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.Camera;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

@SuppressWarnings("deprecation")
public final class QrScan extends Activity implements SurfaceHolder.Callback {
    final ExecutorService reader=Executors.newSingleThreadExecutor();
    SurfaceView preview;
    TextView hint;
    Camera camera;
    boolean active,ready;
    int width,height;
    protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.BLACK);
        hint=new TextView(this);hint.setTextColor(Color.WHITE);hint.setTextSize(17);
        hint.setGravity(Gravity.CENTER);hint.setPadding(24,44,24,44);
        hint.setText("相手の招待QRコードを映してください");
        root.addView(hint,-1,-2);
        FrameLayout frame=new FrameLayout(this);
        root.addView(frame,new LinearLayout.LayoutParams(-1,0,1));
        preview=new SurfaceView(this);frame.addView(preview);
        preview.getHolder().addCallback(this);
        Button cancel=new Button(this);cancel.setText("読み取りをやめる");
        cancel.setOnClickListener(v->finish());root.addView(cancel,-1,-2);
        setContentView(root);
        if(!allowed())requestPermissions(new String[]{android.Manifest.permission.CAMERA},1);
    }
    boolean allowed(){return checkSelfPermission(android.Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
    public void onRequestPermissionsResult(int code,String[] names,int[] grants){
        super.onRequestPermissionsResult(code,names,grants);
        if(allowed())start();
        else{Toast.makeText(this,"カメラを使わずに招待コードでも参加できます",Toast.LENGTH_LONG).show();finish();}
    }
    protected void onResume(){super.onResume();active=true;start();}
    protected void onPause(){active=false;stop();super.onPause();}
    protected void onDestroy(){reader.shutdownNow();super.onDestroy();}
    public void surfaceCreated(SurfaceHolder h){ready=true;start();}
    public void surfaceChanged(SurfaceHolder h,int f,int w,int y){}
    public void surfaceDestroyed(SurfaceHolder h){ready=false;stop();}
    void stop(){
        Camera c=camera;camera=null;
        if(c!=null){c.setOneShotPreviewCallback(null);c.release();}
    }
    void start(){
        if(!active||!ready||!allowed()||camera!=null||isFinishing())return;
        try{
            Camera.CameraInfo info=new Camera.CameraInfo();
            int id=0;
            for(int i=0;i<Camera.getNumberOfCameras();i++){
                Camera.getCameraInfo(i,info);
                if(info.facing==Camera.CameraInfo.CAMERA_FACING_BACK){id=i;break;}
            }
            Camera.getCameraInfo(id,info);camera=Camera.open(id);
            Camera.Parameters p=camera.getParameters();
            Camera.Size size=Collections.min(p.getSupportedPreviewSizes(),
                Comparator.comparingInt(s->Math.abs(s.width-1280)+Math.abs(s.height-720)));
            width=size.width;height=size.height;
            p.setPreviewSize(width,height);p.setPreviewFormat(ImageFormat.NV21);
            if(p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE))
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camera.setParameters(p);
            int rotation=getDisplay().getRotation()*90;
            int angle=info.facing==Camera.CameraInfo.CAMERA_FACING_FRONT?
                (360-(info.orientation+rotation)%360)%360:(info.orientation-rotation+360)%360;
            camera.setDisplayOrientation(angle);
            View box=(View)preview.getParent();
            int w=angle%180==0?width:height,h=angle%180==0?height:width;
            float scale=Math.min((float)box.getWidth()/w,(float)box.getHeight()/h);
            if(scale>0)preview.setLayoutParams(new FrameLayout.LayoutParams(Math.round(w*scale),Math.round(h*scale),Gravity.CENTER));
            camera.setPreviewDisplay(preview.getHolder());camera.startPreview();next(camera);
        }catch(Exception e){
            stop();hint.setText("カメラを開けません。戻って招待コードを入力してください。");
        }
    }
    void next(Camera current){
        if(current!=camera||isFinishing())return;
        int w=width,h=height;
        current.setOneShotPreviewCallback((bytes,source)->{
            if(source!=camera)return;
            reader.execute(()->{
                try{
                    String invite=InviteQr.decode(bytes,w,h);
                    runOnUiThread(()->{
                        if(camera!=source||isFinishing())return;
                        setResult(RESULT_OK,new Intent().putExtra("invite",invite));finish();
                    });
                }catch(Exception ex){
                    runOnUiThread(()->{
                        if(camera!=source)return;
                        if(!(ex instanceof com.google.zxing.ReaderException))
                            hint.setText("招待用のQRコードを映してください");
                        preview.postDelayed(()->next(source),130);
                    });
                }
            });
        });
    }
}
