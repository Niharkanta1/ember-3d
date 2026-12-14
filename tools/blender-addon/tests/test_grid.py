import math
import unittest

from ember_tools import grid


class GridTest(unittest.TestCase):

    def test_axes_round_trip_and_match_the_exporter(self):
        self.assertEqual(grid.blender_to_gltf(1, 2, 3), (1, 3, -2))
        self.assertEqual(grid.gltf_to_blender(*grid.blender_to_gltf(1, 2, 3)), (1, 2, 3))

    def test_nearest_edge_finds_outer_edges_only(self):
        # A 2 x 1 hall with 12 m cells: cells at x 0 and 12; the edge between them is inner.
        e = grid.nearest_edge(18, 0, 2, 1, 12)
        self.assertEqual((e.cell_x, e.cell_z, e.side, e.distance), (1, 0, 1, 0))
        e = grid.nearest_edge(6, 0, 2, 1, 12)   # the inner edge's middle: outer edge middles are 6 m along X and Z
        self.assertAlmostEqual(e.distance, math.hypot(6, 6))
        self.assertEqual(grid.nearest_edge(0, -6, 2, 1, 12).name(), "cell 0, 0, side -Z")

    def test_snap_puts_sockets_on_the_edge_facing_out(self):
        for (x, z), expected in {(-5.5, 0.3): (-6, 0, -90), (17.6, -0.2): (18, 0, 90),
                                 (12.4, 5.1): (12, 6, 0), (0.2, -5.0): (0, -6, 180)}.items():
            sx, sz, yaw = grid.snap(x, z, 2, 1, 12)
            self.assertAlmostEqual(sx, expected[0])
            self.assertAlmostEqual(sz, expected[1])
            self.assertAlmostEqual(yaw, expected[2])
            edge = grid.nearest_edge(sx, sz, 2, 1, 12)
            fx, fz = math.sin(math.radians(yaw)), math.cos(math.radians(yaw))
            self.assertIsNone(grid.socket_problem(edge, fx, fz))

    def test_tolerances_are_room_modules(self):
        near = grid.nearest_edge(18.04, 0, 2, 1, 12)
        far = grid.nearest_edge(18.06, 0, 2, 1, 12)
        self.assertIsNone(grid.socket_problem(near, 1, 0))
        self.assertIn("0.06 m from the middle", grid.socket_problem(far, 1, 0))
        edge = grid.nearest_edge(18, 0, 2, 1, 12)
        ok = math.radians(9.5)
        bad = math.radians(10.5)
        self.assertIsNone(grid.socket_problem(edge, math.cos(ok), math.sin(ok)))
        self.assertIn("degrees off", grid.socket_problem(edge, math.cos(bad), math.sin(bad)))
        self.assertIn("180 degrees off", grid.socket_problem(edge, 0, 0))


if __name__ == "__main__":
    unittest.main()
