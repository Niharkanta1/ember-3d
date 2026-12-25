package dev.ember3d.tools.assets;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Makes a dozen surfaces, two marks for decals and three skies in a game's assets by the script {@code make_surfaces.py}
 * in Blender (F3-160): pictures and materials, packed for the graphics card and entered into the manifest. The same names
 * give the same files again.
 */
public final class SurfaceMaker {

    private static final String SCRIPT = "make_surfaces.py";
    private static final long MINUTES = 10;

    private SurfaceMaker() {
    }

    /**
     * @param only the names to make, such as {@code brick} or {@code day_sky}; empty for all
     * @param blender the program, or null to look for it
     * @return what the manifest got
     */
    public static List<String> make(Path assets, List<String> only, String blender) throws IOException {
        if (!Files.isDirectory(assets)) {
            throw new IOException("There is no folder " + assets);
        }
        Path program = BlenderFinder.find(blender);
        if (program == null) {
            throw new IOException("Surfaces are made in Blender, which was not found; set where it is");
        }
        Path work = Files.createTempDirectory("ember-surfaces");
        Path script = work.resolve(SCRIPT);
        Path jobFile = work.resolve("job.json");
        Path log = work.resolve("blender.log");
        try {
            try (InputStream in = SurfaceMaker.class.getResourceAsStream(SCRIPT)) {
                Files.copy(in, script);
            }
            Map<String, Object> job = new LinkedHashMap<>();
            job.put("assets", assets.toAbsolutePath().toString());
            job.put("only", only);
            Files.writeString(jobFile, Json.write(job));
            Process process = new ProcessBuilder(program.toString(), "--background", "--factory-startup",
                    "--python-exit-code", "1", "--python", script.toString(), "--", jobFile.toString())
                    .redirectErrorStream(true).redirectOutput(log.toFile()).start();
            boolean ended = false;
            try {
                ended = process.waitFor(MINUTES, TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                if (!ended) {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly();
                }
            }
            if (!ended || process.exitValue() != 0) {
                List<String> said = Files.readString(log, StandardCharsets.ISO_8859_1).strip().lines().toList();
                throw new IOException("Blender did not make them: " + (ended
                        ? String.join(" / ", said.subList(Math.max(0, said.size() - 3), said.size()))
                        : "it was stopped"));
            }
        } finally {
            for (Path file : List.of(script, jobFile, log, work)) {
                Files.deleteIfExists(file);
            }
        }
        TexturePacker.packAll(assets);
        return ManifestTool.update(assets, false).added();
    }
}
