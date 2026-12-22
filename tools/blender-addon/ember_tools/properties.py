"""The custom property keys Ember reads (F3-021, F3-023, F3-035) and value checks by schema kind (F3-003).
No bpy: unit-tested anywhere. Mirrors LevelLoader and FieldSetter (ember-core); keep them in step."""

import math
import re

MARKERS = ("none", "prefab", "spawn", "room", "socket")
MARKER_KEYS = {
    "prefab": ("prefab",),
    "spawn": ("spawn",),
    "room": ("room", "width", "depth", "weight", "tags"),
    "socket": ("socket", "width"),
}
MARKER_DEFAULTS = {
    "prefab": {"prefab": ""},
    "spawn": {"spawn": "player"},
    "room": {"room": "normal", "width": 1, "depth": 1, "weight": 1.0, "tags": ""},
    "socket": {"socket": "door", "width": 0.0},
}
COLLIDERS = ("box", "circle")
TRIGGER_KEY = "Collider.trigger"
# A game with physics has the word "body" in its schema (F3-062).
BODY = "body"
BODIES_OF_MESHES = ("hull", "hulls", "mesh")
BODY_TRIGGER_KEY = "RigidBody.trigger"

_HEX = re.compile(r"#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")
_INT_RANGE = {"int": (-2 ** 31, 2 ** 31 - 1), "long": (-2 ** 63, 2 ** 63 - 1)}


def marker_of(props):
    for marker in ("room", "socket", "prefab", "spawn"):
        if marker in props:
            return marker
    return "none"


def set_marker(props, marker):
    """Makes the node one marker: removes every marker's keys, then sets the new marker's defaults."""
    if marker_of(props) == marker:
        return
    for keys in MARKER_KEYS.values():
        for key in keys:
            if key in props:
                del props[key]
    for key, value in MARKER_DEFAULTS.get(marker, {}).items():
        props[key] = value


def set_word(props, key, value):
    """Sets a property with fixed values, or removes it for "none"."""
    if value != "none":
        props[key] = value
    elif key in props:
        del props[key]


def one_of(values):
    quoted = ['"%s"' % v for v in values]
    return quoted[0] if len(quoted) == 1 else ", ".join(quoted[:-1]) + " or " + quoted[-1]


def is_field_key(key):
    """A Component.field key, as LevelLoader tells them: a dot after the first character, an upper-case start."""
    return key.find(".") > 0 and key[0].isupper() and not is_child_key(key)


def is_child_key(key):
    """child/path.Component.field, which changes a child of the node's prefab; the game checks those."""
    parts = key.split(".", 2)
    return len(parts) > 1 and ("/" in parts[0] or len(parts) == 3 and parts[0] != "" and parts[1][:1].isupper())


def split_field(key):
    dot = key.index(".")
    return key[:dot], key[dot + 1:]


def _is_number(v):
    return isinstance(v, (int, float)) and not isinstance(v, bool)


def describe(v):
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, str):
        return 'string "%s"' % v
    if _is_number(v):
        return "number %s" % v
    if isinstance(v, (list, tuple)):
        return "a list of %d" % len(v)
    if isinstance(v, dict):
        return "an object"
    return "null"


def _mismatch(v, expected, kind):
    return "expected %s for %s, got %s" % (expected, kind, describe(v))


def _numbers(v, count=None):
    return isinstance(v, (list, tuple)) and (count is None or len(v) == count) and all(_is_number(x) for x in v)


def _object_of_numbers(v):
    return isinstance(v, dict) and all(_is_number(x) for x in v.values())


def value_problem(kind, value, values=()):
    """None if FieldSetter accepts the value for that schema kind, else its reason."""
    if value is None:
        return "cannot be null (%s)" % kind
    if kind in ("int", "long"):
        if not _is_number(value):
            return _mismatch(value, "a number", kind)
        lo, hi = _INT_RANGE[kind]
        if value != math.floor(value) or value < lo or value > hi:
            return "expected a whole number for %s, got %s" % (kind, float(value))
        return None
    if kind in ("float", "double"):
        return None if _is_number(value) else _mismatch(value, "a number", kind)
    if kind == "boolean":
        return None if isinstance(value, bool) else _mismatch(value, "true or false", kind)
    if kind == "string":
        return None if isinstance(value, str) else _mismatch(value, "a string", kind)
    if kind == "enum":
        if not isinstance(value, str):
            return _mismatch(value, "a string", kind)
        return None if value in values else '"%s" is not a %s (one of %s)' % (value, kind, ", ".join(values))
    if kind == "color":
        if isinstance(value, str):
            return None if _HEX.fullmatch(value) else \
                '"%s" is not a colour (expected "#RRGGBB" or "#RRGGBBAA")' % value
        return None if _object_of_numbers(value) else \
            _mismatch(value, 'a colour ("#RRGGBB", "#RRGGBBAA" or {r,g,b,a})', kind)
    if kind == "vector2":
        return None if _numbers(value, 2) or _object_of_numbers(value) else \
            _mismatch(value, "a vector ([x, y] or {x, y})", kind)
    if kind == "vector3":
        return None if _numbers(value, 3) or _object_of_numbers(value) else \
            _mismatch(value, "a vector ([x, y, z] or {x, y, z})", kind)
    if kind == "rotation":
        return None if _numbers(value, 3) or _object_of_numbers(value) else \
            _mismatch(value, "a rotation ([yaw, pitch, roll] in degrees or {yaw, pitch, roll})", kind)
    if kind == "rectangle":
        return None if _object_of_numbers(value) else _mismatch(value, "a rectangle ({x, y, width, height})", kind)
    if kind == "floats":
        return None if _numbers(value) else _mismatch(value, "a list of numbers", kind)
    if kind == "stringMap":
        ok = isinstance(value, dict) and all(isinstance(x, str) for x in value.values())
        return None if ok else _mismatch(value, "a map of strings to strings", kind)
    return None   # params: shader parameters, checked by the material at run time


def default_value(field):
    """A schema field's default as a custom property value (Blender stores lists and dicts as IDProperties)."""
    value = field.get("default")
    if isinstance(value, list):
        return [float(x) for x in value]
    return value


def help_text(field):
    """What the game says about a field (F3-107): its line of help, unit and range; empty for nothing."""
    if not field:
        return ""
    parts = [field["help"]] if field.get("help") else []
    if field.get("unit"):
        parts.append("in " + field["unit"])
    low, high = field.get("min"), field.get("max")
    if low is not None and high is not None:
        parts.append("%g to %g" % (low, high))
    elif low is not None:
        parts.append("at least %g" % low)
    elif high is not None:
        parts.append("at most %g" % high)
    return "; ".join(parts)
