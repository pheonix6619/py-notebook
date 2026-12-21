"""Embedded py-nb Python 3.13 kernel for Android (Chaquopy).

Provides persistent shared-namespace execution for both notebook cells and
the interactive REPL console, live RSS memory telemetry, Matplotlib figure
capture to disk + base64, structured pandas DataFrame extraction, Jedi
live-namespace completion, AST diagnostics, and a stdlib pure-Python %pip
wheel installer into `user_pkgs`.
"""

from __future__ import annotations

import ast
import base64
import ctypes
import importlib.metadata
import io
import json
import os
import re
import shutil
import sys
import threading
import time
import traceback
import urllib.parse
import urllib.request
import zipfile
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path

ASSETS_DIR = Path(__file__).resolve().parent / "assets"
WELCOME_IPYNB = ASSETS_DIR / "welcome.ipynb"

ROOT_DIR = Path.cwd()
USER_PKGS_DIR = Path.cwd() / "user_pkgs"
_KERNEL: "InProcessKernel | None" = None
_INIT_LOCK = threading.Lock()


def _rss_memory_mb() -> float:
    """Read resident set size from Linux /proc/self/statm without psutil."""
    try:
        statm = Path("/proc/self/statm").read_text(encoding="ascii").split()
        pages = int(statm[1])
        page_size = os.sysconf("SC_PAGE_SIZE")
        return round((pages * page_size) / (1024 * 1024), 1)
    except Exception:
        return 0.0


def _installed_packages() -> dict[str, str]:
    pkgs: dict[str, str] = {}
    for pkg in (
        "numpy",
        "pandas",
        "matplotlib",
        "pillow",
        "jedi",
        "parso",
        "seaborn",
        "sympy",
        "openpyxl",
        "requests",
    ):
        try:
            pkgs[pkg] = importlib.metadata.version(pkg)
        except importlib.metadata.PackageNotFoundError:
            pass
    return pkgs


def _norm_pkg(name: str) -> str:
    return re.sub(r"[-_.]+", "-", name).lower()


def _parse_req_name(spec: str) -> str | None:
    spec = spec.split(";", 1)[0].strip()
    if not spec or "extra ==" in spec or "extra==" in spec:
        return None
    m = re.match(r"^([A-Za-z0-9][A-Za-z0-9._-]*)", spec)
    return m.group(1) if m else None


def _is_installed(name: str) -> bool:
    for mod in (name, _norm_pkg(name), name.replace("-", "_")):
        try:
            importlib.metadata.version(mod)
            return True
        except importlib.metadata.PackageNotFoundError:
            continue
    return False


def _install_pure_wheel(raw_spec: str, target_dir: Path, visited: set[str] | None = None) -> list[str]:
    if visited is None:
        visited = set()

    logs: list[str] = []
    if "==" in raw_spec:
        pkg_name, req_ver = [x.strip() for x in raw_spec.split("==", 1)]
    else:
        pkg_name, req_ver = raw_spec.strip(), ""

    norm = _norm_pkg(pkg_name)
    if not norm or norm in visited:
        return logs
    visited.add(norm)

    if _is_installed(norm) and not req_ver:
        logs.append(f"Requirement already satisfied: {pkg_name}")
        return logs

    url = (
        f"https://pypi.org/pypi/{urllib.parse.quote(norm)}/{urllib.parse.quote(req_ver)}/json"
        if req_ver
        else f"https://pypi.org/pypi/{urllib.parse.quote(norm)}/json"
    )
    req = urllib.request.Request(url, headers={"User-Agent": "py-nb/1.0"})
    with urllib.request.urlopen(req, timeout=20) as resp:
        meta = json.loads(resp.read().decode("utf-8"))

    info = meta.get("info", {})
    version = info.get("version", "")
    urls = meta.get("urls", [])
    wheel = None
    for file_info in urls:
        fname = file_info.get("filename", "")
        if fname.endswith("-py3-none-any.whl") or fname.endswith("-py2.py3-none-any.whl"):
            wheel = file_info
            break

    if wheel is None:
        raise RuntimeError(
            f"'{pkg_name}' has no pure-Python wheel on PyPI (native C/C++ packages must be bundled at build time)."
        )

    for dep_spec in info.get("requires_dist") or []:
        dep_name = _parse_req_name(dep_spec)
        if dep_name and not _is_installed(dep_name):
            logs.extend(_install_pure_wheel(dep_name, target_dir, visited))

    logs.append(f"Downloading {wheel['filename']}...")
    wreq = urllib.request.Request(wheel["url"], headers={"User-Agent": "py-nb/1.0"})
    with urllib.request.urlopen(wreq, timeout=30) as wresp:
        whl_bytes = wresp.read()

    target_dir.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(io.BytesIO(whl_bytes)) as zf:
        for member in zf.infolist():
            if member.is_dir():
                continue
            dest = (target_dir / member.filename).resolve()
            if not str(dest).startswith(str(target_dir.resolve())):
                continue
            dest.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(member) as src, open(dest, "wb") as dst:
                shutil.copyfileobj(src, dst)

    importlib.invalidate_caches()
    logs.append(f"Successfully installed {norm}-{version}")
    return logs


