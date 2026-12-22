import os
import tempfile
import unittest

from ember_tools import properties as P
from ember_tools.project import Project


class PropertiesTest(unittest.TestCase):

    def test_a_node_is_one_marker(self):
        props = {"prefab": "prefab.crate", "Outline.width": 2}
        self.assertEqual(P.marker_of(props), "prefab")
        P.set_marker(props, "socket")
        self.assertEqual(props, {"socket": "door", "width": 0.0, "Outline.width": 2})
        P.set_marker(props, "room")
        self.assertEqual(P.marker_of(props), "room")
        self.assertNotIn("socket", props)
        P.set_marker(props, "none")
        self.assertEqual(props, {"Outline.width": 2})

    def test_field_keys_are_level_loaders(self):
        self.assertTrue(P.is_field_key("Outline.width"))
        self.assertFalse(P.is_field_key("outline.width"))
        self.assertFalse(P.is_field_key(".width"))
        self.assertFalse(P.is_field_key("prefab"))
        self.assertFalse(P.is_field_key("Lamp.PointLight.range"))
        self.assertFalse(P.is_field_key("Post/lamp.PointLight.range"))
        self.assertEqual(P.split_field("MaterialParams.tint.r"), ("MaterialParams", "tint.r"))

    def test_values_by_kind(self):
        ok = [("int", 3), ("int", 3.0), ("long", -2), ("float", 1), ("double", 0.5), ("boolean", False),
              ("string", ""), ("color", "#ff8800"), ("color", "FF8800CC"), ("color", {"r": 1, "g": 0, "b": 0}),
              ("vector2", [1, 2]), ("vector3", [1, 2, 3]), ("vector3", {"x": 1}), ("rotation", [90, 0, 0]),
              ("rectangle", {"x": 0, "y": 0, "width": 2, "height": 1}), ("floats", []), ("floats", [1, 2.5]),
              ("stringMap", {"winter": "trees/bare"})]
        for kind, value in ok:
            self.assertIsNone(P.value_problem(kind, value), (kind, value))
        self.assertIsNone(P.value_problem("enum", "BOX", ["CIRCLE", "BOX"]))
        bad = [("int", 2.5, "whole number"), ("int", True, "a number"), ("float", "1", "a number"),
               ("boolean", 1, "true or false"), ("string", 3, "a string"), ("color", "#ff88", "is not a colour"),
               ("vector3", [1, 2], "a vector"), ("rotation", [0, 0, 0, 1], "a rotation"),
               ("rectangle", [0, 0, 1, 1], "a rectangle"), ("floats", ["a"], "a list of numbers"),
               ("stringMap", {"a": 1}, "a map of strings"), ("int", 2 ** 31, "whole number")]
        for kind, value, words in bad:
            self.assertIn(words, P.value_problem(kind, value), (kind, value))
        self.assertIn('"SQUARE" is not a enum (one of CIRCLE, BOX)',
                      P.value_problem("enum", "SQUARE", ["CIRCLE", "BOX"]))

    def test_help_of_a_field(self):
        self.assertEqual(P.help_text(None), "")
        self.assertEqual(P.help_text({"kind": "float", "default": 1}), "")
        self.assertEqual(P.help_text({"help": "how far it reaches", "unit": "m", "min": 0}),
                         "how far it reaches; in m; at least 0")
        self.assertEqual(P.help_text({"min": 0, "max": 1.5}), "0 to 1.5")

    def test_words_are_set_and_removed(self):
        props = {"hidden": True}
        P.set_word(props, "body", "mesh")
        self.assertEqual(props, {"hidden": True, "body": "mesh"})
        P.set_word(props, "body", "none")
        P.set_word(props, "body", "none")
        self.assertEqual(props, {"hidden": True})

    def test_words_come_from_the_schema(self):
        with tempfile.TemporaryDirectory() as folder:
            path = os.path.join(folder, "schema.json")
            with open(path, "w", encoding="utf-8") as f:
                f.write('{ "version": 1, "components": {}, "levelWords": { "body": ["box", "mesh"] } }')
            self.assertEqual(Project("", path).words, {"body": ["box", "mesh"]})
        self.assertEqual(Project("", path).words, {}, "the file is gone")

    def test_defaults_become_property_values(self):
        self.assertEqual(P.default_value({"kind": "vector3", "default": [0, 0, 1]}), [0.0, 0.0, 1.0])
        self.assertEqual(P.default_value({"kind": "float", "default": 0.5}), 0.5)


if __name__ == "__main__":
    unittest.main()
