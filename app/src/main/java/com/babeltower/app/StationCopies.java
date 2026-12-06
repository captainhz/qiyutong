package com.babeltower.app;

import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.TreeMap;
import java.util.HashSet;
import java.util.Collections;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Copies finished transcripts into the user-granted file station tree. */
final class StationCopies {
    private static final String AUTHORITY = "com.android.externalstorage.documents";
    private static final String STATION = "primary:文件驿站";
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(
        0, 1, 15, TimeUnit.SECONDS, new LinkedBlockingQueue<>());

    interface Result { void finished(String message); }

    private StationCopies() {}

    static Uri initialFolder() { return DocumentsContract.buildDocumentUri(AUTHORITY, STATION); }

    static boolean isStation(ContentResolver resolver, Uri tree) {
        if (tree == null || !"content".equals(tree.getScheme())) return false;
        try {
            Uri folder=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
            try(Cursor cursor=resolver.query(folder,new String[]{Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)) {
                return cursor!=null && cursor.moveToFirst() && "文件驿站".equals(cursor.getString(0))
                    && Document.MIME_TYPE_DIR.equals(cursor.getString(1));
            }
        } catch (RuntimeException e) { return false; }
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("station_copies", Context.MODE_PRIVATE);
    }

    static Uri linkedFolder(Context context) {
        String value = settings(context).getString("tree", null);
        return value == null ? null : Uri.parse(value);
    }

    static void link(Context context, Uri tree) {
        settings(context).edit().putString("tree", tree.toString()).remove("status").apply();
    }

    static String lastStatus(Context context) {
        return settings(context).getString("status", "");
    }

    static void copySaved(Context context, File file, Result result) {
        submit(context, file, result);
    }

    static void syncAll(Context context, Result result) { submit(context, null, result); }

    private static void submit(Context context, File only, Result result) {
        Context app = context.getApplicationContext();
        Uri tree = linkedFolder(app);
        if (tree == null) {
            String message="本机记录已保留 · 请到记录 → 文件驿站授权自动复制";
            settings(app).edit().putString("status",message).apply();
            if(result!=null) result.finished(message);
            return;
        }
        settings(app).edit().putString("status","正在自动归档并整理旧记录…").apply();
        WORKER.execute(() -> {
            String message;
            try {
                TranscriptFiles files = new TranscriptFiles(app.getFilesDir());
                List<File> records = files.search("");
                message = copy(app.getContentResolver(), tree, files, records);
            } catch (SecurityException e) {
                message = "文件驿站授权已失效，请重新授权。";
            } catch (IOException | RuntimeException e) {
                message = "本机记录已保留 · 文件驿站复制失败，请在记录中重试同步。";
            }
            if (tree.equals(linkedFolder(app))) settings(app).edit().putString("status", message).apply();
            if (result != null) result.finished(message);
        });
    }

    static String copy(ContentResolver resolver, Uri tree, TranscriptFiles files, List<File> records)
            throws IOException {
        Uri station=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        Entry folder=children(resolver,tree,station).get("祺语通");
        Uri destination;
        if(folder==null) {
            destination=DocumentsContract.createDocument(resolver,station,Document.MIME_TYPE_DIR,"祺语通");
            if(destination==null)throw new IOException();
        } else {
            if(!Document.MIME_TYPE_DIR.equals(folder.type))throw new IOException();
            destination=folder.uri;
        }
        Map<String, Entry> existing = children(resolver, tree, destination);
        Map<String, Entry> legacy = new HashMap<>(existing);
        for (Map.Entry<String, Entry> entry : children(resolver, tree, station).entrySet()) {
            if (entry.getKey().matches("祺语通-[0-9]{13}-[0-9a-f-]{36}\\.txt")) {
                legacy.put("root/" + entry.getKey(), entry.getValue());
            }
        }
        Map<String, List<File>> byDay = new TreeMap<>();
        for (File record : records) {
            String day = new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date(TranscriptFiles.time(record)));
            dayRecords(byDay, day).add(record);
        }
        for (String name : legacy.keySet()) {
            String day = publicDay(name);
            if (day != null) dayRecords(byDay, day);
        }
        int archived = 0, cleaned = 0, failed = 0;
        RecordExports exports = files.exports();
        for (Map.Entry<String, List<File>> group : byDay.entrySet()) {
            String day = group.getKey();
            Map<Uri, File> oldArchives = new HashMap<>(), oldFiles = new HashMap<>();
            File job = File.createTempFile("station-", ".work", files.workingDirectory());
            if (!job.delete() || !job.mkdir()) throw new IOException("Cannot create station workspace");
            try (DailyArchive archive = new DailyArchive(job, day)) {
                for (Map.Entry<String, Entry> entry : existing.entrySet()) {
                    if (!entry.getKey().matches(day + "-[0-9]{2,}\\.zip")) continue;
                    File local = download(resolver, entry.getValue().uri, job);
                    // Unrecognized or damaged archives stop cleanup for this day.
                    archive.merge(local);
                    oldArchives.put(entry.getValue().uri, local);
                }
                for (Map.Entry<String, Entry> entry : legacy.entrySet()) {
                    String name = entry.getKey();
                    if (!day.equals(publicDay(name)) || !(name.endsWith(".txt") || name.endsWith(".pdf"))) continue;
                    File local = download(resolver, entry.getValue().uri, job);
                    if (!ownedLegacy(local, name.endsWith(".pdf"))) continue;
                    String cleanName = name.substring(name.lastIndexOf('/') + 1);
                    if (cleanName.startsWith("祺语通-")) {
                        String privateName = cleanName.substring("祺语通-".length());
                        String base = exports.baseName(new File(privateName), occupied(existing, archive));
                        cleanName = base + ".txt";
                    }
                    File payload = name.endsWith(".txt") ? normalizeText(local, job) : local;
                    archive.add(cleanName, payload);
                    oldFiles.put(entry.getValue().uri, local);
                }
                Collections.sort(group.getValue());
                for (File record : group.getValue()) {
                    String base = exports.baseName(record, occupied(existing, archive));
                    archive.add(base + ".txt", exports.text(files, record));
                    archive.add(base + ".pdf", exports.pdf(files, record));
                }
                if (archive.isEmpty()) continue;
                File packed = archive.write();
                Uri current = null;
                for (Map.Entry<Uri, File> old : oldArchives.entrySet()) {
                    if (DailyArchive.same(packed, old.getValue())) { current = old.getKey(); break; }
                }
                if (current == null) {
                    int sequence = 1;
                    String name;
                    do { name = day + String.format(Locale.ROOT, "-%02d.zip", sequence++); }
                    while (existing.containsKey(name));
                    current = writeCopy(resolver, destination, packed, name, "application/zip");
                }
                // Verify the complete package before removing any public source or old package.
                if (!sameContents(resolver, current, packed)) throw new IOException("Archive verification failed");
                archived++;
                for (Map.Entry<Uri, File> old : oldFiles.entrySet()) {
                    try {
                        if (sameContents(resolver, old.getKey(), old.getValue())
                                && DocumentsContract.deleteDocument(resolver, old.getKey())) cleaned++;
                        else failed++;
                    } catch (IOException | RuntimeException e) { failed++; }
                }
                for (Map.Entry<Uri, File> old : oldArchives.entrySet()) {
                    if (current.equals(old.getKey())) continue;
                    try {
                        if (!sameContents(resolver, old.getKey(), old.getValue())
                                || !DocumentsContract.deleteDocument(resolver, old.getKey())) failed++;
                    } catch (IOException | RuntimeException e) { failed++; }
                }
            } catch (IOException | RuntimeException e) { failed++; }
            finally { removeJob(job); }
        }
        String message = "文件驿站 / 祺语通 · 已归档 " + archived + " 天，已整理 " + cleaned + " 个旧文件";
        return failed == 0 ? message : message + "，待重试 " + failed + " 项（原文件已保留）";
    }