def _run_pip_magic(arg_str: str) -> tuple[str, str]:
    tokens = arg_str.split()
    if not tokens:
        return ("Usage: %pip install <pkg> | %pip list | %pip uninstall <pkg>\n", "")

    cmd = tokens[0].lower()
    if cmd == "list":
        lines = [
            f"{d.metadata['Name']}=={d.version}"
            for d in sorted(importlib.metadata.distributions(), key=lambda x: (x.metadata["Name"] or "").lower())
            if d.metadata.get("Name")
        ]
        return ("\n".join(lines) + "\n", "")

    if cmd == "install":
        pkgs = [t for t in tokens[1:] if not t.startswith("-")]
        if not pkgs:
            return ("", "Specify at least one package name, e.g. %pip install sympy\n")
        out_lines: list[str] = []
        err_lines: list[str] = []
        for spec in pkgs:
            try:
                out_lines.extend(_install_pure_wheel(spec, USER_PKGS_DIR))
            except Exception as exc:
                err_lines.append(f"ERROR installing {spec}: {exc}")
        return ("\n".join(out_lines) + ("\n" if out_lines else ""), "\n".join(err_lines) + ("\n" if err_lines else ""))

    if cmd == "uninstall":
        pkgs = [t for t in tokens[1:] if not t.startswith("-")]
        removed: list[str] = []
        for pkg in pkgs:
            norm = _norm_pkg(pkg).replace("-", "_")
            for item in list(USER_PKGS_DIR.iterdir()) if USER_PKGS_DIR.exists() else []:
                if item.name.lower().startswith(norm):
                    if item.is_dir():
                        shutil.rmtree(item, ignore_errors=True)
                    else:
                        item.unlink(missing_ok=True)
                    removed.append(item.name)
        importlib.invalidate_caches()
        if removed:
            return (f"Removed from user_pkgs: {', '.join(removed)}\n", "")
        return ("", "Package not found in user_pkgs (bundled APK packages cannot be uninstalled at runtime).\n")

    return ("", f"Unsupported %pip subcommand '{cmd}'. Supported: install, list, uninstall.\n")


def _configure_matplotlib() -> None:
    os.environ["MPLBACKEND"] = "Agg"
    if "matplotlib" in sys.modules:
        try:
            sys.modules["matplotlib"].use("Agg", force=False)
        except Exception:
            pass


def _harvest_figures(outputs_dir: Path, counter_start: int) -> tuple[list[dict], int]:
    outputs: list[dict] = []
    counter = counter_start
    if "matplotlib.pyplot" not in sys.modules:
        return outputs, counter
    try:
        plt = sys.modules["matplotlib.pyplot"]
        fig_nums = list(plt.get_fignums())
        outputs_dir.mkdir(parents=True, exist_ok=True)
        for num in fig_nums:
            fig = plt.figure(num)
            buf = io.BytesIO()
            fig.savefig(buf, format="png", dpi=144, bbox_inches="tight", facecolor=fig.get_facecolor())
            raw = buf.getvalue()
            buf.close()

            counter += 1
            rel_path = f"outputs/plot_{counter:03d}.png"
            (outputs_dir.parent / rel_path).write_bytes(raw)

            outputs.append(
                {
                    "output_type": "display_data",
                    "data": {"image/png": base64.b64encode(raw).decode("ascii"), "text/plain": f"<Figure {num}>"},
                    "metadata": {"saved_path": rel_path},
                }
            )
        if fig_nums:
            plt.close("all")
    except Exception as exc:
        outputs.append({"output_type": "stream", "name": "stderr", "text": f"[Figure capture error: {exc}]\n"})
    return outputs, counter


