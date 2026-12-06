package com.babeltower.app;

import org.junit.Test;
import static org.junit.Assert.*;

public class CaptionAlignmentTest {
    @Test public void itemLinksMapAcrossMissingTranslationAndDifferentTextLengths() {
        CaptionAlignment alignment = new CaptionAlignment();
        alignment.update(true, "s1", "First lesson.", "input1", -1, -1);
        alignment.update(true, "s2", "No translation yet.", "input2", -1, -1);
        alignment.update(true, "s3", "Third lesson with more words.", "input3", -1, -1);
        alignment.update(false, "t1", "第一课。", "output1", -1, -1);
        alignment.update(false, "t3", "第三课。", "output3", -1, -1);
        alignment.link("output1", "input1");
        alignment.link("output3", "input3");
        String source = "First lesson.\nNo translation yet.\nThird lesson with more words.";
        String target = "第一课。\n第三课。";
        assertEquals(5, alignment.counterpart(true, source, target, source.indexOf("Third")));
        assertEquals(source.indexOf("Third"), alignment.counterpart(false, target, source, 5));
        assertEquals(-1, alignment.counterpart(true, source, target, source.indexOf("No translation")));
        String tail = source.substring(source.indexOf("Third"));
        assertEquals(5, alignment.counterpart(true, tail, target, 0));
        alignment.clear();
        assertEquals(-1, alignment.counterpart(false, target, source, 0));
    }

    @Test public void timestampsKeepMergedTranslationMovingForwardAcrossSourceSegments() {
        CaptionAlignment alignment = new CaptionAlignment();
        alignment.update(true, "s1", "First.", null, 0, 100);
        alignment.update(true, "s2", "Second.", null, 100, 200);
        alignment.update(false, "t", "第一句和第二句。", null, 0, 200);
        String source = "First.\nSecond.", target = "第一句和第二句。";
        int first = alignment.counterpart(true, source, target, 0);
        int second = alignment.counterpart(true, source, target, 7);
        assertEquals(0, first);
        assertTrue(second > first);
        assertTrue(alignment.counterpart(false, target, source, target.length()-1) >= 7);
    }
}
