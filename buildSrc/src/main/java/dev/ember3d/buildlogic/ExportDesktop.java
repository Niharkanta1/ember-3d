package dev.ember3d.buildlogic;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.process.ExecOperations;

/**
 * Makes a program of a game that runs without an installed Java (F3-173): a folder with, on Windows, an .exe, and the
 * same as a zip file. Uses {@code jpackage} of the JDK that Gradle runs with, which makes programs only for the system
 * it runs on.
 */
public abstract class ExportDesktop extends DefaultTask {

    /**
     * The parts of Java that go along; the whole of it would be five times as large. {@code java.desktop} is there for
     * its sound and picture classes, {@code jdk.crypto.ec} for https.
     */
    private static final String MODULES = "java.base,java.desktop,java.logging,java.management,java.naming,java.net.http,"
            + "java.sql,java.xml,jdk.crypto.ec,jdk.unsupported,jdk.zipfs";

    /** The program's name, as players see it. */
    @Input
    public abstract Property<String> getProgram();

    @Input
    public abstract Property<String> getVersion();

    @Input
    public abstract Property<String> getMainClass();

    /** The jar with the main class. */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getMainJar();

    @Classpath
    public abstract ConfigurableFileCollection getLibraries();

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getIcon();

    @OutputDirectory
    public abstract DirectoryProperty getOutput();

    @Internal
    public abstract DirectoryProperty getWork();

    @Inject
    protected abstract ExecOperations getExec();

    /** {@code windows}, {@code macos} or {@code linux}: the system that this computer makes programs for. */
    public static String system() {
        String name = System.getProperty("os.name").toLowerCase(Locale.ROOT);
        return name.contains("win") ? "windows" : name.contains("mac") ? "macos" : "linux";
    }

    /** A name that every system takes for a file. */
    public static String fileName(String name) {
        String out = name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").strip()
                .replaceAll("[. ]+$", "");
        return out.isEmpty() ? "Game" : out;
    }

    /** The numbers of a version, which is all that Windows and macOS take: 1.2.0-SNAPSHOT gives 1.2.0. */
    public static String numbers(String version) {
        String out = version.replaceAll("[^0-9.].*$", "").replaceAll("\\.+$", "");
        return out.isEmpty() ? "1.0.0" : out;
    }

    @TaskAction
    public void export() {
        String system = system();
        boolean windows = system.equals("windows");
        Path tool = Path.of(System.getProperty("java.home"), "bin", windows ? "jpackage.exe" : "jpackage");
        if (!Files.exists(tool)) {
            throw new GradleException("Exporting needs a whole JDK 17 or newer: " + tool + " is missing. Set JAVA_HOME to one");
        }
        try {
            Path work = getWork().get().getAsFile().toPath();
            delete(work);
            Path jars = Files.createDirectories(work.resolve("jars"));
            Path main = getMainJar().get().getAsFile().toPath();
            Files.copy(main, jars.resolve("game.jar"));
            int number = 0;
            for (File file : getLibraries().getFiles()) {
                if (file.isFile()) {   // two modules may have a jar of the same name, such as core.jar
                    Files.copy(file.toPath(), jars.resolve(String.format("%03d-%s", number++, file.getName())));
                }
            }
            String name = fileName(getProgram().get());
            List<String> command = new ArrayList<>(List.of(tool.toString(), "--type", "app-image", "--name", name,
                    "--app-version", numbers(getVersion().get()), "--input", jars.toString(), "--main-jar", "game.jar",
                    "--main-class", getMainClass().get(), "--dest", work.resolve("out").toString(), "--add-modules",
                    MODULES, "--jlink-options", "--strip-debug --no-header-files --no-man-pages",
                    "--java-options", "-Dfile.encoding=UTF-8"));
            if (windows) {
                Path icon = work.resolve("icon.ico");
                AppIcons.writeIco(AppIcons.read(getIcon().get().getAsFile()), icon);
                command.addAll(List.of("--icon", icon.toString()));
            } else if (system.equals("macos")) {
                command.addAll(List.of("--java-options", "-XstartOnFirstThread"));
            }
            getExec().exec(spec -> spec.commandLine(command));

            Path made;
            try (Stream<Path> all = Files.list(work.resolve("out"))) {
                made = all.findFirst().orElseThrow(() -> new GradleException("jpackage made nothing"));
            }
            Path out = getOutput().get().getAsFile().toPath();
            Path folder = out.resolve(made.getFileName().toString());
            delete(folder);   // only what the last export of this game made
            Files.createDirectories(out);
            Files.move(made, folder, StandardCopyOption.REPLACE_EXISTING);
            Path zip = out.resolve(name + " " + getVersion().get() + " " + system + ".zip");
            if (windows) {
                zip(folder, zip);
            }
            delete(work);
        } catch (IOException e) {
            throw new GradleException("Not exported: " + e.getMessage() + ". Is the game of the last export still running?", e);
        }
    }

    /** What there is after the export: the program, and on Windows its zip file. */
    public List<Path> made() {
        String system = system();
        String name = fileName(getProgram().get());
        Path out = getOutput().get().getAsFile().toPath();
        return switch (system) {
            case "windows" -> List.of(out.resolve(name).resolve(name + ".exe"),
                    out.resolve(name + " " + getVersion().get() + " " + system + ".zip"));
            case "macos" -> List.of(out.resolve(name + ".app"));
            default -> List.of(out.resolve(name));
        };
    }

    private static void zip(Path folder, Path zip) throws IOException {
        Path part = zip.resolveSibling(zip.getFileName() + ".part");
        try (OutputStream file = Files.newOutputStream(part); ZipOutputStream out = new ZipOutputStream(file);
                Stream<Path> all = Files.walk(folder)) {
            for (Path each : (Iterable<Path>) all.filter(Files::isRegularFile).sorted()::iterator) {
                out.putNextEntry(new ZipEntry(folder.getParent().relativize(each).toString().replace('\\', '/')));
                Files.copy(each, out);
                out.closeEntry();
            }
        }
        Files.move(part, zip, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) {
            return;
        }
        try (Stream<Path> all = Files.walk(folder)) {
            all.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    p.toFile().setWritable(true);   // jpackage writes files that cannot be written
                    Files.delete(p);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }
}