def _extract_dataframe_table(value: object) -> dict | None:
    pd_mod = sys.modules.get("pandas")
    if pd_mod is None:
        return None
    try:
        if isinstance(value, pd_mod.Series):
            df = value.to_frame()
        elif isinstance(value, pd_mod.DataFrame):
            df = value
        else:
            return None

        total_rows, total_cols = df.shape
        head_df = df.iloc[:60, :20]
        headers = [str(head_df.index.name or "")] + [str(c) for c in head_df.columns]
        rows: list[list[str]] = []
        for idx, row_vals in zip(head_df.index, head_df.itertuples(index=False, name=None)):
            rows.append([str(idx)] + ["" if v is None else str(v) for v in row_vals])
        return {
            "headers": headers,
            "rows": rows,
            "total_rows": int(total_rows),
            "total_cols": int(total_cols),
        }
    except Exception:
        return None


def _format_value(value: object) -> tuple[dict, dict | None]:
    data: dict[str, str] = {}
    table = _extract_dataframe_table(value)
    try:
        if hasattr(value, "_repr_html_"):
            html = value._repr_html_()
            if isinstance(html, str) and html.strip():
                data["text/html"] = html
    except Exception:
        pass
    try:
        data["text/plain"] = repr(value)
    except Exception:
        data["text/plain"] = str(type(value))
    return data, table


def _format_traceback(exc: BaseException, filename: str = "<cell>") -> dict:
    frames = traceback.extract_tb(exc.__traceback__)
    filtered = [f for f in frames if f.filename == filename] or frames
    lines = ["Traceback (most recent call last):\n"]
    lines.extend(traceback.format_list(filtered))
    lines.extend(traceback.format_exception_only(type(exc), exc))
    return {
        "output_type": "error",
        "ename": type(exc).__name__,
        "evalue": str(exc),
        "traceback": lines,
    }


def _unsupported_input(*_args, **_kwargs):
    raise RuntimeError("Interactive input() is not supported inside notebook cells.")


