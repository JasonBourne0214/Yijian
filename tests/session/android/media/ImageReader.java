package android.media;
import android.os.Handler;
public class ImageReader {
    public interface OnImageAvailableListener {void onImageAvailable(ImageReader r);}
    private OnImageAvailableListener listener;
    private Image next;
    public static ImageReader newInstance(int w,int h,int format,int limit){return new ImageReader();}
    public void setOnImageAvailableListener(OnImageAvailableListener l,Handler h){listener=l;}
    public ImageReader getSurface(){return this;}
    public void send(Image image){next=image;listener.onImageAvailable(this);}
    public Image acquireLatestImage(){Image i=next;next=null;return i;}
    public void close(){}
}
