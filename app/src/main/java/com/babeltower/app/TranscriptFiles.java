package com.babeltower.app;

import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.*;

final class TranscriptFiles {
    private static final String RECORD_NAME = "[0-9]{13}-[0-9a-f-]{36}\\.txt";
    private final File directory;

    TranscriptFiles(File filesDir) { directory = new File(filesDir, "transcripts"); }
    File workingDirectory() { return directory.getParentFile(); }
    RecordExports exports() { return new RecordExports(directory.getParentFile()); }

    void save(TranscriptSession session) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs() && !directory.isDirectory()) throw new IOException();
        AtomicFile file = new AtomicFile(new File(directory, session.fileName));
        FileOutputStream out = file.startWrite();
        try {
            Writer text = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
            text.write("祺语通翻译记录\n");
            text.write(date(session.startedAt) + "\n" + session.engine + "\n");
            if (session.limited()) text.write("本次记录达到长度上限，后续文字可能未保存。\n");
            text.write("\n【中文译文】\n");
            text.write(session.translated());
            text.write("\n\n【外文原文】\n");
            text.write(session.original());
            text.write("\n");
            text.flush();
            out.getFD().sync();
            file.finishWrite(out);
            if (!file.getBaseFile().isFile()) throw new IOException();
        } catch (IOException | RuntimeException e) {
            file.failWrite(out);
            throw e;
        }
    }

    List<File> search(String query) throws IOException {
        if (!directory.exists()) return Collections.emptyList();
        File[] files = directory.listFiles((dir, name) -> name.matches(RECORD_NAME));
        if (files == null) throw new IOException();
        Arrays.sort(files, Collections.reverseOrder());
        String term = query.trim().toLowerCase(Locale.ROOT);
        List<File> matches = new ArrayList<>();
        for (File file : files) {
            if (term.isEmpty() || contains(file, term)) matches.add(file);
        }
        return matches;
    }

    boolean contains(File file, String term) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(open(file), StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                if (line.toLowerCase(Locale.ROOT).contains(term)) return true;
            }
        }
        return false;
    }

    File named(String name) {
        return name != null && name.matches(RECORD_NAME) ? new File(directory, name) : null;
    }

    void delete(File file) throws IOException {
        new AtomicFile(file).delete();
        if (file.exists() || new File(file.getPath() + ".bak").exists()
                || new File(file.getPath() + ".new").exists()) throw new IOException("Record still exists");
    }

    InputStream open(File file) throws IOException { return new AtomicFile(file).openRead(); }

    String read(File file) throws IOException {
        try (Reader reader = new InputStreamReader(open(file), StandardCharsets.UTF_8)) {
            StringBuilder text = new StringBuilder();
            char[] block = new char[4096];
            for (int count; (count = reader.read(block)) != -1;) text.append(block, 0, count);
            return text.toString();
        }
    }

    static String date(long time) { return DateFormat.getDateTimeInstance().format(new Date(time)); }
    static long time(File file) { return Long.parseLong(file.getName().substring(0, 13)); }
}