class InProcessKernel:
    def __init__(self, cwd: Path) -> None:
        self.cwd = cwd
        self._lock = threading.Lock()
        self.namespace: dict = {"__name__": "__main__", "input": _unsupported_input}
        self.exec_count = 0
        self.plot_counter = 0
        self.busy = False
        self._exec_tid: int | None = None

    def status(self) -> dict:
        return {
            "alive": True,
            "busy": self.busy,
            "exec_count": self.exec_count,
            "python": sys.version.split()[0],
            "rss_mb": _rss_memory_mb(),
            "packages": _installed_packages(),
        }

    def restart(self) -> dict:
        if "matplotlib.pyplot" in sys.modules:
            try:
                sys.modules["matplotlib.pyplot"].close("all")
            except Exception:
                pass
        self.namespace = {"__name__": "__main__", "input": _unsupported_input}
        self.exec_count = 0
        self.busy = False
        return self.status()

    def interrupt(self) -> bool:
        tid = self._exec_tid
        if tid is None:
            return False
        try:
            res = ctypes.pythonapi.PyThreadState_SetAsyncExc(
                ctypes.c_ulong(tid), ctypes.py_object(KeyboardInterrupt)
            )
            return res > 0
        except Exception:
            return False

    def execute(self, code: str) -> dict:
        with self._lock:
            self.exec_count += 1
            self.busy = True
            self._exec_tid = threading.get_ident()
            start = time.perf_counter()
            outputs: list[dict] = []
            status = "ok"
            try:
                self.cwd.mkdir(parents=True, exist_ok=True)
                (self.cwd / "data").mkdir(exist_ok=True)
                (self.cwd / "outputs").mkdir(exist_ok=True)
                os.chdir(self.cwd)

                lines = code.splitlines()
                measure_time = False
                if lines and lines[0].strip() == "%%time":
                    measure_time = True
                    lines = lines[1:]

                py_lines = []
                for line in lines:
                    s = line.strip()
                    if s.startswith("%") and not s.startswith("%%") and not line.startswith(" "):
                        parts = s.split(None, 1)
                        magic = parts[0]
                        arg = parts[1].strip() if len(parts) > 1 else ""
                        if magic == "%pip":
                            out, err = _run_pip_magic(arg)
                            if out:
                                outputs.append({"output_type": "stream", "name": "stdout", "text": out})
                            if err:
                                outputs.append({"output_type": "stream", "name": "stderr", "text": err})
                            continue
                        if magic == "%pwd":
                            outputs.append({"output_type": "stream", "name": "stdout", "text": f"{os.getcwd()}\n"})
                            continue
                        if magic == "%ls":
                            items = sorted(p.name for p in Path(os.getcwd()).iterdir())
                            outputs.append({"output_type": "stream", "name": "stdout", "text": "\n".join(items) + "\n"})
                            continue
                        if magic == "%who":
                            names = sorted(
                                k for k in self.namespace if not k.startswith("_") and k not in ("__builtins__", "input")
                            )
                            outputs.append({"output_type": "stream", "name": "stdout", "text": "  ".join(names) + "\n"})
                            continue
                        if magic == "%reset":
                            self.namespace = {"__name__": "__main__", "input": _unsupported_input}
                            outputs.append({"output_type": "stream", "name": "stdout", "text": "Namespace cleared.\n"})
                            continue
                    py_lines.append(line)

                py_code = "\n".join(py_lines)
                stdout_buf = io.StringIO()
                stderr_buf = io.StringIO()
                result_val = None
                has_result = False

                if py_code.strip():
                    _configure_matplotlib()
                    try:
                        with redirect_stdout(stdout_buf), redirect_stderr(stderr_buf):
                            tree = ast.parse(py_code, filename="<cell>", mode="exec")
                            last_expr = None
                            if tree.body and isinstance(tree.body[-1], ast.Expr):
                                last_expr = tree.body.pop()
                            if tree.body:
                                exec(compile(tree, "<cell>", "exec"), self.namespace)
                            if last_expr is not None:
                                val = eval(compile(ast.Expression(last_expr.value), "<cell>", "eval"), self.namespace)
                                if val is not None:
                                    result_val = val
                                    has_result = True
                                    self.namespace["_"] = val
                    except KeyboardInterrupt:
                        status = "error"
                        outputs.append(
                            {
                                "output_type": "error",
                                "ename": "KeyboardInterrupt",
                                "evalue": "Interrupted",
                                "traceback": ["KeyboardInterrupt: Execution interrupted\n"],
                            }
                        )
                    except BaseException as exc:
                        status = "error"
                        outputs.append(_format_traceback(exc))

                if stdout_buf.getvalue():
                    outputs.append({"output_type": "stream", "name": "stdout", "text": stdout_buf.getvalue()})
                if stderr_buf.getvalue():
                    outputs.append({"output_type": "stream", "name": "stderr", "text": stderr_buf.getvalue()})
                if has_result:
                    fmt_data, table_data = _format_value(result_val)
                    outputs.append(
                        {
                            "output_type": "execute_result",
                            "execution_count": self.exec_count,
                            "data": fmt_data,
                            "table": table_data,
                            "metadata": {},
                        }
                    )

                fig_outputs, self.plot_counter = _harvest_figures(self.cwd / "outputs", self.plot_counter)
                outputs.extend(fig_outputs)

                elapsed_ms = round((time.perf_counter() - start) * 1000, 1)
                if measure_time:
                    outputs.append({"output_type": "stream", "name": "stdout", "text": f"Wall time: {elapsed_ms} ms\n"})

                return {
                    "status": status,
                    "execution_count": self.exec_count,
                    "outputs": outputs,
                    "elapsed_ms": elapsed_ms,
                    "rss_mb": _rss_memory_mb(),
                }
            finally:
                self._exec_tid = None
                self.busy = False

    def complete(self, code: str, cursor_offset: int) -> list[dict]:
        prefix_text = code[: max(0, min(cursor_offset, len(code)))]
        lines = prefix_text.splitlines() or [""]
        if prefix_text.endswith("\n"):
            line_no = len(lines) + 1
            col_no = 0
        else:
            line_no = len(lines)
            col_no = len(lines[-1])

        try:
            import jedi  # type: ignore

            script = jedi.Interpreter(code, namespaces=[self.namespace])
            completions = script.complete(line_no, col_no)
            out: list[dict] = []
            seen: set[str] = set()
            for comp in completions:
                if comp.name.startswith("_") or comp.name in seen:
                    continue
                seen.add(comp.name)
                out.append(
                    {
                        "name": comp.name,
                        "type": comp.type or "name",
                        "complete": comp.complete or "",
                    }
                )
                if len(out) >= 12:
                    break
            return out
        except Exception:
            # Lightweight fallback against active namespace
            match = re.search(r"([A-Za-z_][A-Za-z0-9_]*)\.?([A-Za-z0-9_]*)$", prefix_text)
            if not match:
                return []
            head, tail = match.group(1), match.group(2)
            if "." in match.group(0) and head in self.namespace:
                candidates = [k for k in dir(self.namespace[head]) if not k.startswith("_") and k.startswith(tail)]
                return [{"name": c, "type": "attr", "complete": c[len(tail) :]} for c in candidates[:12]]
            candidates = [k for k in self.namespace if not k.startswith("_") and k.startswith(head)]
            return [{"name": c, "type": "var", "complete": c[len(head) :]} for c in candidates[:12]]

    def diagnostics(self, code: str) -> list[dict]:
        filtered_lines = [
            "" if (ln.strip().startswith("%") and not ln.startswith(" ")) else ln
            for ln in code.splitlines()
        ]
        cleaned = "\n".join(filtered_lines)
        if not cleaned.strip():
            return []
        try:
            ast.parse(cleaned, filename="<cell>", mode="exec")
            return []
        except SyntaxError as err:
            return [
                {
                    "line": int(err.lineno or 1),
                    "column": int(err.offset or 1),
                    "message": err.msg or "Syntax error",
                }
            ]


