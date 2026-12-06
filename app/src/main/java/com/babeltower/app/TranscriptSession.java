package com.babeltower.app;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.UUID;

/** A session keeps received text independently from the rolling display. */
final class TranscriptSession {
    private static final int STREAM_LIMIT = 500_000;
    final long startedAt = System.currentTimeMillis();
    final String fileName = String.format(Locale.ROOT, "%013d-%s.txt", startedAt, UUID.randomUUID());
    final String engine;
    final CaptionAlignment alignment = new CaptionAlignment();
    private final Stream source = new Stream(), target = new Stream();

    TranscriptSession(String engine) { this.engine = engine; }

    void update(boolean original, String id, String value, boolean replace, boolean done) {
        (original ? source : target).update(id, value, replace, done);
    }

    void align(boolean original, String key, String group, int start, int end) {
        Segment segment = (original ? source : target).segments.get(key);
        if (segment != null) alignment.update(original, key, segment.text.toString(), group, start, end);
    }

    boolean hasText() { return source.size > 0 || target.size > 0; }
    boolean limited() { return source.limited || target.limited; }
    String original() { return source.text(); }
    String translated() { return ChineseCaptionText.filter(target.text()); }

    private static final class Segment {
        final StringBuilder text = new StringBuilder();
        boolean done;
    }

    private static final class Stream {
        final LinkedHashMap<String, Segment> segments = new LinkedHashMap<>();
        int size;
        boolean limited;

        void update(String id, String value, boolean replace, boolean done) {
            Segment segment = segments.get(id);
            if (value == null || value.isEmpty()) {
                if (done && segment != null) segment.done = true;
                return;
            }
            if (segment == null) {
                if (segments.size() >= 20_000 || size >= STREAM_LIMIT) { limited = true; return; }
                segment = new Segment();
                segments.put(id, segment);
            }
            if (segment.done && !done) return;
            if (replace) {
                size -= segment.text.length();
                segment.text.setLength(0);
            }
            int count = Math.min(value.length(), STREAM_LIMIT - size);
            if (count < value.length()) {
                limited = true;
                if (count > 0 && Character.isHighSurrogate(value.charAt(count - 1))) count--;
            }
            segment.text.append(value, 0, count);
            segment.done = done;
            size += count;
        }

        String text() {
            StringBuilder joined = new StringBuilder(size);
            for (Segment segment : segments.values()) {
                if (segment.text.length() == 0) continue;
                if (joined.length() != 0) joined.append('\n');
                joined.append(segment.text);
            }
            return joined.toString();
        }
    }
}
