import contextlib
import io
import traceback


def run(code):
    output = io.StringIO()
    try:
        with contextlib.redirect_stdout(output), contextlib.redirect_stderr(output):
            exec(compile(code, '<editor>', 'exec'), {'__name__': '__main__'})
    except BaseException:
        traceback.print_exc(file=output)
    return output.getvalue() or 'Скрипт завершён без вывода.'
