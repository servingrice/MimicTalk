package jp.local.probe;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Small line icons drawn on a 24-unit grid. */
final class Glyph extends Drawable {
    enum Kind { SEARCH, PROFILE, BACK, NEXT, MORE, NEW, QR, KEY, CHAT, PEOPLE, SPARK, SEND }
    private final Kind kind;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;
    Glyph(Kind kind,int color,int size){
        this.kind=kind;this.size=size;
        p.setColor(color);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
    }
    public int getIntrinsicHeight(){return size;}
    public int getIntrinsicWidth(){return size;}
    public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    public void setAlpha(int a){p.setAlpha(a);invalidateSelf();}
    public void setColorFilter(ColorFilter f){p.setColorFilter(f);invalidateSelf();}
    private void line(Canvas c,float... xy){
        Path path=new Path();path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2)path.lineTo(xy[i],xy[i+1]);
        c.drawPath(path,p);
    }
    private void star(Canvas c,float x,float y,float r){
        Path s=new Path();s.moveTo(x,y-r);
        s.quadTo(x,y,x+r,y);s.quadTo(x,y,x,y+r);s.quadTo(x,y,x-r,y);s.quadTo(x,y,x,y-r);
        c.drawPath(s,p);
    }
    @Override public void draw(Canvas c){
        Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);
        switch(kind){
            case SEARCH:c.drawCircle(10.5f,10.5f,7.9f,p);line(c,16.4f,16.4f,21,21);break;
            case PROFILE:
                c.drawCircle(12,12,10,p);c.drawCircle(12,9.5f,3,p);
                c.drawArc(5,15,19,24,202,136,false,p);break;
            case BACK:line(c,15,5,8,12,15,19);break;
            case NEXT:line(c,9,5,16,12,9,19);break;
            case MORE:p.setStyle(Paint.Style.FILL);for(int x=4;x<22;x+=8)c.drawCircle(x,12,1.9f,p);break;
            case NEW:
                Path bubble=new Path();bubble.moveTo(4,16);bubble.cubicTo(-2,5,15,-2,21,8);
                bubble.cubicTo(25,17,15,23,8,19);bubble.lineTo(2,21);bubble.close();c.drawPath(bubble,p);
                line(c,9,12,15,12);line(c,12,9,12,15);break;
            case QR:
                for(int i=0;i<4;i++){line(c,2,6,2,2,6,2);c.rotate(90,12,12);}
                c.drawRect(6,6,10,10,p);c.drawRect(14,6,18,10,p);c.drawRect(6,14,10,18,p);
                line(c,14,14,15,14);line(c,18,16,18,18,16,18);break;
            case KEY:
                c.drawArc(8.5f,2,22,15.5f,158,314,false,p);
                line(c,9,11,2,18,2,22,6,22,6,20,9,20,9,18,13,15);
                c.drawCircle(17,7,0.7f,p);break;
            case CHAT:
                p.setStrokeWidth(1.6f);c.drawRoundRect(2,9,15,19,3,3,p);
                line(c,5,19,4,22,9,19);line(c,5,14,11,14);line(c,9,12,11,14,9,16);
                Path chat=new Path();chat.moveTo(8,6);chat.quadTo(8,3,11,3);chat.lineTo(19,3);
                chat.quadTo(22,3,22,6);chat.lineTo(22,11);chat.quadTo(22,14,19,14);chat.lineTo(19,16);
                chat.lineTo(17,14);c.drawPath(chat,p);break;
            case PEOPLE:
                c.drawCircle(9,7,3.5f,p);c.drawArc(13,3.5f,20,10.5f,-65,130,false,p);
                c.drawArc(2,14,16,24,180,180,false,p);line(c,2,19,16,19);
                line(c,18,14,21,16,22,19,20,19);break;
            case SPARK:
                p.setStyle(Paint.Style.FILL);star(c,15,14,9);star(c,5,8,4);star(c,12,3,2.5f);break;
            case SEND:p.setStrokeWidth(2.5f);line(c,4,12,12,4,20,12);line(c,12,4,12,21);break;
        }
        c.restore();
    }
}
