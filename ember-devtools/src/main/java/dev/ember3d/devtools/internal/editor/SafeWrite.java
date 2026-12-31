package dev.ember3d.devtools.internal.editor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Writes a file whole or not at all (F3-103): beside the old one first, which it then takes the place of. */
final class SafeWrite {

    static final String PART = ".part";
    private static final int TRIES = 10;

    private SafeWrite() {
    }

    /** @throws IOException when it cannot be written; the old file is as it was then */
    static void write(Path file, String text) throws IOException {
        write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /** @throws IOException when it cannot be written; the old file is as it was then */
    static void write(Path file, byte[] content) throws IOException {
        Files.createDirectories(file.getParent());
        Path part = file.resolveSibling(file.getFileName() + PART);
        try {
            part(part, content);
            swap(part, file);
        } finally {
            Files.deleteIfExists(part);
        }
    }

    /**
     * Writes several files that belong together: all of them beside the old ones first, and only then in their place.
     *
     * @throws IOException when one cannot be written; the old files are as they were then
     */
    static void writeAll(Map<Path, byte[]> files) throws IOException {
        List<Path> done = new ArrayList<>();
        Map<Path, byte[]> old = new HashMap<>();
        try {
            for (Map.Entry<Path, byte[]> each : files.entrySet()) {
                Path file = each.getKey();
                Files.createDirectories(file.getParent());
                part(file.resolveSibling(file.getFileName() + PART), each.getValue());
                if (Files.exists(file)) {
                    old.put(file, Files.readAllBytes(file));
                }
            }
            for (Path file : files.keySet()) {
                swap(file.resolveSibling(file.getFileName() + PART), file);
                done.add(file);
            }
        } catch (IOException e) {
            for (Path file : done) {
                if (old.containsKey(file)) {
                    write(file, old.get(file));
                } else {
                    Files.deleteIfExists(file);
                }
            }
            throw e;
        } finally {
            for (Path file : files.keySet()) {
                Files.deleteIfExists(file.resolveSibling(file.getFileName() + PART));
            }
        }
    }

    private static void part(Path part, byte[] content) throws IOException {
        try (FileChannel out = FileChannel.open(part, StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer bytes = ByteBuffer.wrap(content);
            while (bytes.hasRemaining()) {
                out.write(bytes);
            }
            out.force(true);   // on the disk before the old file goes
        }
    }

    /** Windows refuses while another program, such as a virus scanner, reads the file: for a moment only. */
    private static void swap(Path part, Path file) throws IOException {
        for (int i = 1; ; i++) {
            try {
                Files.move(part, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                if (i == TRIES || Files.isDirectory(file)) {
                    throw e;
                }
                try {
                    Thread.sleep(20);
                } catch (InterruptedException stop) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }
}
