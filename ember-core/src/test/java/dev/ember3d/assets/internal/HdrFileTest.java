package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Reading and writing of Radiance pictures (F3-154). */
class HdrFileTest {

    private static final String HEAD = "#?RADIANCE\n# made by hand\nFORMAT=32-bit_rle_rgbe\n\n";

    private static byte[] file(String head, int... bytes) {
        byte[] first = head.getBytes(StandardCharsets.US_ASCII);
        byte[] all = Arrays.copyOf(first, first.length + bytes.length);
        for (int i = 0; i < bytes.length; i++) {
            all[first.length + i] = (byte) bytes[i];
        }
        return all;
    }

    @Test
    void whatIsWrittenIsRead() throws HdrFile.Damaged {
        int width = 300;   // rows with runs, long ones too
        float[] rgb = new float[width * 5 * 3];
        for (int i = 0; i < rgb.length; i++) {
            int x = i / 3 % width;
            rgb[i] = x < 200 ? 0.5f : x < 210 ? 0f : (float) Math.pow(1.03, i % 700) * (1 + i % 3);
        }
        byte[] file = HdrFile.write(width, 5, rgb);
        HdrFile read = HdrFile.read(file);
        assertThat(read.width).isEqualTo(width);
        assertThat(read.height).isEqualTo(5);
        for (int i = 0; i < rgb.length; i++) {
            int p = i / 3;
            float most = Math.max(rgb[p * 3], Math.max(rgb[p * 3 + 1], rgb[p * 3 + 2]));
            assertThat(read.value(p % width, p / width, i % 3)).isCloseTo(rgb[i], within(most / 128f));
        }
        assertThat(file.length).isLessThan(width * 5 * 4 / 2);
        // a second time nothing gets lost: an editor's file stays the same
        float[] again = new float[rgb.length];
        for (int i = 0; i < again.length; i++) {
            again[i] = read.value(i / 3 % width, i / 3 / width, i % 3);
        }
        assertThat(HdrFile.write(width, 5, again)).isEqualTo(file);
    }

    @Test
    void readsPointsWithoutRuns() throws HdrFile.Damaged {
        HdrFile read = HdrFile.read(file(HEAD + "-Y 1 +X 2\n", 128, 64, 0, 129, 128, 128, 128, 136));
        assertThat(read.value(0, 0, 0)).isCloseTo(1f, within(0.01f));
        assertThat(read.value(0, 0, 1)).isCloseTo(0.5f, within(0.01f));
        assertThat(read.value(1, 0, 2)).isCloseTo(128f, within(1f));
    }

    @Test
    void saysWhatIsWrong() {
        assertProblem(file("GIF89a\n"), "no Radiance picture");
        assertProblem(file(HEAD + "-Y 1 +X 2"), "ends in its first lines");
        assertProblem(file("#?RADIANCE\nFORMAT=32-bit_rle_xyze\n\n-Y 1 +X 1\n", 1, 2, 3, 4), "xyze");
        assertProblem(file(HEAD + "+Y 1 +X 2\n"), "+Y 1 +X 2");
        assertProblem(file(HEAD + "-Y 0 +X 2\n"), "1 to");
        assertProblem(file(HEAD + "-Y 99999999999 +X 2\n"), "1 to");
        assertProblem(file(HEAD + "-Y 2 +X 1\n", 1, 2, 3, 4), "ends in row 1");
        assertProblem(file(HEAD + "-Y 1 +X 9\n", 2, 2, 0, 8), "another width");
        assertProblem(file(HEAD + "-Y 1 +X 9\n", 2, 2, 0, 9, 138, 7), "longer than the picture is wide");
    }

    @Test
    void anyCutIsNoticed() {
        byte[] whole = HdrFile.write(16, 4, new float[16 * 4 * 3]);
        for (int length = 0; length < whole.length; length++) {
            byte[] cut = Arrays.copyOf(whole, length);
            assertThatThrownBy(() -> HdrFile.read(cut)).isInstanceOf(HdrFile.Damaged.class);
        }
    }

    @Test
    void packsForTheGraphicsCard() {
        for (float[] c : new float[][] {{1f, 0.5f, 0.25f}, {0.999f, 0f, 0f}, {30f, 2f, 0.1f}, {1e-6f, 0f, 0f},
            {1e9f, 0f, 1f}}) {
            int bits = HdrData.packed(c[0], c[1], c[2]);
            float scale = (float) Math.pow(2, (bits >>> 27) - 24);
            float most = Math.min(65408f, c[0]);
            assertThat((bits & 511) * scale).isCloseTo(most, within(most / 250f + 1e-7f));
            assertThat((bits >> 9 & 511) * scale).isCloseTo(c[1], within(most / 250f + 1e-7f));
            assertThat((bits >> 18 & 511) * scale).isCloseTo(c[2], within(most / 250f + 1e-7f));
        }
        assertThat(HdrData.packed(0f, 0f, 0f)).isZero();
    }

    private static void assertProblem(byte[] file, String words) {
        assertThatThrownBy(() -> HdrFile.read(file)).isInstanceOf(HdrFile.Damaged.class).hasMessageContaining(words);
    }
}
