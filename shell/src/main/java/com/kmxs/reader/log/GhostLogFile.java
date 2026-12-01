package com.kmxs.reader.log;

import android.content.Context;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Appends one line per call: HH:mm:ss [tag] [content]
 */
public final class GhostLogFile implements GhostLog {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH:mm:ss");
    private static final long MAX_BYTES = 4L * 1024L * 1024L;
    private static final long KEEP_MS = 4L * 24L * 60L * 60L * 1000L;

    private final File dir;
    private final ExecutorService writer;
    private File file;
    private BufferedWriter out;

    public GhostLogFile(Context context) {
        File dir = context.getExternalFilesDir(null);
        if (dir == null) {
            dir = context.getFilesDir();
        }
        this.dir = dir;
        this.file = nextFile();
        deleteExpired();
        this.writer = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "ghost-log");
            thread.setDaemon(true);
            return thread;
        });
    }

    public File file() {
        return file;
    }

    @Override
    public void message(String tag, String message) {
        write(tag, message);
    }

    @Override
    public void error(String message) {
        write("error", message);
    }

    private void write(String tag, String content) {
        String line = LocalTime.now().format(TIME)
                + " [" + oneLine(tag) + "] [" + oneLine(content) + "]\n";
        writer.execute(() -> append(line));
    }

    private void append(String line) {
        try {
            rotateIfNeeded();
            if (out == null) {
                out = new BufferedWriter(new OutputStreamWriter(
                        new FileOutputStream(file, true), StandardCharsets.UTF_8));
            }
            out.write(line);
            out.flush();
        } catch (IOException ignored) {
            closeQuietly();
        }
    }

    private void rotateIfNeeded() {
        if (!file.exists() || file.length() < MAX_BYTES) {
            return;
        }
        closeQuietly();
        file = nextFile();
        deleteExpired();
    }

    private void deleteExpired() {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - KEEP_MS;
        for (File child : children) {
            if (!child.isFile() || child.equals(file)) {
                continue;
            }
            long modified = child.lastModified();
            if (modified > 0 && modified < cutoff) {
                child.delete();
            }
        }
    }

    private File nextFile() {
        String prefix = LocalDateTime.now().format(DAY_TIME);
        String fileName = prefix + ".txt";
        File next = new File(dir, fileName);
        int stamp = 0;
        while (next.exists()) {
            stamp++;
            fileName = prefix + "_" + stamp + ".txt";
            next = new File(dir, fileName);
        }
        return next;
    }

    private void closeQuietly() {
        if (out == null) {
            return;
        }
        try {
            out.close();
        } catch (IOException ignored) {
        }
        out = null;
    }

    private static String oneLine(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        return value.replace('\r', ' ').replace('\n', ' ');
    }
}
