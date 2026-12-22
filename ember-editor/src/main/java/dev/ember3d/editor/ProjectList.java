package dev.ember3d.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Log;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** The projects of the start page: every folder in {@code games/} and {@code demos/} with a {@code project.json}. */
final class ProjectList {

    private static final Log LOG = Log.get("editor");
    private static final int REMEMBERED = 20;

    private final Path repo;
    private final Path recentFile;
    private final List<ProjectFile> projects = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();

    /** @param recentFile keeps which projects were opened last, over all runs */
    ProjectList(Path repo, Path recentFile) {
        this.repo = repo;
        this.recentFile = recentFile;
        refresh();
    }

    /** Looks for projects again: the last opened first, then by name, games before demos. */
    void refresh() {
        projects.clear();
        problems.clear();
        for (String parent : List.of("games", "demos")) {
            List<ProjectFile> found = new ArrayList<>();
            Path dir = repo.resolve(parent);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> folders = Files.list(dir)) {
                for (Path folder : folders.filter(f -> Files.isRegularFile(f.resolve(ProjectFile.NAME))).toList()) {
                    try {
                        found.add(ProjectFile.read(folder));
                    } catch (IOException e) {
                        problems.add(e.getMessage());
                    }
                }
            } catch (IOException e) {
                problems.add("Cannot look into " + dir + ": " + e.getMessage());
            }
            found.sort(Comparator.comparing(ProjectFile::name));
            projects.addAll(found);
        }
        List<String> recent = recent();
        projects.sort(Comparator.comparingInt(p -> {
            int at = recent.indexOf(p.folder().toString());
            return at < 0 ? Integer.MAX_VALUE : at;
        }));
    }

    List<ProjectFile> projects() {
        return projects;
    }

    /** What is wrong with project files that are not listed. */
    List<String> problems() {
        return problems;
    }

    /** The project in a folder of this name, or null. */
    ProjectFile find(String id) {
        return projects.stream().filter(p -> p.id().equals(id)).findFirst().orElse(null);
    }

    /** Puts a project first, now and in later runs. */
    void opened(ProjectFile project) {
        List<String> recent = recent();
        recent.remove(project.folder().toString());
        recent.add(0, project.folder().toString());
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        recent.stream().limit(REMEMBERED).forEach(path -> out.addChild(new JsonValue(path)));
        try {
            Files.createDirectories(recentFile.getParent());
            Files.writeString(recentFile, out.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.json));
        } catch (IOException e) {
            LOG.warn("Cannot remember the last projects in " + recentFile + ": " + e.getMessage());
        }
        refresh();
    }

    private List<String> recent() {
        List<String> out = new ArrayList<>();
        if (Files.isRegularFile(recentFile)) {
            try {
                JsonValue json = new JsonReader().parse(Files.readString(recentFile));
                for (JsonValue v = json == null ? null : json.child; v != null; v = v.next) {
                    out.add(v.asString());
                }
            } catch (IOException | RuntimeException e) {
                LOG.warn("Cannot read " + recentFile + ": " + e.getMessage());
                out.clear();
            }
        }
        return out;
    }
}
