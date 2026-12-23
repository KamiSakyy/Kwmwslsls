import importlib.util
import json
import pathlib
import unittest

RUNNER_PATH = pathlib.Path(__file__).resolve().parents[1] / "android/app/src/main/python/runner.py"
spec = importlib.util.spec_from_file_location("pypocket_runner", RUNNER_PATH)
runner = importlib.util.module_from_spec(spec)
spec.loader.exec_module(runner)


class RunnerTests(unittest.TestCase):
    def setUp(self):
        runner.reset_namespace()

    def test_python_syntax_validation_reports_line(self):
        result = json.loads(runner.validate("if True\n    print('x')"))
        self.assertFalse(result["ok"])
        self.assertEqual(result["line"], 1)

    def test_sequential_scripts_share_namespace_and_capture_output(self):
        payload = [
            {"name": "first.py", "code": "answer = 42\nprint('готово')"},
            {"name": "second.py", "code": "print(answer)"},
        ]
        result = json.loads(runner.run_scripts(json.dumps(payload), True))
        self.assertEqual([item["ok"] for item in result], [True, True])
        self.assertIn("готово", result[0]["output"])
        self.assertIn("42", result[1]["output"])

    def test_queue_stops_at_first_error_and_reports_line(self):
        payload = [
            {"name": "broken.py", "code": "print(1 / 0)"},
            {"name": "never.py", "code": "print('не запускался')"},
        ]
        result = json.loads(runner.run_scripts(json.dumps(payload), True))
        self.assertEqual(len(result), 1)
        self.assertFalse(result[0]["ok"])
        self.assertEqual(result[0]["line"], 1)
        self.assertIn("ZeroDivisionError", result[0]["error"])

    def test_clean_run_resets_previous_variables(self):
        runner.run_scripts(json.dumps([{"name": "one.py", "code": "private_value = 8"}]), True)
        result = json.loads(runner.run_scripts(json.dumps([{"name": "two.py", "code": "print(private_value)"}]), False))
        self.assertFalse(result[0]["ok"])
        self.assertIn("NameError", result[0]["error"])


if __name__ == "__main__":
    unittest.main()
