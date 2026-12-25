package dev.ember3d.assets.internal;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * A picture as the graphics card keeps it, with its small copies, in a KTX 1 file (F3-160): BC7 for colours and BC5 for
 * the two values of a normal, 16 bytes for each block of 4 x 4 points. The importer writes it beside the picture that it
 * was made of, and {@link SurfaceData} reads it.
 */
public final class KtxFile {

    /** {@code GL_COMPRESSED_RGBA_BPTC_UNORM}. */
    public static final int BC7 = 0x8E8C;
    /** {@code GL_COMPRESSED_RG_RGTC2}. */
    public static final int BC5 = 0x8DBD;
    static final int BLOCK = 16;

    private static final byte[] MAGIC = {(byte) 0xAB, 'K', 'T', 'X', ' ', '1', '1', (byte) 0xBB, '\r', '\n', 0x1A, '\n'};
    private static final int ENDIANNESS = 0x04030201;
    private static final int HEADER = 64;
    private static final int GL_RG = 0x8227;
    private static final int GL_RGBA = 0x1908;
    private static final String SOURCE = "emberSource";

    public final int format;
    public final int width;
    public final int height;
    /** How many bytes the picture's file had; a file of another length is a newer one. */
    public final long source;
    /** The blocks of each copy, the whole picture first, each half as wide and high as the one before. */
    public final List<byte[]> levels;

    public KtxFile(int format, int width, int height, long source, List<byte[]> levels) {
        this.format = format;
        this.width = width;
        this.height = height;
        this.source = source;
        this.levels = List.copyOf(levels);
    }

    /** The bytes of a copy of this size. */
    public static int bytes(int width, int height) {
        return (width + 3) / 4 * ((height + 3) / 4) * BLOCK;
    }

    /** The name of the file beside a picture: {@code brick_Color.png} has {@code brick_Color.ktx}. */
    public static String beside(String picture) {
        return picture.substring(0, picture.lastIndexOf('.')) + ".ktx";
    }

    public byte[] write() {
        byte[] keyValue = (SOURCE + "\0" + source + "\0").getBytes(StandardCharsets.US_ASCII);
        int padded = keyValue.length + 3 & ~3;
        ByteBuffer head = ByteBuffer.allocate(HEADER + 4 + padded).order(ByteOrder.LITTLE_ENDIAN);
        head.put(MAGIC).putInt(ENDIANNESS).putInt(0).putInt(1).putInt(0).putInt(format)
                .putInt(format == BC5 ? GL_RG : GL_RGBA).putInt(width).putInt(height).putInt(0).putInt(0).putInt(1)
                .putInt(levels.size()).putInt(4 + padded).putInt(keyValue.length).put(keyValue);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(out)) {
            data.write(head.array());
            for (byte[] level : levels) {
                data.writeInt(Integer.reverseBytes(level.length));
                data.write(level);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);   // memory does not fail
        }
        return out.toByteArray();
    }

    /** @throws IllegalArgumentException saying what is wrong with it */
    public static KtxFile read(byte[] bytes) {
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (bytes.length < HEADER) {
            throw new IllegalArgumentException("it ends too early");
        }
        for (byte b : MAGIC) {
            if (in.get() != b) {
                throw new IllegalArgumentException("it is no KTX file");
            }
        }
        if (in.getInt() != ENDIANNESS) {
            throw new IllegalArgumentException("its numbers are written the other way round");
        }
        in.position(28);
        int format = in.getInt();
        in.position(36);
        int width = in.getInt();
        int height = in.getInt();
        in.position(56);
        int count = in.getInt();
        int more = in.getInt();
        if (format != BC7 && format != BC5) {
            throw new IllegalArgumentException("it is neither BC7 nor BC5");
        }
        if (width < 1 || height < 1 || width > 16384 || height > 16384 || count < 1 || count > 15 || more < 0
                || more > bytes.length - HEADER) {
            throw new IllegalArgumentException("its sizes make no sense");
        }
        long source = source(new String(bytes, HEADER, more, StandardCharsets.US_ASCII));
        in.position(HEADER + more);
        byte[][] levels = new byte[count][];
        for (int i = 0; i < count; i++) {
            int size = bytes(Math.max(1, width >> i), Math.max(1, height >> i));
            if (in.remaining() < 4 + size || in.getInt() != size) {
                throw new IllegalArgumentException("copy " + i + " is cut off");
            }
            levels[i] = new byte[size];
            in.get(levels[i]);
        }
        return new KtxFile(format, width, height, source, List.of(levels));
    }

    private static long source(String keyValue) {
        int at = keyValue.indexOf(SOURCE);
        int end = at < 0 ? -1 : keyValue.indexOf('\0', at + SOURCE.length() + 1);
        try {
            return end < 0 ? -1L : Long.parseLong(keyValue.substring(at + SOURCE.length() + 1, end));
        } catch (NumberFormatException e) {
            return -1L;
        }
    }
}
