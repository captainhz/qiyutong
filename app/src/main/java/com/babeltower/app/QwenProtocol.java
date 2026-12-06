package com.babeltower.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Qwen 3.8 wire contract. No network, credentials, or older-model fallback. */
public final class QwenProtocol {
    public static final String MODEL = "qwen3.8-livetranslate-flash-realtime";
    private static final int MAX_TEXT = 8000, MAX_PARTS = 64, MAX_EVENTS = 512, MAX_ID = 256;
    private final Captions source = new Captions(), target = new Captions();
    private final TranscriptSession transcript;
    private final boolean englishClassroom;
    private final LinkedHashMap<String, Boolean> englishSource = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> translationSources = new LinkedHashMap<>();
    private final LinkedHashMap<String, PendingTranslation> pendingTranslations = new LinkedHashMap<>();

    public QwenProtocol() { this(null); }
    QwenProtocol(TranscriptSession transcript) { this(transcript, false); }
    QwenProtocol(TranscriptSession transcript, boolean englishClassroom) {
        this.transcript = transcript;
        this.englishClassroom = englishClassroom;
    }

    private final LinkedHashSet<String> seenEvents = new LinkedHashSet<>();

    private static JSONObject obj(Object... pairs) throws JSONException {
        JSONObject o = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]);
        return o;
    }

    public String setup() throws JSONException {
        return obj("type", "session.update", "session", obj(
                "output_modalities", new JSONArray().put("text"),
                "audio", obj("input", obj(
                        "format", obj("type", "pcm", "sample_rate", 16000),
                        "turn_detection", obj("type", "speaker_detection", "threshold", 0.5))),
                "translation", obj("language", "zh"))).toString();
    }

    public String audio(String base64) throws JSONException {
        return obj("type", "input_audio_buffer.append", "audio", base64).toString();
    }

    public String finish() throws JSONException {
        return obj("type", "session.finish").toString();
    }

    /** Clear display history; keep bounded event deduplication within this connection. */
    public synchronized void clearCaptions() {
        source.clear();
        target.clear();
        if (transcript != null) transcript.alignment.clear();
    }

    /** A new connection should use a new instance. Snapshots replace, never append in UI. */
    public synchronized List<TranslationProtocol.Event> events(String raw) throws JSONException {
        JSONObject root = new JSONObject(raw);
        List<TranslationProtocol.Event> out = new ArrayList<>();
        String eventId = id(root, "event_id");
        if (!eventId.isEmpty()) {
            if (!seenEvents.add(eventId)) return out;
            if (seenEvents.size() > MAX_EVENTS) seenEvents.remove(seenEvents.iterator().next());
        }
        String type = root.optString("type", "");
        switch (type) {
            case "session.created": add(out, "created", ""); break;
            case "session.updated": add(out, "ready", ""); break;
            case "session.finished": add(out, "closed", ""); break;
            case "error":
                // Even server code/param can contain user-controlled data. Never echo raw fields.
                add(out, "error", "qwen_error");
                break;
            case "conversation.item.input_audio_transcription.failed":
                add(out, "error", "asr_failed");
                break;
            case "conversation.item.created":
                linkTranslation(out, root);
                break;
            case "conversation.item.input_audio_transcription.delta":
                update(out, source, "sourceSnapshot", sourceKey(root), id(root, "item_id"), root, "delta", false);
                break;
            case "conversation.item.input_audio_transcription.completed":
                update(out, source, "sourceSnapshot", sourceKey(root), id(root, "item_id"), root, "transcript", true);
                break;
            case "response.text.delta":
            case "response.audio_transcript.delta":
                update(out, target, "targetSnapshot", targetKey(root), id(root, "item_id"), root, "delta", false);
                break;
            case "response.text.done":
                update(out, target, "targetSnapshot", targetKey(root), id(root, "item_id"), root, "text", true);
                break;
            case "response.audio_transcript.done":
                update(out, target, "targetSnapshot", targetKey(root), id(root, "item_id"), root, "transcript", true);
                break;
            case "response.done":
                JSONObject response = root.optJSONObject("response");
                if (response == null) break;
                String status = response.optString("status", "");
                if (!"completed".equals(status)) {
                    String code = "incomplete".equals(status) ? "response_incomplete"
                            : "cancelled".equals(status) ? "response_cancelled" : "response_failed";
                    add(out, "error", code);
                    break;
                }
                // Final-output fallback uses the same keys as delta/done, not duplicate append.
                JSONArray outputs = response.optJSONArray("output");
                if (outputs == null) break;
                int remainingParts = MAX_PARTS;
                for (int i = 0; i < outputs.length() && i < MAX_PARTS && remainingParts > 0; i++) {
                    JSONObject item = outputs.optJSONObject(i);
                    if (item == null) continue;
                    JSONArray contents = item.optJSONArray("content");
                    if (contents == null) continue;
                    for (int j = 0; j < contents.length() && remainingParts > 0; j++) {
                        remainingParts--;
                        JSONObject part = contents.optJSONObject(j);
                        if (part == null) continue;
                        JSONObject identity = obj("response_id", id(response, "id"),
                                "item_id", id(item, "id"), "output_index", i, "content_index", j);
                        String field = "audio".equals(part.optString("type")) ? "transcript" : "text";
                        update(out, target, "targetSnapshot", targetKey(identity), id(item, "id"), part, field, true);
                    }
                }
                break;
            default: break; // Ignore audio bytes, legacy .text/stash, and future events.
        }
        return out;
    }

    private static void add(List<TranslationProtocol.Event> out, String kind, String text) {
        out.add(new TranslationProtocol.Event(kind, text));
    }

    private static String id(JSONObject o, String name) {
        Object value = o.opt(name);
        if (!(value instanceof String)) return "";
        String text = (String) value;
        return text.length() <= MAX_ID ? text : "";
    }

    private static String sourceKey(JSONObject o) {
        String item = id(o, "item_id");
        if (item.isEmpty()) return null;
        return new JSONArray().put(item).put(o.optInt("content_index", 0)).toString();
    }

    private static String targetKey(JSONObject o) {
        String response = id(o, "response_id"), item = id(o, "item_id");
        if (response.isEmpty() || item.isEmpty()) return null;
        return new JSONArray().put(response).put(item).put(o.optInt("output_index", 0))
                .put(o.optInt("content_index", 0)).toString();
    }

    private void update(List<TranslationProtocol.Event> out, Captions captions,
                               String kind, String key, String itemId, JSONObject o, String field, boolean done) {
        Object value = o.opt(field);
        if (key == null || !(value instanceof String)) return;
        String text = (String) value;
        if (englishClassroom) {
            captions.remember(captions.seenItems, itemId);
            if (captions == source) {
                // Wait for the final recognition result so a Chinese turn never flashes on screen.
                if (!done || englishSource.containsKey(itemId)) return;
                boolean english = ClassroomLanguage.isEnglish(o.optString("language", ""), text);
                remember(englishSource, itemId, english, MAX_EVENTS);
                if (english) publish(out, captions, kind, key, itemId, text, true);
                resolveTranslations(out);
                return;
            }
            Boolean english = englishSource.get(translationSources.get(itemId));
            if (english == null) {
                PendingTranslation pending = pendingTranslations.get(key);
                if (pending == null) {
                    pending = new PendingTranslation(itemId);
                    remember(pendingTranslations, key, pending, MAX_PARTS);
                }
                pending.part.update(text, done);
                return;
            }
            if (!english) return;
        }
        publish(out, captions, kind, key, itemId, text, done);
    }

    private void linkTranslation(List<TranslationProtocol.Event> out, JSONObject event) {
        JSONObject item = event.optJSONObject("item");
        String sourceItem = id(event, "previous_item_id");
        if (item == null || sourceItem.isEmpty() || !"assistant".equals(item.optString("role"))) return;
        String targetItem = id(item, "id");
        if (targetItem.isEmpty() || translationSources.containsKey(targetItem)) return;
        remember(translationSources, targetItem, sourceItem, MAX_EVENTS);
        if (transcript != null) transcript.alignment.link(targetItem, sourceItem);
        resolveTranslations(out);
    }

    private void resolveTranslations(List<TranslationProtocol.Event> out) {
        Iterator<Map.Entry<String, PendingTranslation>> iterator = pendingTranslations.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, PendingTranslation> entry = iterator.next();
            PendingTranslation pending = entry.getValue();
            Boolean english = englishSource.get(translationSources.get(pending.itemId));
            if (english == null) continue;
            if (english) publish(out, target, "targetSnapshot", entry.getKey(),
                pending.itemId, pending.part.text, pending.part.done);
            iterator.remove();
        }
    }

    private static <T> void remember(LinkedHashMap<String, T> entries, String key, T value, int limit) {
        entries.put(key, value);
        if (entries.size() > limit) entries.remove(entries.keySet().iterator().next());
    }

    private void publish(List<TranslationProtocol.Event> out, Captions captions, String kind,
                         String key, String itemId, String text, boolean done) {
        if (transcript != null) {
            transcript.update(captions == source, key, text, done, done);
            if (!captions.hiddenItems.contains(itemId)) transcript.align(captions == source, key, itemId, -1, -1);
        }
        if (captions.hiddenItems.contains(itemId)) return;
        captions.remember(captions.seenItems, itemId);
        String before = captions.snapshot();
        Part part = captions.parts.get(key);
        if (part == null) {
            part = new Part();
            captions.parts.put(key, part);
            if (captions.parts.size() > MAX_PARTS)
                captions.parts.remove(captions.parts.keySet().iterator().next());
        }
        // Late/repeated deltas cannot duplicate a finalized item, even without event_id.
        part.update(text, done);
        String after = captions.snapshot();
        if (!before.equals(after)) add(out, kind, after);
    }

    private static String tail(String text) {
        if (text.length() <= MAX_TEXT) return text;
        int start = text.length() - MAX_TEXT;
        if (Character.isLowSurrogate(text.charAt(start)) && start > 0
                && Character.isHighSurrogate(text.charAt(start - 1))) start++;
        return text.substring(start);
    }

    private static final class Part {
        String text = "";
        boolean done;
        void update(String value, boolean complete) {
            if (!complete && done) return;
            text = complete ? tail(value) : tail(text + tail(value));
            done |= complete;
        }
    }

    private static final class PendingTranslation {
        final String itemId;
        final Part part = new Part();
        PendingTranslation(String itemId) { this.itemId = itemId; }
    }

    private static final class Captions {
        final LinkedHashMap<String, Part> parts = new LinkedHashMap<>();
        // Item-level tombstones also suppress late content indexes of a cleared sentence.
        // Both sets are bounded; ancient identifiers outside this window are not retained.
        final LinkedHashSet<String> seenItems = new LinkedHashSet<>();
        final LinkedHashSet<String> hiddenItems = new LinkedHashSet<>();
        void remember(LinkedHashSet<String> items, String itemId) {
            items.remove(itemId);
            items.add(itemId);
            if (items.size() > MAX_EVENTS) items.remove(items.iterator().next());
        }
        void clear() {
            for (String itemId : seenItems) remember(hiddenItems, itemId);
            seenItems.clear();
            parts.clear();
        }
        String snapshot() {
            StringBuilder text = new StringBuilder();
            for (Map.Entry<String, Part> entry : parts.entrySet()) {
                if (entry.getValue().text.isEmpty()) continue;
                if (text.length() > 0) text.append('\n');
                text.append(entry.getValue().text);
            }
            return tail(text.toString());
        }
    }
}
