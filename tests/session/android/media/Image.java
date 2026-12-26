package android.media;
import java.nio.ByteBuffer;
public class Image implements AutoCloseable {
    private final Plane plane;
    public Image(ByteBuffer pixels,int stride){plane=new Plane(pixels,stride);}
    public static class Plane {
        final ByteBuffer pixels;
        final int stride;
        Plane(ByteBuffer p,int s){pixels=p;stride=s;}
        public ByteBuffer getBuffer(){return pixels.asReadOnlyBuffer();}
        public int getPixelStride(){return 4;}
        public int getRowStride(){return stride;}
    }
    public Plane[] getPlanes(){return new Plane[]{plane};}
    public void close(){}
}
