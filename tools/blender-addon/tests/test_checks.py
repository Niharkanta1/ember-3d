import math
import unittest

from ember_tools import checks
from ember_tools.checks import Node
from ember_tools.project import Project

IDENTITY = (1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1)


def at(x, z, yaw=0.0):
    """A glTF world matrix (column-major) at (x, 0, z) turned yaw degrees about +Y."""
    c, s = math.cos(math.radians(yaw)), math.sin(math.radians(yaw))
    return (c, 0, -s, 0, 0, 1, 0, 0, s, 0, c, 0, x, 0, z, 1)


def project():
    p = Project("")
    p.warnings = []
    p.ids = ["prefab.crate", "room.hall"]
    p.paths = {"rooms/room-hall.gltf"}
    p.components = {"Outline": {"width": {"kind": "float", "default": 1}},
                    "Collider": {"shape": {"kind": "enum", "default": "CIRCLE", "values": ["CIRCLE", "BOX"]},
                                 "trigger": {"kind": "boolean", "default": False}},
                    "MaterialParams": {"*": {"kind": "params", "default": {}}}}
    return p


def errors(nodes, path="rooms/room-hall.gltf", p=None):
    return [str(x) for x in checks.check(nodes, p or project(), 12.0, path) if x.error]


def warnings(nodes, path="rooms/room-hall.gltf"):
    return [str(x) for x in checks.check(nodes, project(), 12.0, path) if not x.error]


HALL = Node("room", {"room": "normal", "width": 2, "depth": 1}, IDENTITY)


class ChecksTest(unittest.TestCase):

    def test_a_good_hall_has_no_problems(self):
        nodes = [HALL, Node("socket-w", {"socket": "door"}, at(-6, 0, -90)),
                 Node("socket-e", {"socket": "door", "width": 2.5}, at(18, 0, 90)),
                 Node("crate", {"prefab": "prefab.crate", "Outline.width": 3}, at(3, 2), True),
                 Node("tint", {"MaterialParams.tint": [1, 0, 0, 1]}, IDENTITY),
                 Node("zone", {"collider": "box", "Collider.trigger": True}, IDENTITY)]
        self.assertEqual(checks.check(nodes, project(), 12.0, "rooms/room-hall.gltf"), [])

    def test_level_loader_errors(self):
        self.assertEqual(errors([Node("c", {"prefab": "prefab.crat"}, IDENTITY)]),
                         ['c: unknown prefab "prefab.crat" (not in the manifest)'])
        self.assertEqual(errors([Node("c", {"collider": "sphere"}, IDENTITY)]),
                         ['c: collider must be "box" or "circle" (was "sphere")'])
        self.assertEqual(errors([Node("c", {"Glow.power": 1}, IDENTITY)]), ['c: unknown component "Glow"'])
        self.assertEqual(errors([Node("c", {"Outline.widht": 1}, IDENTITY)]),
                         ['c: unknown field "widht" in Outline'])
        self.assertEqual(errors([Node("c", {"Outline.width": "wide"}, IDENTITY)]),
                         ['c: Outline.width: expected a number for float, got string "wide"'])
        self.assertEqual(len(errors([Node("c", {"Collider.shape": "SQUARE"}, IDENTITY)])), 1)

    def test_a_prefab_node_ignores_collider_like_the_loader(self):
        self.assertEqual(errors([Node("c", {"prefab": "prefab.crate", "collider": "sphere"}, IDENTITY)]), [])

    def test_the_body_of_a_game_with_physics(self):
        p = project()
        node = Node("c", {"body": "cube"}, IDENTITY, True)
        self.assertEqual(errors([node], p=p), [], "a game without physics: a property of its own")
        p.words = {"body": ["box", "sphere", "mesh"]}
        self.assertEqual(errors([node], p=p), ['c: body must be "box", "sphere" or "mesh" (was "cube")'])
        self.assertEqual(errors([Node("c", {"body": 3}, IDENTITY)], p=p),
                         ['c: body must be "box", "sphere" or "mesh" (was 3)'])
        self.assertEqual(errors([Node("c", {"body": "box"}, IDENTITY),
                                 Node("d", {"body": "mesh"}, IDENTITY, True),
                                 Node("e", {"body": "cube", "prefab": "prefab.crate"}, IDENTITY)], p=p), [])
        self.assertEqual(errors([Node("c", {"body": "mesh"}, IDENTITY)], p=p),
                         ['c: body "mesh" needs a mesh; without one use "box", "sphere" or "capsule"'])
        moving = [x for x in checks.check_node(
            Node("c", {"body": "mesh", "RigidBody.trigger": True}, IDENTITY, True), p) if not x.error]
        self.assertEqual(len(moving), 1)

    def test_without_a_schema_fields_are_not_checked(self):
        p = project()
        p.components = None
        self.assertEqual(errors([Node("c", {"Glow.power": 1}, IDENTITY)], p=p), [])

    def test_room_errors(self):
        self.assertIn('room: "width" must be a whole number of cells from 1 to 16 (was 0)',
                      errors([Node("room", {"room": "normal", "width": 0, "depth": 1}, IDENTITY)]))
        self.assertEqual(errors([HALL, Node("room2", {"room": "boss", "width": 1, "depth": 1}, IDENTITY)]),
                         ['room2: another node ("room") is already the room node'])
        self.assertEqual(errors([HALL, Node("s", {"socket": "door"}, at(18.4, 0, 90))]),
                         ["s: socket is 0.40 m from the middle of the nearest outer edge (cell 1, 0, side +X)"])
        self.assertEqual(errors([HALL, Node("s", {"socket": "door"}, at(18, 0, -90))]),
                         ["s: socket's +Z must point out of the room (cell 1, 0, side +X); it is 180 degrees off"])
        self.assertEqual(errors([HALL, Node("a", {"socket": "door"}, at(18, 0, 90)),
                                 Node("b", {"socket": "door"}, at(18.02, 0, 90))]),
                         ['b: socket "a" is on the same edge (cell 1, 0, side +X)'])
        self.assertEqual(errors([HALL, Node("s", {"socket": " "}, at(18, 0, 90))]),
                         ['s: "socket" must be a tag such as "door"'])
        self.assertEqual(errors([HALL, Node("x", {"room": "normal", "socket": "door"}, IDENTITY)]),
                         ["x: a node cannot be both the room node and a socket"])

    def test_warnings(self):
        self.assertEqual(warnings([Node("s", {"socket": "door"}, at(18, 0, 90))]),
                         ["sockets but no room node: this is not a room module"])
        self.assertEqual(warnings([HALL], "rooms/new.gltf"),
                         ["rooms/new.gltf is not in the manifest; the game cannot load it until it is added"])
        self.assertEqual(warnings([Node("p", {"spawn": ""}, IDENTITY)]), ["p: the spawn point has no tag"])
        self.assertEqual(errors([HALL], ""), ["no export path set"])


if __name__ == "__main__":
    unittest.main()
