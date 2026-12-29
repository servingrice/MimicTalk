package jp.local.probe;

import android.graphics.Bitmap;
import com.google.zxing.*;
import com.google.zxing.common.*;
import com.google.zxing.qrcode.*;
import java.util.*;

final class InviteQr {
    static final String PREFIX="MimicTalk:";
    static Bitmap render(String code,int size)throws Exception{
        BitMatrix bits=new QRCodeWriter().encode(PREFIX+Wire.verify(code),BarcodeFormat.QR_CODE,size,size,
            Collections.singletonMap(EncodeHintType.MARGIN,4));
        int w=bits.getWidth();
        int[] pixels=new int[w*w];
        for(int y=0;y<w;y++)for(int x=0;x<w;x++)pixels[y*w+x]=bits.get(x,y)?0xff000000:0xffffffff;
        return Bitmap.createBitmap(pixels,w,w,Bitmap.Config.ARGB_8888);
    }
    static String decode(byte[] data,int w,int h)throws Exception{
        LuminanceSource source=new PlanarYUVLuminanceSource(data,w,h,0,0,w,h,false);
        String raw=new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
        if(raw.startsWith(PREFIX))raw=raw.substring(PREFIX.length());
        if(raw.length()>512||raw.indexOf('\n')>=0||raw.indexOf('\r')>=0)throw new IllegalArgumentException();
        return Wire.verify(raw);
    }
}
