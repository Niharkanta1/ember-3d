package dev.ember3d.devtools.internal.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/** Every command by its ID, with the keys that hold for it now (F3-118). */
public final class Commands {

    private final Map<String, Command> commands = new LinkedHashMap<>();
    private final Map<String, List<Key>> changed = new HashMap<>();

    /** @throws IllegalArgumentException when its ID or one of its keys is taken in the same context */
    public void add(Command command) {
        if (commands.containsKey(command.id())) {
            throw new IllegalArgumentException("There are two commands " + command.id());
        }
        for (Key key : command.keys()) {
            Command other = holder(key, command.context(), command.id());
            if (other != null) {
                throw new IllegalArgumentException(key + " is the key of both " + other.id() + " and " + command.id());
            }
        }
        commands.put(command.id(), command);
    }

    public List<Command> all() {
        return List.copyOf(commands.values());
    }

    /** The command of this ID, or null. */
    public Command find(String id) {
        return commands.get(id);
    }

    /** The keys that hold now: the user's, or the standard ones. */
    public List<Key> keys(Command command) {
        return changed.getOrDefault(command.id(), command.keys());
    }

    /** The first key as text, empty without one. */
    public String keyText(Command command) {
        List<Key> keys = keys(command);
        return keys.isEmpty() ? "" : keys.get(0).toString();
    }

    /** Whether the user has given it other keys. */
    public boolean isChanged(Command command) {
        return changed.containsKey(command.id());
    }

    /** What the user has changed, by ID; an empty list takes a command's keys away. */
    public Map<String, List<Key>> changes() {
        return new java.util.TreeMap<>(changed);
    }

    /**
     * Gives a command other keys.
     *
     * @param keys null for the standard ones
     * @return why not, or null when it was done
     */
    public String change(String id, List<Key> keys) {
        Command command = commands.get(id);
        if (command == null) {
            return "There is no command " + id;
        }
        for (Key key : keys == null ? command.keys() : keys) {
            Command other = holder(key, command.context(), id);
            if (other != null) {
                return key + " is the key of \"" + other.name() + "\"";
            }
        }
        if (keys == null || keys.equals(command.keys())) {
            changed.remove(id);
        } else {
            changed.put(id, List.copyOf(keys));
        }
        return null;
    }

    /**
     * Takes over the user's changes together, so that two commands may have exchanged their keys.
     *
     * @return what was left out, and why
     */
    public List<String> changeAll(Map<String, List<Key>> changes) {
        List<String> problems = new ArrayList<>();
        changed.clear();
        changes.forEach((id, keys) -> {
            if (commands.containsKey(id)) {
                changed.put(id, List.copyOf(keys));
            } else {
                problems.add("There is no command " + id);
            }
        });
        for (boolean again = true; again; ) {   // a change taken back may bring a standard key into conflict
            again = false;
            for (String id : List.copyOf(changed.keySet())) {
                for (Key key : changed.get(id)) {
                    Command other = holder(key, commands.get(id).context(), id);
                    if (other != null) {
                        problems.add(id + ": " + key + " is the key of \"" + other.name() + "\"");
                        changed.remove(id);
                        again = true;
                        break;
                    }
                }
            }
        }
        return problems;
    }

    private Command holder(Key key, Command.Context context, String except) {
        for (Command c : commands.values()) {
            if (c.context() == context && !c.id().equals(except) && keys(c).contains(key)) {
                return c;
            }
        }
        return null;
    }

    /**
     * The command that a key means now, or null: allowed, in a context that is active, the narrowest first.
     *
     * @param pressed whether a key went down
     */
    public Command pressed(Predicate<Key> pressed, Predicate<Command.Context> active) {
        Command found = null;
        for (Command c : commands.values()) {
            if ((found == null || c.context().compareTo(found.context()) > 0) && active.test(c.context())
                    && keys(c).stream().anyMatch(pressed) && c.allowed().getAsBoolean()) {
                found = c;
            }
        }
        return found;
    }

    /** Commands with every word of the text in their name, menu or tooltip; those whose name begins with it first. */
    public List<Command> search(String text) {
        String wanted = text.trim().toLowerCase(Locale.ROOT);
        List<List<Command>> found = List.of(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        for (Command c : commands.values()) {
            String name = c.name().toLowerCase(Locale.ROOT);
            String whole = (c.menu() + " " + name + " " + c.tooltip()).toLowerCase(Locale.ROOT);
            if (name.startsWith(wanted)) {
                found.get(0).add(c);
            } else if (name.contains(wanted)) {
                found.get(1).add(c);
            } else if (List.of(wanted.split("\\s+")).stream().allMatch(whole::contains)) {
                found.get(2).add(c);
            }
        }
        return found.stream().flatMap(List::stream).toList();
    }
}
