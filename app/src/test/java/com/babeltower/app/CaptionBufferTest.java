package com.babeltower.app;

import org.junit.Test;
import static org.junit.Assert.*;
public class CaptionBufferTest {
    @Test public void doesNotInventWhitespaceInsideWordsOrChinese() {
        CaptionBuffer b=new CaptionBuffer(); b.append("Hel"); b.append("lo"); b.append(" 你好"); b.append("世界");
        assertEquals("Hello 你好世界",b.value());
    }
    @Test public void keepsBoundedRecentHistory() {
        CaptionBuffer b=new CaptionBuffer(); for(int i=0;i<20000;i++) b.append("a");
        assertEquals(CaptionBuffer.LIMIT,b.value().length());
    }
    @Test public void trimmingDoesNotSplitSurrogatePair() {
        CaptionBuffer b=new CaptionBuffer(); b.append("😀"); for(int i=0;i<CaptionBuffer.LIMIT-1;i++) b.append("a");
        assertFalse(Character.isLowSurrogate(b.value().charAt(0))); assertTrue(b.value().length()<=CaptionBuffer.LIMIT);
    }
    @Test public void clearAndEmptyDeltas() {
        CaptionBuffer b=new CaptionBuffer(); b.append(null); b.append(""); assertEquals("",b.value());
        b.append("test"); b.clear(); assertEquals("",b.value());
    }
}
