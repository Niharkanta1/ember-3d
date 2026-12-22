package dev.ember3d.editor;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;

/** The system's window to choose files (F3-106). The editor goes on while it is open. */
final class FileChooser {

    private final Queue<Runnable> chosen = new ConcurrentLinkedQueue<>();
    private volatile boolean open;
    private File folder;   // of the last choice; only the window's thread uses it

    /** Asks for files or folders; {@code then} gets them in {@link #follow}, unless the user gives up. */
    void ask(String title, boolean several, FileNameExtensionFilter filter, Consumer<List<Path>> then) {
        ask(title, several, null, filter, then);
    }

    /** Asks for a file to write; {@code name} is proposed. */
    void save(String title, String name, FileNameExtensionFilter filter, Consumer<Path> then) {
        ask(title, false, name, filter, files -> then.accept(files.get(0)));
    }

    private void ask(String title, boolean several, String save, FileNameExtensionFilter filter,
            Consumer<List<Path>> then) {
        if (open) {
            return;
        }
        open = true;
        SwingUtilities.invokeLater(() -> {
            JFrame above = new JFrame();
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                above.setUndecorated(true);
                above.setAlwaysOnTop(true);   // else it would open behind the editor
                above.setLocationRelativeTo(null);
                above.setVisible(true);
                JFileChooser chooser = new JFileChooser(folder);
                chooser.setDialogTitle(title);
                chooser.setMultiSelectionEnabled(several);
                chooser.setFileSelectionMode(several ? JFileChooser.FILES_AND_DIRECTORIES : JFileChooser.FILES_ONLY);
                if (filter != null) {
                    chooser.setFileFilter(filter);
                }
                if (save != null) {
                    chooser.setSelectedFile(new File(chooser.getCurrentDirectory(), save));
                }
                int answer = save != null ? chooser.showSaveDialog(above) : chooser.showOpenDialog(above);
                if (answer == JFileChooser.APPROVE_OPTION) {
                    List<Path> files = new ArrayList<>();
                    for (File file : several ? chooser.getSelectedFiles() : new File[] {chooser.getSelectedFile()}) {
                        files.add(file.toPath());
                    }
                    folder = chooser.getCurrentDirectory();
                    chosen.add(() -> then.accept(files));
                }
            } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
                throw new IllegalStateException("The system's look is missing", e);
            } finally {
                above.dispose();
                open = false;
            }
        });
    }

    /** Hands over what was chosen; once a frame. */
    void follow() {
        for (Runnable next = chosen.poll(); next != null; next = chosen.poll()) {
            next.run();
        }
    }
}
