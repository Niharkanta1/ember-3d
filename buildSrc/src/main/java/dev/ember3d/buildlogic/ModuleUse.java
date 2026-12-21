package dev.ember3d.buildlogic;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.artifacts.ProjectDependency;

/** Tells an app module which engine modules its game core uses (F3-060), so the build can add their natives. */
public final class ModuleUse {

    /** The module whose users need the physics library's natives and Android 10. */
    public static final String PHYSICS = ":ember-physics";
    /** The module whose users need Android 7 (F3-095). */
    public static final String NAV = ":ember-nav";

    private ModuleUse() {
    }

    /**
     * Whether {@code core} (a project path) uses {@code module} in its main code, directly or through other modules
     * such as a kit. The projects on the way are configured first, as their dependencies are not known before.
     */
    public static boolean uses(Project app, String core, String module) {
        Deque<String> open = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        open.add(core);
        seen.add(core);
        while (!open.isEmpty()) {
            String path = open.remove();
            if (path.equals(module)) {
                return true;
            }
            Project project = app.evaluationDependsOn(path);
            for (String name : new String[] {"api", "implementation", "runtimeOnly"}) {
                Configuration configuration = project.getConfigurations().findByName(name);
                if (configuration == null) {
                    continue;
                }
                for (ProjectDependency dependency : configuration.getDependencies().withType(ProjectDependency.class)) {
                    if (seen.add(dependency.getPath())) {
                        open.add(dependency.getPath());
                    }
                }
            }
        }
        return false;
    }
}
