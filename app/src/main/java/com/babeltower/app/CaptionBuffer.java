package com.babeltower.app;

/** Independent rolling source/target streams; deliberately does not invent sentence alignment. */
public final class CaptionBuffer {
    public static final int LIMIT=8000;
    private final StringBuilder text=new StringBuilder();
    public void append(String delta) {
        if(delta==null || delta.isEmpty()) return;
        text.append(delta);
        if(text.length()>LIMIT) {
            int cut=text.length()-LIMIT;
            if(cut<text.length() && Character.isLowSurrogate(text.charAt(cut))) cut++;
            text.delete(0,cut);
        }
    }
    public void clear() { text.setLength(0); }
    public String value() { return text.toString(); }
}
