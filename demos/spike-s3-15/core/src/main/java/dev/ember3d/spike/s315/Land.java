package dev.ember3d.spike.s315;

import com.badlogic.gdx.files.FileHandle;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlantData;
import java.io.File;
import java.io.IOException;
import java.util.Random;

/** A land made of sines, cut into files of one piece each. */
final class Land {

    final int size;
    final int piece;
    final int across;
    /** The land's smallest x and z. */
    final float corner;
    private final File folder;

    Land(int size, int piece) {
        this.size = size;
        this.piece = piece;
        across = size / piece;
        corner = -size / 2f;
        folder = new File(SpikeDemo.folder, "land-" + size + "-" + piece);
    }

    static float height(double x, double z) {
        double h = 16 * Math.sin(x * 0.0071 + 0.6) * Math.cos(z * 0.0063) + 7 * Math.sin(x * 0.019 + z * 0.013)
                + 2 * Math.sin(x * 0.053 - z * 0.047) + 0.5 * Math.sin(x * 0.17) * Math.sin(z * 0.15);
        return (float) h;
    }

    /** Writes the files that are missing; milliseconds. */
    float make() throws IOException {
        long start = System.nanoTime();
        folder.mkdirs();
        for (int z = 0; z < across; z++) {
            for (int x = 0; x < across; x++) {
                if (file(x, z, "plants").exists()) {
                    continue;
                }
                TerrainData out = new TerrainData(piece, piece, 1f, -40f, 40f);
                for (int j = 0; j <= piece; j++) {
                    for (int i = 0; i <= piece; i++) {
                        double wx = corner + x * piece + i;
                        double wz = corner + z * piece + j;
                        float h = height(wx, wz);
                        out.setHeight(i, j, h);
                        float sand = Math.max(0f, Math.min(1f, (-8f - h) / 4f));
                        float snow = Math.max(0f, Math.min(1f, (h - 17f) / 4f));
                        float rock = (float) (0.35 + 0.35 * Math.sin(wx * 0.05) * Math.sin(wz * 0.06)) * (1 - sand);
                        out.setWeights(i, j, 1.001f - sand - snow * (1 - rock) - rock, rock, sand, snow * (1 - rock));
                    }
                }
                new FileHandle(file(x, z, "terrain")).writeBytes(out.write(), false);
                TerrainPlantData plants = new TerrainPlantData(piece, piece);
                Random random = new Random(x * 31L + z);
                for (int t = 0; t < 200 * piece * piece / (128 * 128); t++) {
                    plants.addTree("oak", (random.nextFloat() - 0.5f) * piece, (random.nextFloat() - 0.5f) * piece,
                            random.nextInt(360), 0.8f + 0.5f * random.nextFloat());
                }
                byte[] grass = plants.makeGrass("meadow");
                for (int i = 0; i < grass.length; i++) {
                    grass[i] = (byte) (random.nextInt(3) == 0 ? 200 : 60);
                }
                new FileHandle(file(x, z, "plants")).writeBytes(plants.write(), false);
            }
        }
        return (System.nanoTime() - start) / 1e6f;
    }

    File file(int x, int z, String kind) {
        return new File(folder, x + "-" + z + "." + kind);
    }

    long bytes() {
        long sum = 0;
        for (File f : folder.listFiles()) {
            sum += f.length();
        }
        return sum;
    }
}
