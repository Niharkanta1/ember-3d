package dev.ember3d.animation.internal;

import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.internal.AsmFile.Type;
import java.util.List;

/**
 * The {@code when} of a transition (F3-069), grown from Ember2D's: {@code !grounded && (rise > 0.5 || finished)}.
 * Numbers are compared with one of {@code < <= > >= == !=}, everything else is true or false. Made once when the file
 * is read; {@link #holds} allocates nothing.
 */
final class Condition {

    private static final int VALUE = 0;
    private static final int COMPARE = 1;
    private static final int NOT = 2;
    private static final int AND = 3;
    private static final int OR = 4;
    private static final String[] COMPARISONS = {"<=", ">=", "==", "!=", "<", ">"};
    /** Nested deeper than this it cannot be evaluated. */
    private static final int DEEPEST = 30;

    final String text;
    /** In the order of evaluation; VALUE and COMPARE have operands. */
    private final int[] steps;
    private final int[] first;
    private final int[] second;
    /** What VALUE and COMPARE compare with: a parameter at {@code second}, or this number if that is negative. */
    private final float[] number;
    private final int[] comparison;
    /** The triggers it asks for, as places of parameters. */
    final int[] triggers;

    private Condition(String text, Parser p) {
        this.text = text;
        steps = p.steps.toArray();
        first = p.first.toArray();
        second = p.second.toArray();
        number = p.number.toArray();
        comparison = p.comparison.toArray();
        triggers = p.triggers.toArray();
    }

    /** Whether it is true for these values of the parameters. */
    boolean holds(float[] values) {
        int stack = 0;   // one bit for each value not used yet, the last one lowest
        for (int i = 0; i < steps.length; i++) {
            switch (steps[i]) {
                case VALUE -> stack = stack << 1 | (values[first[i]] != 0f ? 1 : 0);
                case COMPARE -> {
                    float b = second[i] >= 0 ? values[second[i]] : number[i];
                    stack = stack << 1 | (compare(values[first[i]], comparison[i], b) ? 1 : 0);
                }
                case NOT -> stack ^= 1;
                case AND -> stack = stack >> 1 & (stack | ~1);
                default -> stack = stack >> 1 | stack & 1;
            }
        }
        return (stack & 1) != 0;
    }

    private static boolean compare(float a, int comparison, float b) {
        return switch (comparison) {
            case 0 -> a <= b;
            case 1 -> a >= b;
            case 2 -> a == b;
            case 3 -> a != b;
            case 4 -> a < b;
            default -> a > b;
        };
    }

    /** Reads a condition; null when it cannot be read, and then {@code problems} has the reason with its place. */
    static Condition read(String text, AsmFile file, String where, List<String> problems) {
        Parser p = new Parser(text, file);
        try {
            p.any(0);
            if (p.at < text.length()) {
                throw p.problem("expected && or || or the end");
            }
            return new Condition(text, p);
        } catch (Unreadable e) {
            problems.add(where + ": " + e.getMessage() + " at character " + (e.at + 1) + " of \"" + text + "\"");
            return null;
        }
    }

    private static final class Unreadable extends Exception {
        private static final long serialVersionUID = 1L;
        private final int at;

        Unreadable(String message, int at) {
            super(message);
            this.at = at;
        }
    }

    private static final class Parser {
        private final String s;
        private final AsmFile file;
        private int at;
        private final IntArray steps = new IntArray();
        private final IntArray first = new IntArray();
        private final IntArray second = new IntArray();
        private final FloatArray number = new FloatArray();
        private final IntArray comparison = new IntArray();
        private final IntArray triggers = new IntArray();

        Parser(String s, AsmFile file) {
            this.s = s;
            this.file = file;
            skip();
        }

        Unreadable problem(String message) {
            return new Unreadable(message, at);
        }

        private void skip() {
            while (at < s.length() && Character.isWhitespace(s.charAt(at))) {
                at++;
            }
        }

        private boolean take(String sign) {
            if (!s.startsWith(sign, at)) {
                return false;
            }
            at += sign.length();
            skip();
            return true;
        }

        private void step(int step, int a, int b, float n, int c) {
            steps.add(step);
            first.add(a);
            second.add(b);
            number.add(n);
            comparison.add(c);
        }

        void any(int depth) throws Unreadable {
            all(depth);
            while (take("||")) {
                all(depth + 1);
                step(OR, 0, 0, 0f, 0);
            }
        }

        private void all(int depth) throws Unreadable {
            one(depth);
            while (take("&&")) {
                one(depth + 1);
                step(AND, 0, 0, 0f, 0);
            }
        }

        private void one(int depth) throws Unreadable {
            if (depth > DEEPEST) {
                throw problem("too many brackets");
            }
            if (!s.startsWith("!=", at) && take("!")) {
                one(depth + 1);
                step(NOT, 0, 0, 0f, 0);
            } else if (take("(")) {
                any(depth + 1);
                if (!take(")")) {
                    throw problem("expected )");
                }
            } else {
                term();
            }
        }

        private void term() throws Unreadable {
            int start = at;
            int parameter = parameter();
            Type type = file.type(parameter);
            for (int c = 0; c < COMPARISONS.length; c++) {
                if (!take(COMPARISONS[c])) {
                    continue;
                }
                if (type != Type.FLOAT) {
                    throw new Unreadable("\"" + file.parameter(parameter) + "\" is true or false and cannot be compared",
                            start);
                }
                if (at < s.length() && (Character.isDigit(s.charAt(at)) || "-+.".indexOf(s.charAt(at)) >= 0)) {
                    step(COMPARE, parameter, -1, number(), c);
                    return;
                }
                int other = at;
                int b = parameter();
                if (file.type(b) != Type.FLOAT) {
                    throw new Unreadable("\"" + file.parameter(b) + "\" is not a number", other);
                }
                step(COMPARE, parameter, b, 0f, c);
                return;
            }
            if (type == Type.FLOAT) {
                throw new Unreadable("\"" + file.parameter(parameter) + "\" is a number; compare it, for example \""
                        + file.parameter(parameter) + " > 0\"", start);
            }
            if (type == Type.TRIGGER) {
                triggers.add(parameter);
            }
            step(VALUE, parameter, -1, 0f, 0);
        }

        private int parameter() throws Unreadable {
            int start = at;
            while (at < s.length() && (Character.isLetterOrDigit(s.charAt(at)) || s.charAt(at) == '_')) {
                at++;
            }
            if (at == start) {
                throw problem(at == s.length() ? "expected a parameter, but it ends" : "expected a parameter");
            }
            String name = s.substring(start, at);
            int index = file.index(name);
            if (index < 0) {
                throw new Unreadable("unknown parameter \"" + name + "\" (known: " + file.parameterNames() + ")", start);
            }
            skip();
            return index;
        }

        private float number() throws Unreadable {
            int start = at;
            while (at < s.length() && (Character.isDigit(s.charAt(at)) || "-+.eE".indexOf(s.charAt(at)) >= 0)) {
                at++;
            }
            try {
                float value = Float.parseFloat(s.substring(start, at));
                skip();
                return value;
            } catch (NumberFormatException e) {
                throw new Unreadable("\"" + s.substring(start, at) + "\" is not a number", start);
            }
        }
    }
}
