package com.babeltower.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.DeflaterOutputStream;

/** PDF 1.4 with lossless high-resolution grayscale pages; no reader font dependency. */
final class PortablePdf {
    interface Page { void draw(Canvas canvas,int page); }
    static void write(OutputStream destination,int pageCount,Page painter) throws IOException {
        Counter out=new Counter(destination);long[] offsets=new long[3+pageCount*3];
        ascii(out,"%PDF-1.4\n%Qiyutong\n");
        object(out,offsets,1,"<< /Type /Catalog /Pages 2 0 R >>");
        StringBuilder kids=new StringBuilder();
        for(int page=0;page<pageCount;page++)kids.append(3+page*3).append(" 0 R ");
        object(out,offsets,2,"<< /Type /Pages /Count "+pageCount+" /Kids ["+kids+"] >>");
        for(int page=0;page<pageCount;page++) {
            int id=3+page*3;
            Bitmap bitmap=Bitmap.createBitmap(1190,1684,Bitmap.Config.ARGB_8888);
            byte[] compressed;
            try {
                Canvas canvas=new Canvas(bitmap);canvas.scale(2,2);painter.draw(canvas,page);
                ByteArrayOutputStream buffer=new ByteArrayOutputStream();
                try(DeflaterOutputStream zip=new DeflaterOutputStream(buffer)) {
                    int[] pixels=new int[1190];byte[] gray=new byte[1190];
                    for(int y=0;y<1684;y++) {
                        bitmap.getPixels(pixels,0,1190,0,y,1190,1);
                        for(int x=0;x<1190;x++)gray[x]=(byte)(pixels[x]&255);
                        zip.write(gray);
                    }
                }
                compressed=buffer.toByteArray();
            } finally {bitmap.recycle();}
            object(out,offsets,id,"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /XObject << /Im0 "+(id+1)+" 0 R >> >> /Contents "+(id+2)+" 0 R >>");
            stream(out,offsets,id+1,"/Type /XObject /Subtype /Image /Width 1190 /Height 1684 /ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /FlateDecode",compressed);
            stream(out,offsets,id+2,"","q\n595 0 0 842 0 0 cm\n/Im0 Do\nQ\n".getBytes(StandardCharsets.US_ASCII));
        }
        long xref=out.count;
        ascii(out,"xref\n0 "+offsets.length+"\n0000000000 65535 f \n");
        for(int i=1;i<offsets.length;i++)ascii(out,String.format(Locale.ROOT,"%010d 00000 n \n",offsets[i]));
        ascii(out,"trailer\n<< /Size "+offsets.length+" /Root 1 0 R >>\nstartxref\n"+xref+"\n%%EOF\n");out.flush();
    }
    private static void object(Counter out,long[] offsets,int id,String body) throws IOException {
        offsets[id]=out.count;ascii(out,id+" 0 obj\n"+body+"\nendobj\n");
    }
    private static void stream(Counter out,long[] offsets,int id,String dict,byte[] bytes) throws IOException {
        offsets[id]=out.count;ascii(out,id+" 0 obj\n<< "+dict+" /Length "+bytes.length+" >>\nstream\n");
        out.write(bytes);ascii(out,"\nendstream\nendobj\n");
    }
    private static void ascii(OutputStream out,String text) throws IOException {out.write(text.getBytes(StandardCharsets.US_ASCII));}
    private static final class Counter extends OutputStream {
        final OutputStream target;long count;
        Counter(OutputStream target){this.target=target;}
        @Override public void write(int value) throws IOException {target.write(value);count++;}
        @Override public void write(byte[] bytes,int offset,int length) throws IOException {target.write(bytes,offset,length);count+=length;}
        @Override public void flush() throws IOException {target.flush();}
    }
}
