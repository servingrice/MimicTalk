package jp.local.probe;
import android.graphics.Bitmap;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

/** Device-only test using synthetic luminance frames. No live camera or network. */
public class InviteQrTest {
    public static void main(String[] args)throws Exception{
        android.os.Looper.prepareMainLooper();
        String secret="X".repeat(32);
        int size=560;
        byte[] frame=new byte[size*size];
        for(String base:new String[]{"http://192.168.1.2:8787","LAB42-"+secret,"https://example.org#"+secret}){
            String code=Wire.invite(base);
            Bitmap image=InviteQr.render(code,size);
            int[] pixels=new int[frame.length];
            image.getPixels(pixels,0,size,0,0,size,size);
            for(int i=0;i<pixels.length;i++)frame[i]=(byte)pixels[i];
            for(int turn=0;turn<4;turn++){
                if(!InviteQr.decode(frame,size,size).equals(code))throw new AssertionError();
                byte[] rotated=new byte[frame.length];
                for(int i=0;i<frame.length;i++)rotated[(i%size)*size+size-1-i/size]=frame[i];
                frame=rotated;
            }
        }
        BitMatrix bad=new QRCodeWriter().encode("https://example.org/",BarcodeFormat.QR_CODE,size,size);
        for(int i=0;i<frame.length;i++)frame[i]=(byte)(bad.get(i%size,i/size)?0:255);
        try{InviteQr.decode(frame,size,size);throw new AssertionError();}
        catch(java.io.IOException expected){}
        System.out.println("PASS QR: 3 formats x 4 orientations, unrelated URL rejected");
    }
}
