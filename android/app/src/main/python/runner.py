"""Execution bridge for the Android Java editor.

Runs scripts in one persistent namespace by default so later scripts can reuse
values from earlier scripts. All user-facing console text is returned to Java.
"""
import ast
import contextlib
import io
import json
import traceback

_session_globals = None


def reset_namespace():
    global _session_globals
    _session_globals = None


def validate(source):
    try:
        ast.parse(source or "", filename="<editor>")
        return json.dumps({"ok": True}, ensure_ascii=False)
    except (SyntaxError, IndentationError) as error:
        return json.dumps({
            "ok": False,
            "line": error.lineno or 1,
            "column": error.offset or 1,
            "error": error.msg or "Синтаксическая ошибка",
        }, ensure_ascii=False)


def run_scripts(payload, keep_variables=True):
    global _session_globals
    scripts = json.loads(payload) if isinstance(payload, str) else payload
    if not keep_variables or _session_globals is None:
        _session_globals = {"__name__": "__main__"}
    results = []

    for item in scripts:
        name = item.get("name", "script.py")
        source = item.get("code", "")
        output = io.StringIO()
        error_text = None
        error_line = 0
        ok = True
        try:
            with contextlib.redirect_stdout(output), contextlib.redirect_stderr(output):
                exec(compile(source, name, "exec"), _session_globals)
        except BaseException as error:
            ok = False
            error_text = f"{type(error).__name__}: {error}"
            if isinstance(error, SyntaxError):
                error_line = error.lineno or 1
            else:
                frames = traceback.extract_tb(error.__traceback__)
                for frame in reversed(frames):
                    if frame.filename == name:
                        error_line = frame.lineno
                        break
            traceback.print_exc(file=output)

        results.append({
            "id": item.get("id", ""),
            "name": name,
            "ok": ok,
            "line": error_line,
            "error": error_text or "",
            "output": output.getvalue(),
        })
        # Sequential projects stop on the first failing script. This avoids
        # silently running dependent files with an incomplete namespace.
        if not ok:
            break

    return json.dumps(results, ensure_ascii=False)
