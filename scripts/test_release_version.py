import unittest

from release_version import next_version, parse_version, version_code


class ReleaseVersionTests(unittest.TestCase):
    def test_increments_minor_by_one_tenth(self):
        self.assertEqual(next_version("1.0"), "1.1")
        self.assertEqual(next_version("1.8"), "1.9")

    def test_rolls_over_after_one_decimal_digit(self):
        self.assertEqual(next_version("1.9"), "2.0")

    def test_android_version_code_increases(self):
        self.assertEqual(version_code("1.0"), 100)
        self.assertEqual(version_code("1.1"), 110)
        self.assertGreater(version_code("2.0"), version_code("1.9"))

    def test_rejects_versions_that_cannot_advance_by_exactly_point_one(self):
        with self.assertRaises(ValueError):
            parse_version("1.10")
        with self.assertRaises(ValueError):
            parse_version("1.0.1")


if __name__ == "__main__":
    unittest.main()
