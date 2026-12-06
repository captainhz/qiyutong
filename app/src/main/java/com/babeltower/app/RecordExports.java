package com.babeltower.app;

import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.StyleSpan;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

/** Stable public names and cached, readable exports; private record IDs remain unchanged. */
final class RecordExports {
    private static final Object LOCK=new Object();
    private final File directory;
    RecordExports(File filesDir) { directory=new File(filesDir,"record-exports-v1"); }
    private void ensureDirectory() throws IOException {
        if(!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException("Export directory unavailable");
    }
    String baseName(File record,Set<String> occupied) throws IOException {
        synchronized(LOCK) {
            ensureDirectory();
            File mapping=new File(directory,record.getName()+".name");
            String known=readName(mapping);
            if(known!=null) return known;
            Set<String> reserved=new HashSet<>();
            for(String name:occupied) reserved.add(name.replaceFirst("\\.(pdf|txt)$",""));
            File[] mappings=directory.listFiles((dir,name) -> name.endsWith(".name"));
            if(mappings==null) throw new IOException();
            for(File file:mappings) {String value=readName(file);if(value!=null)reserved.add(value);}
            String day=new SimpleDateFormat("yyyyMMdd",Locale.ROOT).format(new Date(TranscriptFiles.time(record)));
            int sequence=1;String name;
            do {name=day+String.format(Locale.ROOT,"-%02d",sequence++);} while(reserved.contains(name));
            write(mapping,(name+"\n").getBytes(StandardCharsets.UTF_8));
            return name;
        }
    }
    private static String readName(File file) throws IOException {
        if(!file.exists())return null;
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(new AtomicFile(file).openRead(),StandardCharsets.UTF_8))) {
            String name=reader.readLine();
            if(name==null || !name.matches("[0-9]{8}-[0-9]{2,}"))throw new IOException("Invalid export name mapping");
            return name;
        }
    }
    File text(TranscriptFiles files,File record) throws IOException {
        synchronized(LOCK) {
            if (!record.isFile()) throw new FileNotFoundException("Record no longer exists");
            ensureDirectory();File output=new File(directory,record.getName()+".txt");
            if(!output.isFile()) {
                String text=files.read(record).replace("\r\n","\n").replace('\r','\n');
                write(output,("\ufeff"+text.replace("\n","\r\n")).getBytes(StandardCharsets.UTF_8));
            }
            return output;
        }
    }
    File pdf(TranscriptFiles files,File record) throws IOException {
        synchronized(LOCK) {
            if (!record.isFile()) throw new FileNotFoundException("Record no longer exists");
            ensureDirectory();File output=new File(directory,record.getName()+".pdf");
            if(output.isFile()) return output;
            AtomicFile atomic=new AtomicFile(output);FileOutputStream stream=atomic.startWrite();
            try {
                writePdf(files.read(record),stream);
                stream.getFD().sync();atomic.finishWrite(stream);
            } catch(IOException|RuntimeException e) {atomic.failWrite(stream);throw e;}
            return output;
        }
    }
    boolean deleteCached(File record) {
        synchronized(LOCK) {
            boolean removed=true;
            for(String extension:new String[]{".txt",".pdf"}) {
                File cached=new File(directory,record.getName()+extension);
                new AtomicFile(cached).delete();
                removed &= !cached.exists() && !new File(cached.getPath()+".bak").exists();
            }
            // Keep only the name reservation, so a deleted record's sequence is never reused.
            return removed;
        }
    }
    private static void write(File file,byte[] bytes) throws IOException {
        AtomicFile atomic=new AtomicFile(file);FileOutputStream stream=atomic.startWrite();
        try {stream.write(bytes);stream.getFD().sync();atomic.finishWrite(stream);}
        catch(IOException|RuntimeException e){atomic.failWrite(stream);throw e;}
    }
    static int writePdf(String text,OutputStream output) throws IOException {
        SpannableString content=new SpannableString(text);
        int firstEnd=text.indexOf('\n');
        if(firstEnd>0) {
            content.setSpan(new AbsoluteSizeSpan(22),0,firstEnd,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            content.setSpan(new StyleSpan(Typeface.BOLD),0,firstEnd,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        for(String heading:new String[]{"【中文译文】","【外文原文】"}) {
            int offset=text.indexOf(heading);
            if(offset>=0)content.setSpan(new StyleSpan(Typeface.BOLD),offset,offset+heading.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextPaint paint=new TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);paint.setTypeface(Typeface.create("sans-serif",Typeface.NORMAL));paint.setTextSize(16);
        StaticLayout layout=StaticLayout.Builder.obtain(content,0,content.length(),paint,523)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(5,1.1f).setIncludePad(false).build();
        TextPaint footer=new TextPaint(paint);footer.setTextSize(10);
        List<int[]> pages=new ArrayList<>();
        for(int first=0;first<layout.getLineCount();) {
            int top=layout.getLineTop(first),end=first+1;
            while(end<layout.getLineCount() && layout.getLineBottom(end)-top<=750)end++;
            pages.add(new int[]{first,end});first=end;
        }
        PortablePdf.write(output,pages.size(),(canvas,index) -> {
            int[] range=pages.get(index);int top=layout.getLineTop(range[0]);
            canvas.drawColor(Color.WHITE);canvas.save();
            canvas.clipRect(36,36,559,36+layout.getLineTop(range[1])-top);
            canvas.translate(36,36-top);layout.draw(canvas);canvas.restore();
            String label="祺语通  ·  "+(index+1);
            canvas.drawText(label,(595-footer.measureText(label))/2,819,footer);
        });
        return pages.size();
    }
}
