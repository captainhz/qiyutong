package com.babeltower.app;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** An archive is recognized by its marker and every entry is verified before adoption. */
final class DailyArchive implements Closeable {
    private static final byte[] MARKER = "Qiyutong daily archive v1\n".getBytes(StandardCharsets.US_ASCII);
    private static final String MARKER_NAME = ".qiyutong-archive";
    private final File workspace;
    private final Map<String, File> entries = new TreeMap<>();
    private final String day;

    DailyArchive(File parent, String day) throws IOException {
        this.day = day;
        workspace = File.createTempFile("archive-", ".work", parent);
        if (!workspace.delete() || !workspace.mkdir()) throw new IOException("Cannot create archive workspace");
    }

    static boolean same(File first, File second) throws IOException {
        if (first.length() != second.length()) return false;
        try (InputStream a = new BufferedInputStream(new FileInputStream(first));
             InputStream b = new BufferedInputStream(new FileInputStream(second))) {
            for (int value; (value = a.read()) >= 0;) if (value != b.read()) return false;
            return b.read() == -1;
        }
    }

    void add(String name, File file) throws IOException {
        if (!name.matches(day + "-[0-9]{2,}\\.(pdf|txt)")) throw new IOException("Invalid archive entry");
        File existing = entries.get(name);
        if (existing != null && !same(existing, file)) throw new IOException("Conflicting archive entry");
        entries.put(name, file);
    }

    void merge(File file) throws IOException {
        try (ZipFile zip = new ZipFile(file)) {
            ZipEntry marker = zip.getEntry(MARKER_NAME);
            if (marker == null || marker.getSize() != MARKER.length) throw new IOException("Unknown archive");
            try (InputStream input = zip.getInputStream(marker)) {
                for (byte value : MARKER) if (input.read() != (value & 255)) throw new IOException("Unknown archive");
                if (input.read() != -1) throw new IOException("Unknown archive");
            }
            Set<String> names = new HashSet<>();
            for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements();) {
                ZipEntry entry = all.nextElement();
                if (!names.add(entry.getName())) throw new IOException("Repeated archive entry");
                if (MARKER_NAME.equals(entry.getName())) continue;
                if (!entry.getName().matches(day + "-[0-9]{2,}\\.(pdf|txt)")) throw new IOException("Unknown archive entry");
                File extracted = File.createTempFile("entry-", ".data", workspace);
                CRC32 crc = new CRC32();
                long size = 0;
                try (InputStream input = zip.getInputStream(entry);
                     OutputStream out = new BufferedOutputStream(new FileOutputStream(extracted))) {
                    byte[] buffer = new byte[8192];
                    for (int count; (count = input.read(buffer)) != -1;) {
                        size += count;
                        out.write(buffer, 0, count);
                        crc.update(buffer, 0, count);
                    }
                }
                if (entry.getSize() != size || entry.getCrc() != crc.getValue()) throw new IOException("Corrupt archive entry");
                add(entry.getName(), extracted);
            }
        }
    }

    Set<String> names() { return entries.keySet(); }
    boolean isEmpty() { return entries.isEmpty(); }

    File write() throws IOException {
        File output = new File(workspace, "daily.zip");
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(output)))) {
            put(zip, MARKER_NAME, new ByteArrayInputStream(MARKER));
            for (Map.Entry<String, File> entry : entries.entrySet()) {
                put(zip, entry.getKey(), new FileInputStream(entry.getValue()));
            }
        }
        return output;
    }

    private static void put(ZipOutputStream zip, String name, InputStream input) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0);
        zip.putNextEntry(entry);
        try (InputStream source = input) {
            byte[] buffer = new byte[8192];
            for (int count; (count = source.read(buffer)) != -1;) zip.write(buffer, 0, count);
        }
        zip.closeEntry();
    }

    @Override public void close() { remove(workspace); }
    private static void remove(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) remove(child);
        file.delete();
    }
}
