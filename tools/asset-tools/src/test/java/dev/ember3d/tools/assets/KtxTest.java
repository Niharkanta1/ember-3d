package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.assets.internal.KtxFile;
import dev.ember3d.assets.internal.TextureSets;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pictures in blocks: how far they are from the source (F3-160), and that broken files are named. */
class KtxTest {

    private static final int SIZE = 256;

    @Test
    void coloursAreNearTheSource() {
        BufferedImage source = surface(false);
        KtxFile file = TexturePacker.pack(source, TextureSets.Use.COLOR, 5);
        double error = error(file, source, 3);
        System.out.printf("BC7: %.2f of 255%n", error);
        assertThat(error).as("root of the mean square, of 255").isLessThan(3.0);
    }

    @Test
    void normalsAreNearTheSource() {
        BufferedImage source = surface(true);
        KtxFile file = TexturePacker.pack(source, TextureSets.Use.NORMAL, 5);
        double error = error(file, source, 2);
        System.out.printf("BC5: %.2f of 255%n", error);
        assertThat(error).isLessThan(1.5);
    }

    @Test
    void oneColourStaysThatColour() {
        for (int rgb : new int[] {0x000000, 0xffffff, 0x336699, 0x010203}) {
            BufferedImage one = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
            for (int i = 0; i < 16; i++) {
                one.setRGB(i & 3, i >> 2, rgb);
            }
            float[] back = TextureBlocks.readBc7(TexturePacker.pack(one, TextureSets.Use.ORM, 0).levels.get(0), 0);
            for (int i = 0; i < 16; i++) {
                assertThat(back[i * 4 + 3]).as("opaque").isEqualTo(255f);
                for (int c = 0; c < 3; c++) {
                    assertThat(Math.abs(back[i * 4 + c] - (rgb >> 16 - c * 8 & 255))).isLessThanOrEqualTo(1f);
                }
            }
        }
    }

    @Test
    void aFileIsReadAsItWasWritten() {
        KtxFile file = TexturePacker.pack(surface(false), TextureSets.Use.COLOR, 123456789L);
        KtxFile back = KtxFile.read(file.write());
        assertThat(List.of(back.format, back.width, back.height, back.source))
                .isEqualTo(List.of(KtxFile.BC7, SIZE, SIZE, 123456789L));
        assertThat(back.levels).hasSameSizeAs(file.levels);
        for (int i = 0; i < back.levels.size(); i++) {
            assertThat(back.levels.get(i)).isEqualTo(file.levels.get(i));
        }
    }

    @Test
    void aBrokenFileIsNamed() {
        byte[] good = TexturePacker.pack(surface(false), TextureSets.Use.COLOR, 1).write();
        assertThatThrownBy(() -> KtxFile.read(new byte[100])).hasMessage("it is no KTX file");
        assertThatThrownBy(() -> KtxFile.read(Arrays.copyOf(good, good.length / 2))).hasMessage("copy 0 is cut off");
        assertThatThrownBy(() -> KtxFile.read(new byte[3])).hasMessage("it ends too early");
    }

    @Test
    void aLargeSetTakesTwelveMegabytes() {
        long bytes = 0;
        for (TextureSets.Use use : List.of(TextureSets.Use.COLOR, TextureSets.Use.NORMAL, TextureSets.Use.ORM)) {
            KtxFile file = TexturePacker.pack(new BufferedImage(2048, 2048, BufferedImage.TYPE_INT_RGB), use, 0);
            bytes += file.levels.stream().mapToLong(l -> l.length).sum();
        }
        assertThat(bytes / 1048576.0).isLessThan(12.01);
    }

    private static double error(KtxFile file, BufferedImage source, int channels) {
        double sum = 0;
        for (int by = 0; by < SIZE / 4; by++) {
            for (int bx = 0; bx < SIZE / 4; bx++) {
                int at = (by * SIZE / 4 + bx) * 16;
                float[] p = channels == 2 ? TextureBlocks.readBc5(file.levels.get(0), at)
                        : TextureBlocks.readBc7(file.levels.get(0), at);
                for (int i = 0; i < 16; i++) {
                    int rgb = source.getRGB(bx * 4 + (i & 3), by * 4 + (i >> 2));
                    for (int c = 0; c < channels; c++) {
                        double d = p[i * 4 + c] - (rgb >> 16 - c * 8 & 255);
                        sum += d * d;
                    }
                }
            }
        }
        return Math.sqrt(sum / (SIZE * SIZE * channels));
    }

    /** Bricks with grain, or how they face. */
    private static BufferedImage surface(boolean normals) {
        BufferedImage out = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        java.util.Random random = new java.util.Random(7);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int row = y / 32;
                int in = (x + row % 2 * 32) % 64;
                boolean joint = y % 32 < 3 || in < 3;
                double grain = random.nextGaussian() * 6;
                if (normals) {
                    double nx = Math.sin(x * 0.15) * 0.4 + grain / 200 + (in < 4 ? 0.4 : 0);
                    double ny = Math.cos(y * 0.11) * 0.4 + grain / 200;
                    double l = Math.sqrt(nx * nx + ny * ny + 1);
                    out.setRGB(x, y, value(nx / l * 127.5 + 127.5) << 16 | value(ny / l * 127.5 + 127.5) << 8
                            | value(1 / l * 127.5 + 127.5));
                } else {
                    double[] c = joint ? new double[] {150, 145, 138} : new double[] {140 + row * 4, 66, 48};
                    out.setRGB(x, y, value(c[0] + grain) << 16 | value(c[1] + grain) << 8 | value(c[2] + grain));
                }
            }
        }
        return out;
    }

    private static int value(double v) {
        return (int) Math.round(Math.max(0, Math.min(255, v)));
    }
}