def init_kernel(notebooks_dir: str, user_pkgs_dir: str) -> str:
    global ROOT_DIR, USER_PKGS_DIR, _KERNEL
    with _INIT_LOCK:
        ROOT_DIR = Path(notebooks_dir).resolve()
        ROOT_DIR.mkdir(parents=True, exist_ok=True)
        (ROOT_DIR / "data").mkdir(exist_ok=True)
        (ROOT_DIR / "outputs").mkdir(exist_ok=True)

        USER_PKGS_DIR = Path(user_pkgs_dir).resolve()
        USER_PKGS_DIR.mkdir(parents=True, exist_ok=True)

        if str(USER_PKGS_DIR) not in sys.path:
            sys.path.insert(0, str(USER_PKGS_DIR))
        if str(ROOT_DIR) not in sys.path:
            sys.path.insert(0, str(ROOT_DIR))

        if not any(ROOT_DIR.glob("*.ipynb")) and WELCOME_IPYNB.exists():
            shutil.copyfile(WELCOME_IPYNB, ROOT_DIR / "welcome.ipynb")

        os.environ.setdefault("MPLBACKEND", "Agg")
        os.environ.setdefault("MPLCONFIGDIR", str(ROOT_DIR / ".mplconfig"))

        if _KERNEL is None:
            _KERNEL = InProcessKernel(ROOT_DIR)
        return json.dumps(_KERNEL.status(), ensure_ascii=False)


def get_runtime_info() -> str:
    assert _KERNEL is not None
    return json.dumps(_KERNEL.status(), ensure_ascii=False)


def execute_code(code: str) -> str:
    assert _KERNEL is not None
    return json.dumps(_KERNEL.execute(code), ensure_ascii=False)


def interrupt_kernel() -> bool:
    return _KERNEL.interrupt() if _KERNEL is not None else False


def restart_kernel() -> str:
    assert _KERNEL is not None
    return json.dumps(_KERNEL.restart(), ensure_ascii=False)


def complete_code(code: str, cursor_offset: int) -> str:
    assert _KERNEL is not None
    return json.dumps(_KERNEL.complete(code, int(cursor_offset)), ensure_ascii=False)


def check_diagnostics(code: str) -> str:
    assert _KERNEL is not None
    return json.dumps(_KERNEL.diagnostics(code), ensure_ascii=False)
