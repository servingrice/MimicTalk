package jp.local.probe;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;

/** Both pages stay laid out. Only translations and the tab indicator change while dragging. */
final class TabPager extends FrameLayout {
    final Talk host;
    final LinearLayout talks,settings;
    final TextView[] labels=new TextView[2];
    View pill;
    final int slop;
    boolean selected,dragging,tracking;
    float progress,downX,downY,origin;
    VelocityTracker velocity;
    ValueAnimator animation;

    TabPager(Talk host){
        super(host);this.host=host;
        slop=ViewConfiguration.get(host).getScaledTouchSlop();
        talks=host.col();settings=host.col();
        addView(talks,-1,-1);addView(settings,-1,-1);
    }
    void position(float fraction){
        progress=Math.max(0,Math.min(1,fraction));
        talks.setTranslationX(-getWidth()*progress);
        settings.setTranslationX(getWidth()*(1-progress));
        float left=labels[0].getWidth(),right=labels[1].getWidth();
        if(left>0&&right>0){
            pill.setTranslationX(left*progress);
            pill.setScaleX((left+(right-left)*progress)/host.dp(68));
            pill.setScaleY(labels[0].getHeight()/(float)host.dp(32));
        }
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);position(progress);
    }
    void select(boolean next,boolean animate){
        stopAnimation();
        if(selected!=next){
            selected=next;
            host.pageChanged();
        }
        for(int i=0;i<2;i++){
            boolean active=(i==1)==selected;
            labels[i].setSelected(active);
            labels[i].setTypeface(active?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);
            labels[i].setTextColor(active?host.ink:host.muted);
            View page=getChildAt(i);
            page.setImportantForAccessibility(active?IMPORTANT_FOR_ACCESSIBILITY_AUTO:IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            ((ViewGroup)page).setDescendantFocusability(active?FOCUS_AFTER_DESCENDANTS:FOCUS_BLOCK_DESCENDANTS);
        }
        float target=next?1:0;
        if(!animate||progress==target||getWidth()==0){position(target);return;}
        animation=ValueAnimator.ofFloat(progress,target);
        animation.setDuration(125+Math.round(145*Math.abs(progress-target)));
        animation.setInterpolator(new DecelerateInterpolator(1.6f));
        animation.addUpdateListener(a->position((float)a.getAnimatedValue()));
        animation.start();
    }
    void stopAnimation(){
        if(animation!=null){animation.cancel();animation=null;}
    }
    void clearVelocity(){
        if(velocity!=null){velocity.recycle();velocity=null;}
    }
    @Override protected void onDetachedFromWindow(){
        stopAnimation();clearVelocity();tracking=dragging=false;
        super.onDetachedFromWindow();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            clearVelocity();dragging=false;
            Rect field=new Rect();
            tracking=!(selected&&host.options.entry.getGlobalVisibleRect(field)
                &&field.contains((int)e.getRawX(),(int)e.getRawY()));
            downX=e.getX();downY=e.getY();
            if(tracking)velocity=VelocityTracker.obtain();
        }
        if(velocity!=null)velocity.addMovement(e);
        if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL)tracking=false;
        float dx=e.getX()-downX,dy=Math.abs(e.getY()-downY);
        if(tracking&&!dragging&&Math.max(Math.abs(dx),dy)>slop){
            if(Math.abs(dx)<dy*1.35f||e.getEventTime()-e.getDownTime()>ViewConfiguration.getLongPressTimeout()){
                tracking=false;
            }else{
                stopAnimation();origin=progress;dragging=true;
                MotionEvent cancel=MotionEvent.obtain(e);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);cancel.recycle();
                if(!selected)host.options.render();
                else if(host.dirtyList)host.refreshList();
            }
        }
        boolean end=action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL;
        if(!dragging){
            if(end)clearVelocity();
            boolean handled=super.dispatchTouchEvent(e);
            return handled||tracking;
        }
        if(tracking)position(origin-dx/Math.max(1,getWidth()));
        if(end){
            boolean next=selected;
            if(tracking){
                velocity.computeCurrentVelocity(1000);
                float speed=velocity.getXVelocity();
                next=Math.abs(speed)>host.dp(550)&&Math.abs(dx)>host.dp(18)?speed<0:progress>=.5f;
            }
            clearVelocity();dragging=tracking=false;
            select(next,true);
        }
        return true;
    }
}
