package dev.ember3d.devtools.internal.editor;

import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Heights as a greyscale picture (F3-114): PNG with 8 or 16 bits, or RAW, which is a square of 16-bit numbers, the low
 * byte first. libGDX reads no 16-bit PNG, so this uses the computer's Java.
 *
 * @param grey 0 to 1, row by row
 */
record HeightPicture(int width, int height, float[] grey) {

    /** @throws IOException saying what is wrong with it */
    static HeightPicture read(String name, byte[] file) throws IOException {
        if (name.toLowerCase(Locale.ROOT).endsWith(".png")) {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(file));
            if (image == null) {
                throw new IOException(name + " is no PNG picture");
            }
            Raster raster = image.getRaster();
            boolean indexed = image.getColorModel() instanceof java.awt.image.IndexColorModel;
            float most = (1L << raster.getSampleModel().getSampleSize(0)) - 1;
            HeightPicture out = new HeightPicture(image.getWidth(), image.getHeight(),
                    new float[image.getWidth() * image.getHeight()]);
            for (int i = 0; i < out.grey.length; i++) {
                int x = i % out.width;
                int y = i / out.width;
                out.grey[i] = indexed ? (image.getRGB(x, y) >> 8 & 0xff) / 255f : raster.getSample(x, y, 0) / most;
            }
            return out;
        }
        int side = (int) Math.round(Math.sqrt(file.length / 2.0));
        if (side < 2 || (long) side * side * 2 != file.length) {
            throw new IOException(name + " is neither a PNG nor a square of 16-bit heights");
        }
        HeightPicture out = new HeightPicture(side, side, new float[side * side]);
        for (int i = 0; i < out.grey.length; i++) {
            out.grey[i] = (file[2 * i] & 0xff | (file[2 * i + 1] & 0xff) << 8) / 65_535f;
        }
        return out;
    }

    /** A terrain's heights over its whole range. */
    static HeightPicture of(TerrainState state) {
        HeightPicture out = new HeightPicture(state.cellsX + 1, state.cellsZ + 1,
                new float[(state.cellsX + 1) * (state.cellsZ + 1)]);
        for (int i = 0; i < out.grey.length; i++) {
            out.grey[i] = (state.height(i % out.width, i / out.width) - state.low) / (state.high - state.low);
        }
        return out;
    }

    /** As a file: PNG with 16 bits, or RAW when the name does not end in .png. */
    byte[] write(String name) throws IOException {
        if (!name.toLowerCase(Locale.ROOT).endsWith(".png")) {
            if (width != height) {
                throw new IOException("RAW needs a square terrain; write a .png");
            }
            byte[] out = new byte[grey.length * 2];
            for (int i = 0; i < grey.length; i++) {
                int raw = Math.round(grey[i] * 65_535f);
                out[2 * i] = (byte) raw;
                out[2 * i + 1] = (byte) (raw >> 8);
            }
            return out;
        }
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_USHORT_GRAY);
        for (int i = 0; i < grey.length; i++) {
            image.getRaster().setSample(i % width, i / width, 0, Math.round(grey[i] * 65_535f));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** Between its points. @param u across, 0 to 1 @param v down */
    float at(float u, float v) {
        float fx = Math.max(0f, Math.min(1f, u)) * (width - 1);
        float fy = Math.max(0f, Math.min(1f, v)) * (height - 1);
        int x = Math.min(width - 2, (int) fx);
        int y = Math.min(height - 2, (int) fy);
        if (x < 0 || y < 0) {
            return grey[0];
        }
        float tx = fx - x;
        float ty = fy - y;
        int i = y * width + x;
        return (grey[i] * (1f - tx) + grey[i + 1] * tx) * (1f - ty)
                + (grey[i + width] * (1f - tx) + grey[i + width + 1] * tx) * ty;
    }

    /** All heights of a terrain from it, black at {@code from} metres and white at {@code to}. */
    TerrainState over(TerrainState state, float from, float to) {
        TerrainState.Painter out = state.paint();
        for (int z = 0; z <= state.cellsZ; z++) {
            for (int x = 0; x <= state.cellsX; x++) {
                out.height(x, z, from + (to - from) * at((float) x / state.cellsX, (float) z / state.cellsZ));
            }
        }
        return out.done();
    }
}
