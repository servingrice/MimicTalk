package jp.local.probe;

import android.app.*;
import android.content.*;
import android.os.*;
import java.util.*;

final class ComputeLifecycle extends BroadcastReceiver implements Application.ActivityLifecycleCallbacks {
    final Lab lab;
    final PowerManager power;
    final KeyguardManager lock;
    final Set<Activity> resumed=new HashSet<>();
    boolean paused;
    InferService service;
    ComputeLifecycle(Lab app){
        lab=app;
        power=app.getSystemService(PowerManager.class);
        lock=app.getSystemService(KeyguardManager.class);
        app.registerActivityLifecycleCallbacks(this);
        IntentFilter events=new IntentFilter();
        events.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        events.addAction(Intent.ACTION_SCREEN_OFF);
        events.addAction(Intent.ACTION_SCREEN_ON);
        events.addAction(Intent.ACTION_USER_PRESENT);
        app.registerReceiver(this,events);
        refresh();
    }
    int mode(){
        int m=lab.prefs.getInt("background",ComputePolicy.ALWAYS);
        return m>=0&&m<ComputePolicy.MODES.length?m:ComputePolicy.ALWAYS;
    }
    void set(int value){lab.prefs.edit().putInt("background",value).apply();refresh();}
    void refresh(){
        boolean block=!ComputePolicy.allowed(mode(),!resumed.isEmpty(),power.isInteractive(),
            lock.isKeyguardLocked(),power.isPowerSaveMode());
        if(paused==block)return;
        paused=block;lab.pauseCompute(block);
        if(service!=null)service.powerChanged();
    }
    public void onReceive(Context c,Intent i){refresh();}
    public void onActivityResumed(Activity a){resumed.add(a);refresh();}
    public void onActivityPaused(Activity a){resumed.remove(a);refresh();}
    public void onActivityDestroyed(Activity a){resumed.remove(a);refresh();}
    public void onActivityStarted(Activity a){}
    public void onActivityStopped(Activity a){}
    public void onActivityCreated(Activity a,Bundle b){}
    public void onActivitySaveInstanceState(Activity a,Bundle b){}
}
