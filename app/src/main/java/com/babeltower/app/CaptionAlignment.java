package com.babeltower.app;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Maps the two rolling caption streams using model item links or audio time ranges. */
final class CaptionAlignment {
    private static final int LIMIT = 256;
    private final LinkedHashMap<String, Part> originals = new LinkedHashMap<>();
    private final LinkedHashMap<String, Part> translations = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> sourceGroups = new LinkedHashMap<>();

    private static final class Part {
        String text, group;
        int start, end;
        Part(String text, String group, int start, int end) {
            this.text = text; this.group = group; this.start = start; this.end = end;
        }
    }

    void update(boolean original, String key, String text, String group, int start, int end) {
        Map<String, Part> parts = original ? originals : translations;
        parts.put(key, new Part(original ? text : ChineseCaptionText.filter(text), group, start, end));
        if (parts.size() > LIMIT) parts.remove(parts.keySet().iterator().next());
    }

    void link(String targetGroup, String sourceGroup) {
        sourceGroups.put(targetGroup, sourceGroup);
        if (sourceGroups.size() > LIMIT) sourceGroups.remove(sourceGroups.keySet().iterator().next());
    }

    void clear() { originals.clear(); translations.clear(); }

    int counterpart(boolean original, String visible, String otherVisible, int offset) {
        List<Span> from = spans(original ? originals : translations, visible);
        List<Span> to = spans(original ? translations : originals, otherVisible);
        for (Span current : from) {
            if (offset < current.start || offset >= current.end) continue;
            int first = Integer.MAX_VALUE, last = -1;
            for (Span peer : to) {
                Part source = original ? current.part : peer.part;
                Part target = original ? peer.part : current.part;
                boolean linked = source.group != null && source.group.equals(sourceGroups.get(target.group));
                boolean overlap = source.end > source.start && target.end > target.start
                    && source.start < target.end && target.start < source.end;
                if (linked || overlap) {
                    first = Math.min(first, peer.start);
                    last = Math.max(last, peer.end);
                }
            }
            if (last >= 0) {
                int fromFirst = current.start, fromLast = current.end;
                for (Span related : from) {
                    for (Span peer : to) {
                        if (peer.start < first || peer.end > last) continue;
                        Part source = original ? related.part : peer.part;
                        Part target = original ? peer.part : related.part;
                        boolean linked = source.group != null && source.group.equals(sourceGroups.get(target.group));
                        boolean overlap = source.end > source.start && target.end > target.start
                            && source.start < target.end && target.start < source.end;
                        if (linked || overlap) {
                            fromFirst = Math.min(fromFirst, related.start);
                            fromLast = Math.max(fromLast, related.end);
                        }
                    }
                }
                float progress = (float)(offset - fromFirst) / Math.max(1, fromLast - fromFirst);
                return first + Math.round(progress * (last - first - 1));
            }
            return -1;
        }
        return -1;
    }

    private static final class Span {
        final Part part;
        final int start, end;
        Span(Part part, int start, int end) { this.part = part; this.start = start; this.end = end; }
    }

    private static List<Span> spans(Map<String, Part> parts, String visible) {
        StringBuilder full = new StringBuilder();
        List<Span> positions = new ArrayList<>();
        for (Part part : parts.values()) {
            if (part.text.isEmpty()) continue;
            if (full.length() > 0) full.append('\n');
            int start = full.length();
            full.append(part.text);
            positions.add(new Span(part, start, full.length()));
        }
        int visibleStart = full.lastIndexOf(visible);
        if (visible.isEmpty() || visibleStart < 0) return new ArrayList<>();
        List<Span> result = new ArrayList<>();
        for (Span span : positions) {
            int start = Math.max(0, span.start - visibleStart);
            int end = Math.min(visible.length(), span.end - visibleStart);
            if (end > start) result.add(new Span(span.part, start, end));
        }
        return result;
    }
}
