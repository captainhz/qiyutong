package com.babeltower.app;

import android.util.AtomicFile;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** App folders and titles are kept independently of record IDs used by exports. */
final class TranscriptCatalog {
    static final String UNFILED = "";
    private static final Object LOCK = new Object();
    private final AtomicFile storage;

    TranscriptCatalog(File filesDir) {
        storage = new AtomicFile(new File(filesDir, "transcript-catalog.json"));
    }

    static final class Folder {
        final String id;
        final String name;
        Folder(String id, String name) { this.id = id; this.name = name; }
    }

    static final class Snapshot {
        private final JSONObject folders;
        private final JSONObject records;
        Snapshot(JSONObject folders, JSONObject records) {
            this.folders = folders;
            this.records = records;
        }
        String title(File record) {
            JSONObject entry = records.optJSONObject(record.getName());
            return entry == null ? "" : entry.optString("title");
        }
        String folder(File record) {
            JSONObject entry = records.optJSONObject(record.getName());
            String id = entry == null ? UNFILED : entry.optString("folder");
            return folders.has(id) ? id : UNFILED;
        }
        String folderName(String id) { return folders.optString(id, "未归类"); }
        boolean hasFolder(String id) { return folders.has(id); }
        List<Folder> folders() {
            List<Folder> list = new ArrayList<>();
            for (Iterator<String> ids = folders.keys(); ids.hasNext();) {
                String id = ids.next();
                list.add(new Folder(id, folders.optString(id)));
            }
            Collections.sort(list, (first, second) -> first.name.compareToIgnoreCase(second.name));
            return list;
        }
        private JSONObject record(File file) throws JSONException {
            if (!file.isFile()) throw new IllegalArgumentException("这条记录已不存在");
            String id = file.getName();
            JSONObject entry = records.optJSONObject(id);
            if (entry == null) {
                entry = new JSONObject();
                records.put(id, entry);
            }
            return entry;
        }
    }

    Snapshot read() throws IOException {
        synchronized (LOCK) { return load(); }
    }

    String createFolder(String name, File record) throws IOException {
        return createFolderForRecords(name, record == null ? Collections.emptyList() : Collections.singletonList(record));
    }

    String createFolderForRecords(String name, List<File> records) throws IOException {
        String id = UUID.randomUUID().toString();
        change(data -> {
            data.folders.put(id, folderName(data, id, name));
            for (File record : records) data.record(record).put("folder", id);
        });
        return id;
    }

    void renameFolder(String id, String name) throws IOException {
        change(data -> {
            requireFolder(data, id);
            data.folders.put(id, folderName(data, id, name));
        });
    }

    void removeFolder(String id, TranscriptFiles files) throws IOException {
        change(data -> {
            requireFolder(data, id);
            for (File record : files.search("")) {
                if (id.equals(data.folder(record))) throw new IllegalArgumentException("请先移出文件夹里的记录");
            }
            data.folders.remove(id);
        });
    }

    void move(File record, String id) throws IOException {
        moveAll(Collections.singletonList(record), id);
    }

    void moveAll(List<File> records, String id) throws IOException {
        change(data -> {
            if (!UNFILED.equals(id)) requireFolder(data, id);
            for (File record : records) data.record(record).put("folder", id);
        });
    }

    void rename(File record, String title) throws IOException {
        change(data -> data.record(record).put("title", title.trim()));
    }

    void forget(File record) throws IOException {
        change(data -> data.records.remove(record.getName()));
    }

    private static void requireFolder(Snapshot data, String id) {
        if (!data.hasFolder(id)) throw new IllegalArgumentException("文件夹已不存在");
    }

    private static String folderName(Snapshot data, String id, String name) {
        String cleaned = name.trim();
        if (cleaned.isEmpty()) throw new IllegalArgumentException("请输入文件夹名称");
        if ("未归类".equals(cleaned) || "全部记录".equals(cleaned)) {
            throw new IllegalArgumentException("请使用其他文件夹名称");
        }
        for (Folder folder : data.folders()) {
            if (!folder.id.equals(id) && cleaned.equalsIgnoreCase(folder.name)) {
                throw new IllegalArgumentException("已有同名文件夹");
            }
        }
        return cleaned;
    }

    private Snapshot load() throws IOException {
        try {
            JSONObject document = new JSONObject(new String(storage.readFully(), StandardCharsets.UTF_8));
            return new Snapshot(document.getJSONObject("folders"), document.getJSONObject("records"));
        } catch (FileNotFoundException e) {
            if (storage.getBaseFile().exists()) throw e;
            return new Snapshot(new JSONObject(), new JSONObject());
        } catch (JSONException e) {
            throw new IOException("Record catalog is unreadable", e);
        }
    }

    private interface Edit { void apply(Snapshot data) throws IOException, JSONException; }

    private void change(Edit edit) throws IOException {
        synchronized (LOCK) {
            try {
                Snapshot data = load();
                edit.apply(data);
                byte[] bytes = new JSONObject().put("folders", data.folders).put("records", data.records)
                    .toString().getBytes(StandardCharsets.UTF_8);
                FileOutputStream output = storage.startWrite();
                try {
                    output.write(bytes);
                    output.getFD().sync();
                    storage.finishWrite(output);
                } catch (IOException | RuntimeException e) {
                    storage.failWrite(output);
                    throw e;
                }
            } catch (JSONException e) {
                throw new IOException("Could not update record catalog", e);
            }
        }
    }
}