    private static List<File> dayRecords(Map<String, List<File>> byDay, String day) {
        List<File> records = byDay.get(day);
        if (records == null) {
            records = new ArrayList<>();
            byDay.put(day, records);
        }
        return records;
    }

    private static java.util.Set<String> occupied(Map<String, Entry> existing, DailyArchive archive) {
        java.util.Set<String> names = new HashSet<>(existing.keySet());
        names.addAll(archive.names());
        return names;
    }

    private static String publicDay(String name) {
        String clean = name.substring(name.lastIndexOf('/') + 1);
        if (clean.matches("[0-9]{8}-[0-9]{2,}\\.(pdf|txt|zip)")) return clean.substring(0, 8);
        if (clean.matches("祺语通-[0-9]{13}-[0-9a-f-]{36}\\.txt")) {
            long time = Long.parseLong(clean.substring("祺语通-".length(), "祺语通-".length() + 13));
            return new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date(time));
        }
        return null;
    }

    private static boolean ownedLegacy(File file, boolean pdf) throws IOException {
        try (InputStream input = new java.io.FileInputStream(file)) {
            if (pdf) {
                byte[] expected = "%PDF-1.4\n%Qiyutong\n".getBytes(StandardCharsets.US_ASCII);
                for (byte value : expected) if (input.read() != (value & 255)) return false;
                return true;
            }
            try (java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(input, StandardCharsets.UTF_8))) {
                String first = reader.readLine();
                if (first == null || !"祺语通翻译记录".equals(first.replace("\ufeff", ""))) return false;
                boolean chinese = false, source = false;
                for (String line; (line = reader.readLine()) != null;) {
                    chinese |= "【中文译文】".equals(line);
                    source |= "【外文原文】".equals(line);
                }
                return chinese && source;
            }
        }
    }

    private static File normalizeText(File input, File directory) throws IOException {
        StringBuilder text = new StringBuilder();
        try (java.io.Reader reader = new java.io.InputStreamReader(new java.io.FileInputStream(input), StandardCharsets.UTF_8)) {
            char[] block = new char[4096];
            for (int count; (count = reader.read(block)) != -1;) text.append(block, 0, count);
        }
        String body = text.toString();
        if (body.startsWith("\ufeff")) body = body.substring(1);
        body = body.replace("\r\n", "\n").replace('\r', '\n');
        File output = File.createTempFile("text-", ".data", directory);
        try (OutputStream stream = new java.io.FileOutputStream(output)) {
            stream.write(("\ufeff" + body.replace("\n", "\r\n")).getBytes(StandardCharsets.UTF_8));
        }
        return output;
    }

    private static File download(ContentResolver resolver, Uri uri, File directory) throws IOException {
        File local = File.createTempFile("copy-", ".data", directory);
        try (InputStream input = resolver.openInputStream(uri); OutputStream out = new java.io.FileOutputStream(local)) {
            if (input == null) throw new IOException();
            byte[] block = new byte[8192];
            for (int count; (count = input.read(block)) != -1;) out.write(block, 0, count);
        }
        return local;
    }

    private static void removeJob(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) removeJob(child);
        file.delete();
    }

    private static Map<String,Entry> children(ContentResolver resolver, Uri tree, Uri parent) throws IOException {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent));
        String[] columns = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE};
        Map<String,Entry> found = new HashMap<>();
        try (Cursor cursor = resolver.query(children, columns, null, null, null)) {
            if (cursor == null) throw new IOException();
            while (cursor.moveToNext()) {
                Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0));
                String name = cursor.getString(1);
                if (!found.containsKey(name)) found.put(name, new Entry(uri, cursor.getString(2)));
            }
        }
        return found;
    }

    private static boolean sameContents(ContentResolver resolver, Uri copy, File record)
            throws IOException {
        try (InputStream source = new java.io.FileInputStream(record); InputStream remote = resolver.openInputStream(copy)) {
            if (remote == null) throw new IOException();
            DataInputStream saved = new DataInputStream(new BufferedInputStream(remote));
            byte[] first = new byte[8192], second = new byte[8192];
            for (int count; (count = source.read(first)) != -1;) {
                saved.readFully(second, 0, count);
                for (int i = 0; i < count; i++) if (first[i] != second[i]) return false;
            }
            return saved.read() == -1;
        } catch (EOFException e) {
            return false;
        }
    }

    private static Uri writeCopy(ContentResolver resolver, Uri folder, File record,
                                  String name, String mime) throws IOException {
        Uri temporary = DocumentsContract.createDocument(resolver, folder, mime,
            ".qiyutong-" + UUID.randomUUID() + ".zip");
        if (temporary == null) throw new IOException();
        Uri created = temporary;
        boolean done = false;
        try {
            try (InputStream source = new java.io.FileInputStream(record); OutputStream target = resolver.openOutputStream(temporary, "w")) {
                if (target == null) throw new IOException();
                byte[] bytes = new byte[8192];
                for (int count; (count = source.read(bytes)) != -1;) target.write(bytes, 0, count);
            }
            Uri renamed = DocumentsContract.renameDocument(resolver, temporary, name);
            if (renamed == null) throw new IOException();
            created = renamed;
            try (Cursor cursor = resolver.query(renamed, new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
                if (cursor == null || !cursor.moveToFirst() || !name.equals(cursor.getString(0))) throw new IOException();
            }
            if(!sameContents(resolver,renamed,record)) throw new IOException();
            done = true;
            return renamed;
        } finally {
            if (!done) {
                try { DocumentsContract.deleteDocument(resolver, created); }
                catch (IOException | RuntimeException ignored) { }
            }
        }
    }

    private static final class Entry {
        final Uri uri;
        final String type;

        Entry(Uri uri, String type) { this.uri = uri; this.type = type; }
    }
}
