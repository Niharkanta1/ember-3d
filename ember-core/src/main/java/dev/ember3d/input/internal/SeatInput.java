package dev.ember3d.input.internal;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.core.Time;
import dev.ember3d.input.Input;
import dev.ember3d.input.InputCapture;
import dev.ember3d.input.InputDevice;
import dev.ember3d.input.TouchLayout;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The {@link Input} of one seat (F3-180): actions and axes from its own keys or gamepad; what belongs to mouse and
 * touch is the shared input's, if the seat has them.
 */
final class SeatInput implements Input {

    private final DefaultInput all;
    final DefaultInput own;
    /** Keyboard, mouse and touch are this seat's. */
    boolean desk;

    SeatInput(Time time, DefaultInput all) {
        this.all = all;
        own = new DefaultInput(time);
    }

    private static UnsupportedOperationException shared(String what) {
        return new UnsupportedOperationException(what + " is for everybody; change it on context.input()");
    }

    // ---- Of its own ----

    @Override
    public boolean pressed(String action) {
        return own.pressed(action);
    }

    @Override
    public boolean justPressed(String action) {
        return own.justPressed(action);
    }

    @Override
    public boolean justReleased(String action) {
        return own.justReleased(action);
    }

    @Override
    public float heldTime(String action) {
        return own.heldTime(action);
    }

    @Override
    public float axis(String axis) {
        return own.axis(axis);
    }

    @Override
    public Vector2 axis2(String axis, Vector2 out) {
        return desk && all.touchDrives(axis) ? all.axis2(axis, out) : own.axis2(axis, out);
    }

    @Override
    public boolean gamepadConnected() {
        return own.gamepadConnected();
    }

    @Override
    public String gamepadName() {
        return own.gamepadName();
    }

    @Override
    public void releaseAll() {
        own.releaseAll();
    }

    // ---- Mouse and touch ----

    @Override
    public Ray pointerRay(Ray out) {
        return desk ? all.pointerRay(out) : noMouse();
    }

    private static Ray noMouse() {
        throw new IllegalStateException("This seat has no pointer; ask device(seat) first");
    }

    @Override
    public boolean pointerOnPlane(float planeY, Vector3 out) {
        return desk && all.pointerOnPlane(planeY, out);
    }

    @Override
    public Vector2 pointerScreen(Vector2 out) {
        return desk ? all.pointerScreen(out) : out.setZero();
    }

    @Override
    public int maxPointers() {
        return all.maxPointers();
    }

    @Override
    public boolean pointerDown(int pointer) {
        return all.pointerDown(pointer) && desk;
    }

    @Override
    public boolean pointerJustDown(int pointer) {
        return all.pointerJustDown(pointer) && desk;
    }

    @Override
    public boolean pointerJustUp(int pointer) {
        return all.pointerJustUp(pointer) && desk;
    }

    @Override
    public Vector2 pointerScreen(int pointer, Vector2 out) {
        all.pointerScreen(pointer, out);
        return desk ? out : out.setZero();
    }

    @Override
    public Ray pointerRay(int pointer, Ray out) {
        return desk ? all.pointerRay(pointer, out) : noMouse();
    }

    @Override
    public boolean pointerOnPlane(int pointer, float planeY, Vector3 out) {
        return desk && all.pointerOnPlane(pointer, planeY, out);
    }

    @Override
    public Vector2 dragDelta(Vector2 out) {
        return desk ? all.dragDelta(out) : out.setZero();
    }

    @Override
    public Vector2 lookDelta(Vector2 out) {
        return desk ? all.lookDelta(out) : out.setZero();
    }

    @Override
    public void setMouseCaught(boolean caught) {
        if (desk) {
            all.setMouseCaught(caught);
        }
    }

    @Override
    public float scrolled() {
        return desk ? all.scrolled() : 0f;
    }

    @Override
    public boolean touchControlsActive() {
        return desk && all.touchControlsActive();
    }

    @Override
    public Vector2 joystickValue(Vector2 out) {
        return desk ? all.joystickValue(out) : out.setZero();
    }

    @Override
    public void setTouchButtonVisible(String action, boolean visible) {
        if (desk) {
            all.setTouchButtonVisible(action, visible);
        }
    }

    @Override
    public void vibrate(int milliseconds) {
        if (desk) {
            all.vibrate(milliseconds);
        }
    }

    // ---- Everybody's ----

    @Override
    public boolean hasAction(String name) {
        return all.hasAction(name);
    }

    @Override
    public String topContext() {
        return all.topContext();
    }

    @Override
    public List<String> actionInputs(String action) {
        return all.actionInputs(action);
    }

    @Override
    public List<String> axisInputs(String axis, String direction) {
        return all.axisInputs(axis, direction);
    }

    @Override
    public Map<String, List<String>> bindingOverrides() {
        return all.bindingOverrides();
    }

    @Override
    public boolean isListening() {
        return all.isListening();
    }

    @Override
    public TouchLayout touchLayout() {
        return all.touchLayout();
    }

    @Override
    public List<String> touchControlNames() {
        return all.touchControlNames();
    }

    @Override
    public boolean touchControlCircle(String control, Vector3 out) {
        return all.touchControlCircle(control, out);
    }

    @Override
    public boolean hapticsEnabled() {
        return all.hapticsEnabled();
    }

    @Override
    public void rebindAction(String action, List<String> inputs) {
        throw shared("A binding");
    }

    @Override
    public void resetBinding(String action) {
        throw shared("A binding");
    }

    @Override
    public void rebindAxis(String axis, String direction, List<String> inputs) {
        throw shared("A binding");
    }

    @Override
    public void resetAllBindings() {
        throw shared("A binding");
    }

    @Override
    public void listenForInput(Set<InputDevice> devices, Consumer<String> onInput, Runnable onCancel) {
        throw shared("Listening for a new binding");
    }

    @Override
    public void stopListening() {
        throw shared("Listening for a new binding");
    }

    @Override
    public void setTouchLayout(TouchLayout layout) {
        throw shared("The touch layout");
    }

    @Override
    public void moveTouchControl(String control, float windowX, float windowY) {
        throw shared("The touch layout");
    }

    @Override
    public void setTouchControlsEditing(boolean editing) {
        throw shared("The touch layout");
    }

    @Override
    public void setHapticsEnabled(boolean enabled) {
        throw shared("Vibration");
    }

    @Override
    public void pushContext(String context) {
        throw shared("An input context");
    }

    @Override
    public void popContext() {
        throw shared("An input context");
    }

    @Override
    public void setCapture(InputCapture capture) {
        throw shared("The capture hook");
    }
}
