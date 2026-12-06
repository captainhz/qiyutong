package com.babeltower.app;

import java.util.Locale;

final class ClassroomLanguage {
    private ClassroomLanguage() {}

    static boolean isEnglish(String language, String text) {
        if (text.trim().isEmpty()) return false;
        String tag = language.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        boolean confirmedEnglish = "en".equals(tag) || tag.startsWith("en-");
        if (!confirmedEnglish && !tag.isEmpty() && !"und".equals(tag)) return false;
        // 3.8 responses can omit language. Keep Latin-script speech only when the text
        // has no evidence of another script. In particular, Chinese plus an acronym is skipped.
        boolean latin = false;
        for (int i = 0; i < text.length();) {
            int point = text.codePointAt(i);
            if (Character.isLetter(point)) {
                Character.UnicodeBlock block = Character.UnicodeBlock.of(point);
                if (block == Character.UnicodeBlock.BASIC_LATIN
                        || block == Character.UnicodeBlock.LATIN_1_SUPPLEMENT
                        || block == Character.UnicodeBlock.LATIN_EXTENDED_A
                        || block == Character.UnicodeBlock.LATIN_EXTENDED_B
                        || block == Character.UnicodeBlock.LATIN_EXTENDED_ADDITIONAL) latin = true;
                else if (!confirmedEnglish) return false;
            }
            i += Character.charCount(point);
        }
        return latin;
    }
}
