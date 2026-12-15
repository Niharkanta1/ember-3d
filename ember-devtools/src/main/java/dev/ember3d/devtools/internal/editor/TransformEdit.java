package dev.ember3d.devtools.internal.editor;

import dev.ember3d.ecs.Transform;

/** Moves, turns or scales one object (F3-055): its pose before and after. */
record TransformEdit(EditDocument document, int object, Pose before, Pose after) implements Edit {

    @Override
    public void apply() {
        set(after);
    }

    @Override
    public void revert() {
        set(before);
    }

    private void set(Pose pose) {
        Transform t = document.transform(object);
        if (t != null) {
            pose.applyTo(t);
        }
    }

    @Override
    public String label() {
        boolean moved = before.x() != after.x() || before.y() != after.y() || before.z() != after.z();
        boolean scaled = before.sx() != after.sx() || before.sy() != after.sy() || before.sz() != after.sz();
        boolean turned = before.qx() != after.qx() || before.qy() != after.qy() || before.qz() != after.qz()
                || before.qw() != after.qw();
        String what = moved && !scaled && !turned ? "Move " : turned && !moved && !scaled ? "Rotate "
                : scaled && !moved && !turned ? "Scale " : "Change ";
        return what + document.name(object);
    }
}
