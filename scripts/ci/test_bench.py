# python3 -m unittest scripts/ci/test_bench.py : the macrobenchmark retry is
# only for the known "no renderthread slices" emulator flake.
import os, sys, tempfile, unittest
sys.path.insert(0, os.path.dirname(__file__))
import bench


class FlakeTest(unittest.TestCase):
    def write(self, text):
        f = tempfile.NamedTemporaryFile("w", delete=False, suffix=".txt")
        f.write(text); f.close()
        return f.name

    def test_flake_message_is_retried(self):
        self.assertTrue(bench.is_trace_flake(self.write("java.lang.IllegalStateException: Observed no renderthread slices in trace")))

    def test_other_failures_are_not(self):
        self.assertFalse(bench.is_trace_flake(self.write("FAILURES!!! Assertion failed: startup too slow")))
        self.assertFalse(bench.is_trace_flake("/no/such/file"))


if __name__ == "__main__":
    unittest.main()
