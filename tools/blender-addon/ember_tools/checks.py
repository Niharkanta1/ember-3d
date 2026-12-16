"""Scene checks: the rules LevelLoader (F3-021, F3-023) and RoomModules (F3-035) apply, run in Blender before export.
No bpy: nodes come in as plain records. Errors are what the engine refuses; warnings are what it would accept but is
probably a mistake. Keep in step with LevelLoader, PrefabLibrary, FieldSetter and RoomModules."""

from dataclasses import dataclass

from . import grid
from . import properties as P


@dataclass(frozen=True)
class Node:
    name: str
    props: dict            # custom properties as exported to glTF extras
    matrix: tuple          # world matrix in glTF axes, 16 floats, column-major (as glTF writes them)
    has_mesh: bool = False
    has_modifiers: bool = False

    @property
    def x(self):
        return self.matrix[12]

    @property
    def z(self):
        return self.matrix[14]

    @property
    def forward(self):
        return self.matrix[8], self.matrix[10]   # the node's +Z on XZ


@dataclass(frozen=True)
class Problem:
    node: str
    message: str
    error: bool = True

    def __str__(self):
        return ("%s: %s" % (self.node, self.message)) if self.node else self.message


def _text(v):
    return v if isinstance(v, str) else None


def _json(v):
    if isinstance(v, str):
        return '"%s"' % v
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, float) and v == int(v):
        return "%s" % v
    return str(v)


def _cells(props, key, name, out):
    v = props.get(key)
    if P._is_number(v) and v == int(v) and 1 <= v <= grid.MAX_CELLS:
        return int(v)
    out.append(Problem(name, '"%s" must be a whole number of cells from 1 to %d (was %s)'
                       % (key, grid.MAX_CELLS, "missing" if v is None else _json(v))))
    return 0


def check_word(node, key, values):
    """A level word such as "body" (F3-062), whose values the game's schema lists."""
    value = node.props[key]
    if value not in values:
        return [Problem(node.name, "%s must be %s (was %s)" % (key, P.one_of(values), _json(value)))]
    if key != P.BODY:
        return []
    if value in P.BODIES_OF_MESHES and not node.has_mesh:
        return [Problem(node.name, 'body "%s" needs a mesh; without one use "box", "sphere" or "capsule"' % value)]
    moves = node.props.get("RigidBody.type", "STATIC") != "STATIC"
    if value == "mesh" and (moves or node.props.get(P.BODY_TRIGGER_KEY)):
        return [Problem(node.name, 'body "mesh" is for things that never move and are no trigger; the game will make '
                                   'no body (use "hull")', False)]
    return []


def check_node(node, project):
    out = []
    props = node.props
    prefab = props.get("prefab")
    if prefab is not None:
        if not isinstance(prefab, str) or not prefab:
            out.append(Problem(node.name, '"prefab" must be a prefab ID such as "prefab.crate"'))
        elif project.has_manifest and not project.has_id(prefab):
            out.append(Problem(node.name, 'unknown prefab "%s" (not in the manifest)' % prefab))
        if node.has_mesh and node.has_modifiers:
            out.append(Problem(node.name, "a prefab node's mesh is only a placeholder; its modifiers do nothing",
                               False))
    elif "spawn" in props:
        if not _text(props["spawn"]):
            out.append(Problem(node.name, "the spawn point has no tag", False))
    if "collider" in props and prefab is None and props["collider"] not in P.COLLIDERS:
        out.append(Problem(node.name, 'collider must be "box" or "circle" (was %s)' % _json(props["collider"])))
    if prefab is None:
        for key, values in project.words.items():
            if key in props:
                out.extend(check_word(node, key, values))
    if project.components is not None:
        for key, value in props.items():
            if not P.is_field_key(key):
                continue
            component, field = P.split_field(key)
            if component not in project.components:
                out.append(Problem(node.name, 'unknown component "%s"' % component))
                continue
            spec = project.field(component, field)
            if spec is None:
                out.append(Problem(node.name, 'unknown field "%s" in %s' % (field, component)))
                continue
            reason = P.value_problem(spec.get("kind"), value, spec.get("values", ()))
            if reason:
                out.append(Problem(node.name, "%s: %s" % (key, reason)))
    return out


def check_room(nodes, cell_size):
    out = []
    rooms = [n for n in nodes if "room" in n.props]
    sockets = []
    for n in nodes:
        if "socket" in n.props:
            if "room" in n.props:
                out.append(Problem(n.name, "a node cannot be both the room node and a socket"))
            else:
                sockets.append(n)
    rooms = [n for n in rooms if "socket" not in n.props]
    if not rooms:
        if sockets:
            out.append(Problem("", "sockets but no room node: this is not a room module", False))
        return out
    for extra in rooms[1:]:
        out.append(Problem(extra.name, 'another node ("%s") is already the room node' % rooms[0].name))
    room = rooms[0]
    props = room.props
    role = _text(props.get("room"))
    if role is None or not role.strip():
        out.append(Problem(room.name, '"room" must be a role name such as "normal"'))
    width = _cells(props, "width", room.name, out)
    depth = _cells(props, "depth", room.name, out)
    weight = props.get("weight")
    if weight is not None and not (P._is_number(weight) and weight > 0):
        out.append(Problem(room.name, '"weight" must be a number above 0 (was %s)' % _json(weight)))
    if "tags" in props and _text(props["tags"]) is None:
        out.append(Problem(room.name, '"tags" must be text, comma-separated'))
    taken = {}
    for s in sockets:
        before = len(out)
        tag = _text(s.props.get("socket"))
        if tag is None or not tag.strip():
            out.append(Problem(s.name, '"socket" must be a tag such as "door"'))
        w = s.props.get("width")
        if w is not None and not (P._is_number(w) and w >= 0):
            out.append(Problem(s.name, "a socket's \"width\" must be metres, 0 or more (was %s)" % _json(w)))
        if width <= 0 or depth <= 0:
            continue
        edge = grid.nearest_edge(s.x, s.z, width, depth, cell_size)
        reason = grid.socket_problem(edge, *s.forward)
        if reason:
            out.append(Problem(s.name, reason))
        if len(out) > before:
            continue
        key = (edge.cell_x, edge.cell_z, edge.side)
        if key in taken:
            out.append(Problem(s.name, 'socket "%s" is on the same edge (%s)' % (taken[key], edge.name())))
        else:
            taken[key] = s.name
    return out


def check(nodes, project, cell_size, export_path=""):
    """Every problem of a scene about to be exported to export_path (relative to the assets folder)."""
    out = [Problem("", w, False) for w in project.warnings]
    for node in nodes:
        out.extend(check_node(node, project))
    out.extend(check_room(nodes, cell_size))
    if not export_path:
        out.append(Problem("", "no export path set", True))
    elif project.has_manifest and not project.lists_path(export_path):
        out.append(Problem("", "%s is not in the manifest; the game cannot load it until it is added" % export_path,
                           False))
    return out


def has_errors(problems):
    return any(p.error for p in problems)
