package com.babeltower.app;

import java.util.regex.Pattern;

/** Keep English terms inside Chinese text, but hide standalone non-Chinese text. */
final class ChineseCaptionText {
    private static final Pattern LINES = Pattern.compile("\\r\\n|\\r|\\n");
    private static final Pattern ENGLISH_AFTER_CHINESE_STOP =
        Pattern.compile("(?<=[。！？])(?=[ \\t]*[A-Za-z])");

    private ChineseCaptionText() {}

    static String filter(String text) {
        StringBuilder result = new StringBuilder(text.length());
        for (String line : LINES.split(text, -1)) {
            int start = result.length();
            if (start > 0) result.append('\n');
            int lineStart = result.length();
            for (String part : ENGLISH_AFTER_CHINESE_STOP.split(line)) {
                if (isChineseOrNumeric(part)) result.append(part);
            }
            if (result.length() == lineStart) result.setLength(start);
        }
        return result.toString();
    }

    private static boolean isChineseOrNumeric(String text) {
        boolean letter = false;
        boolean digit = false;
        for (int i = 0; i < text.length();) {
            int point = text.codePointAt(i);
            if (Character.isIdeographic(point)) return true;
            letter |= Character.isLetter(point);
            digit |= Character.isDigit(point);
            i += Character.charCount(point);
        }
        return digit && !letter;
    }
}
