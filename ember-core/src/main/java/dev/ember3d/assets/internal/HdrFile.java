package dev.ember3d.assets.internal;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * A picture with light brighter than white: a Radiance {@code .hdr} file, {@code 32-bit_rle_rgbe} with its first row at
 * the top (F3-154). Needs no OpenGL.
 */
public final class HdrFile {

    /** What cannot be read, in words. */
    public static final class Damaged extends Exception {
        private static final long serialVersionUID = 1L;

        Damaged(String message) {
            super(message);
        }
    }

    private static final int MOST = 16384;

    public final int width;
    public final int height;
    /** Four bytes a point, row after row from the top: red, green, blue and their common exponent. */
    private final byte[] rgbe;

    private HdrFile(int width, int height, byte[] rgbe) {
        this.width = width;
        this.height = height;
        this.rgbe = rgbe;
    }

    /** Red, green or blue (0 to 2) of a point, as light: 1 is white. */
    public float value(int x, int y, int channel) {
        int at = (y * width + x) * 4;
        int e = rgbe[at + 3] & 255;
        return e == 0 ? 0f : Math.scalb((rgbe[at + channel] & 255) + 0.5f, e - 136);
    }

    /** @throws Damaged with what is wrong with the file */
    public static HdrFile read(byte[] file) throws Damaged {
        return new Reader(file).read();
    }

    /** The file of a picture: three values a point, row after row from the top. */
    public static byte[] write(int width, int height, float[] rgb) {
        if (rgb.length != width * height * 3) {
            throw new IllegalArgumentException(rgb.length + " values for " + width + " x " + height + " points");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(width * height * 4 + 100);
        byte[] head = ("#?RADIANCE\nFORMAT=32-bit_rle_rgbe\n\n-Y " + height + " +X " + width + "\n")
                .getBytes(StandardCharsets.US_ASCII);
        out.write(head, 0, head.length);
        byte[] row = new byte[width * 4];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                put(rgb, (y * width + x) * 3, row, x, width);
            }
            if (width < 8 || width > 0x7fff) {   // too short or long for runs
                for (int x = 0; x < width; x++) {
                    for (int c = 0; c < 4; c++) {
                        out.write(row[c * width + x]);
                    }
                }
                continue;
            }
            out.write(2);
            out.write(2);
            out.write(width >> 8);
            out.write(width);
            for (int c = 0; c < 4; c++) {
                runs(row, c * width, width, out);
            }
        }
        return out.toByteArray();
    }

    /** One point into a row that has all reds first, then the greens, blues and exponents. */
    private static void put(float[] rgb, int from, byte[] row, int x, int width) {
        float most = 0f;
        for (int c = 0; c < 3; c++) {
            most = Math.max(most, rgb[from + c]);
        }
        if (!(most > 1e-32f)) {
            for (int c = 0; c < 4; c++) {
                row[c * width + x] = 0;
            }
            return;
        }
        int exponent = Math.min(127, Math.getExponent(Math.min(most, Float.MAX_VALUE)) + 1);
        for (int c = 0; c < 3; c++) {
            float v = Math.scalb(Math.max(0f, rgb[from + c]), 8 - exponent);
            row[c * width + x] = (byte) Math.min(255, (int) v);
        }
        row[3 * width + x] = (byte) (exponent + 128);
    }

    private static void runs(byte[] row, int from, int count, ByteArrayOutputStream out) {
        int end = from + count;
        int at = from;
        while (at < end) {
            int same = same(row, at, end);
            if (same >= 4) {
                out.write(128 + same);
                out.write(row[at]);
                at += same;
                continue;
            }
            int start = at;
            while (at < end && at - start < 128 && same(row, at, end) < 4) {
                at++;
            }
            out.write(at - start);
            out.write(row, start, at - start);
        }
    }

    private static int same(byte[] row, int at, int end) {
        int n = 1;
        while (n < 127 && at + n < end && row[at + n] == row[at]) {
            n++;
        }
        return n;
    }

    private static final class Reader {
        private final byte[] file;
        private int at;

        Reader(byte[] file) {
            this.file = file;
        }

        HdrFile read() throws Damaged {
            String first = line();
            if (!first.startsWith("#?")) {
                throw new Damaged("it is no Radiance picture");
            }
            String line = line();
            while (!line.isEmpty()) {
                if (line.startsWith("FORMAT=") && !line.equals("FORMAT=32-bit_rle_rgbe")) {
                    throw new Damaged("its " + line + " is not read, only 32-bit_rle_rgbe");
                }
                line = line();
            }
            String size = line();
            String[] words = size.trim().split("\\s+");
            if (words.length != 4 || !words[0].equals("-Y") || !words[2].equals("+X")) {
                throw new Damaged("its size is \"" + size + "\"; only \"-Y height +X width\" is read");
            }
            int height = number(words[1], size);
            int width = number(words[3], size);
            byte[] all = new byte[width * height * 4];
            for (int y = 0; y < height; y++) {
                row(all, y * width * 4, width, y);
            }
            return new HdrFile(width, height, all);
        }

        private int number(String word, String size) throws Damaged {
            try {
                int n = Integer.parseInt(word);
                if (n > 0 && n <= MOST) {
                    return n;
                }
            } catch (NumberFormatException e) {
                // said below
            }
            throw new Damaged("its size is \"" + size + "\"; each side must be 1 to " + MOST);
        }

        private void row(byte[] all, int to, int width, int y) throws Damaged {
            boolean runs = width >= 8 && width <= 0x7fff && at + 4 <= file.length && file[at] == 2
                    && file[at + 1] == 2 && file[at + 2] >= 0;
            if (!runs) {
                int bytes = width * 4;
                if (at + bytes > file.length) {
                    throw ends(y);
                }
                for (int x = 0; x < width; x++) {
                    int p = at + x * 4;
                    if (file[p] == 1 && file[p + 1] == 1 && file[p + 2] == 1 && file[p + 3] != 0) {
                        throw new Damaged("its runs are of the old kind, which is not read; save it anew");
                    }
                }
                System.arraycopy(file, at, all, to, bytes);
                at += bytes;
                return;
            }
            if (((file[at + 2] & 255) << 8 | file[at + 3] & 255) != width) {
                throw new Damaged("row " + y + " has another width");
            }
            at += 4;
            for (int c = 0; c < 4; c++) {
                int x = 0;
                while (x < width) {
                    int n = next(y);
                    boolean same = n > 128;
                    n = same ? n - 128 : n;
                    if (n == 0 || x + n > width) {
                        throw new Damaged("row " + y + " is longer than the picture is wide");
                    }
                    int value = same ? next(y) : 0;
                    for (int i = 0; i < n; i++) {
                        all[to + (x + i) * 4 + c] = (byte) (same ? value : next(y));
                    }
                    x += n;
                }
            }
        }

        private int next(int y) throws Damaged {
            if (at >= file.length) {
                throw ends(y);
            }
            return file[at++] & 255;
        }

        private static Damaged ends(int y) {
            return new Damaged("it ends in row " + y);
        }

        private String line() throws Damaged {
            int start = at;
            while (at < file.length && file[at] != '\n') {
                at++;
                if (at - start > 1000) {
                    throw new Damaged("it is no Radiance picture");
                }
            }
            if (at >= file.length) {
                throw new Damaged("it ends in its first lines");
            }
            String line = new String(file, start, at - start, StandardCharsets.US_ASCII);
            at++;
            return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
        }
    }
}
