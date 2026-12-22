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
import hashlib
import importlib.metadata
import io
import json
import os
import re
import shutil
import sys
import threading
import time
import tokenize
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

_MAX_WHEEL_BYTES = 50 * 1024 * 1024
_MAX_REPR_CHARS = 50_000
_MAX_HTML_CHARS = 200_000
_ALLOWED_PYPI_HOSTS = {"pypi.org", "files.pythonhosted.org"}
_SAFE_PKG_SPEC_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]*(?:==[A-Za-z0-9][A-Za-z0-9.+_-]*)?$")
_SUPPORTED_MAGICS = {"%pip", "%pwd", "%ls", "%who", "%whos", "%reset", "%matplotlib"}

_SET_ASYNC_EXC = ctypes.pythonapi.PyThreadState_SetAsyncExc
_SET_ASYNC_EXC.argtypes = [ctypes.c_ulong, ctypes.py_object]
_SET_ASYNC_EXC.restype = ctypes.c_int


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
    featured = (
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
    )
    for pkg in featured:
        try:
            pkgs[pkg] = importlib.metadata.version(pkg)
        except importlib.metadata.PackageNotFoundError:
            pass
    # Also surface user-installed packages placed inside USER_PKGS_DIR
    try:
        if USER_PKGS_DIR.exists():
            for dist_info in sorted(USER_PKGS_DIR.glob("*.dist-info")):
                meta_file = dist_info / "METADATA"
                if not meta_file.is_file():
                    continue
                name = ""
                ver = ""
                for line in meta_file.read_text(encoding="utf-8", errors="ignore").splitlines():
                    if line.startswith("Name:") and not name:
                        name = line.split(":", 1)[1].strip()
                    elif line.startswith("Version:") and not ver:
                        ver = line.split(":", 1)[1].strip()
                    if name and ver:
                        pkgs.setdefault(name.lower(), ver)
                        break
    except Exception:
        pass
    return pkgs


def _norm_pkg(name: str) -> str:
    return re.sub(r"[-_.]+", "-", name).lower()


def _marker_matches(marker: str) -> bool:
    """Evaluate common PEP 508 environment markers without external deps."""
    m = marker.strip()
    if not m:
        return True
    if "extra" in m:
        return False
    # Handle python_version comparisons conservatively
    py_ver = f"{sys.version_info.major}.{sys.version_info.minor}"
    py_tuple = (sys.version_info.major, sys.version_info.minor)
    for op, target in re.findall(r'python_version\s*(<=|>=|<|>|==|!=)\s*["\']([0-9.]+)["\']', m):
        parts = tuple(int(p) for p in target.split(".")[:2] if p.isdigit())
        if len(parts) == 1:
            parts = (parts[0], 0)
        if op == "<" and not (py_tuple < parts):
            return False
        if op == "<=" and not (py_tuple <= parts):
            return False
        if op == ">" and not (py_tuple > parts):
            return False
        if op == ">=" and not (py_tuple >= parts):
            return False
        if op == "==" and py_ver != target and py_tuple != parts:
            return False
        if op == "!=" and (py_ver == target or py_tuple == parts):
            return False
    for plat_op, plat_val in re.findall(r'sys_platform\s*(==|!=)\s*["\']([^"\']+)["\']', m):
        if plat_op == "==" and sys.platform != plat_val:
            return False
        if plat_op == "!=" and sys.platform == plat_val:
            return False
    for os_op, os_val in re.findall(r'os_name\s*(==|!=)\s*["\']([^"\']+)["\']', m):
        if os_op == "==" and os.name != os_val:
            return False
        if os_op == "!=" and os.name == os_val:
            return False
    if "platform_machine" in m and "win32" in m:
        return False
    return True


def _parse_req_name(spec: str) -> str | None:
    parts = spec.split(";", 1)
    req_part = parts[0].strip()
    marker_part = parts[1].strip() if len(parts) > 1 else ""
    if not req_part:
        return None
    if marker_part and not _marker_matches(marker_part):
        return None
    m = re.match(r"^([A-Za-z0-9][A-Za-z0-9._-]*)", req_part)
    return m.group(1) if m else None


def _is_installed(name: str) -> bool:
    for mod in (name, _norm_pkg(name), name.replace("-", "_")):
        try:
            importlib.metadata.version(mod)
            return True
        except importlib.metadata.PackageNotFoundError:
            continue
    return False


class _SafeHttpsRedirectHandler(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        parsed = urllib.parse.urlparse(newurl)
        if parsed.scheme != "https" or (parsed.hostname or "").lower() not in _ALLOWED_PYPI_HOSTS:
            raise RuntimeError(f"Blocked unsafe redirect to {newurl}")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def _https_urlopen(url: str, timeout: int):
    parsed = urllib.parse.urlparse(url)
    if parsed.scheme != "https" or (parsed.hostname or "").lower() not in _ALLOWED_PYPI_HOSTS:
        raise RuntimeError(f"Refusing non-PyPI or non-HTTPS URL: {url}")
    opener = urllib.request.build_opener(_SafeHttpsRedirectHandler())
    req = urllib.request.Request(url, headers={"User-Agent": "py-nb/1.0"})
    return opener.open(req, timeout=timeout)


def _install_pure_wheel(raw_spec: str, target_dir: Path, visited: set[str] | None = None) -> list[str]:
    if visited is None:
        visited = set()

    logs: list[str] = []
    cleaned = raw_spec.strip()
    if not _SAFE_PKG_SPEC_RE.match(cleaned):
        raise ValueError(f"Invalid package specification: {raw_spec!r}")

    if "==" in cleaned:
        pkg_name, req_ver = [x.strip() for x in cleaned.split("==", 1)]
    else:
        pkg_name, req_ver = cleaned, ""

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
    with _https_urlopen(url, timeout=20) as resp:
        meta = json.loads(resp.read(10 * 1024 * 1024).decode("utf-8"))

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

    expected_sha = (wheel.get("digests") or {}).get("sha256", "").strip().lower()
    if len(expected_sha) != 64:
        raise RuntimeError(f"PyPI metadata for {wheel.get('filename')} is missing a valid SHA-256 digest.")

    for dep_spec in info.get("requires_dist") or []:
        dep_name = _parse_req_name(dep_spec)
        if dep_name and not _is_installed(dep_name):
            logs.extend(_install_pure_wheel(dep_name, target_dir, visited))

    logs.append(f"Downloading {wheel['filename']}...")
    buf = io.BytesIO()
    sha = hashlib.sha256()
    total = 0
    with _https_urlopen(wheel["url"], timeout=30) as wresp:
        while True:
            chunk = wresp.read(64 * 1024)
            if not chunk:
                break
            total += len(chunk)
            if total > _MAX_WHEEL_BYTES:
                raise RuntimeError(f"Wheel {wheel['filename']} exceeds {_MAX_WHEEL_BYTES // (1024 * 1024)} MB safety limit.")
            buf.write(chunk)
            sha.update(chunk)

    actual_sha = sha.hexdigest().lower()
    if actual_sha != expected_sha:
        raise RuntimeError(f"SHA-256 mismatch for {wheel['filename']} (download rejected).")

    buf.seek(0)
    target_dir.mkdir(parents=True, exist_ok=True)
    target_root = target_dir.resolve()
    with zipfile.ZipFile(buf) as zf:
        for member in zf.infolist():
            if member.is_dir():
                continue
            # Reject symlinks inside wheels
            if ((member.external_attr >> 16) & 0o170000) == 0o120000:
                continue
            if os.path.isabs(member.filename):
                continue
            dest = (target_root / member.filename).resolve()
            if not dest.is_relative_to(target_root) or dest == target_root:
                continue
            dest.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(member) as src, open(dest, "wb") as dst:
                shutil.copyfileobj(src, dst)

    importlib.invalidate_caches()
    logs.append(f"Successfully installed {norm}-{version}")
    return logs


def _uninstall_user_package(pkg: str, target_dir: Path) -> bool:
    norm = _norm_pkg(pkg)
    if not target_dir.exists() or not norm:
        return False
    target_root = target_dir.resolve()
    matched_dist: Path | None = None
    for item in target_root.glob("*.dist-info"):
        meta_file = item / "METADATA"
        if not meta_file.is_file():
            continue
        dist_name = ""
        for line in meta_file.read_text(encoding="utf-8", errors="ignore").splitlines():
            if line.startswith("Name:"):
                dist_name = line.split(":", 1)[1].strip()
                break
        if _norm_pkg(dist_name) == norm:
            matched_dist = item
            break
    if matched_dist is None:
        return False

    record_file = matched_dist / "RECORD"
    if record_file.is_file():
        for row in record_file.read_text(encoding="utf-8", errors="ignore").splitlines():
            rel = row.split(",", 1)[0].strip()
            if not rel:
                continue
            candidate = (target_root / rel).resolve()
            if candidate.is_relative_to(target_root) and candidate.is_file():
                candidate.unlink(missing_ok=True)
    shutil.rmtree(matched_dist, ignore_errors=True)
    # Clean up empty top-level directories inside user_pkgs
    for child in list(target_root.iterdir()):
        if child.is_dir():
            try:
                if not any(child.rglob("*")):
                    shutil.rmtree(child, ignore_errors=True)
            except Exception:
                pass
    return True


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
            if _uninstall_user_package(pkg, USER_PKGS_DIR):
                removed.append(pkg)
        importlib.invalidate_caches()
        if removed:
            return (
                f"Removed from user_pkgs: {', '.join(removed)}. Restart the kernel to unload already-imported modules.\n",
                "",
            )
        return ("", "Package not found in user_pkgs (bundled APK packages cannot be uninstalled at runtime).\n")

    return ("", f"Unsupported %pip subcommand '{cmd}'. Supported: install, list, uninstall.\n")


def _configure_matplotlib() -> None:
    os.environ["MPLBACKEND"] = "Agg"
    if "matplotlib" in sys.modules:
        try:
            sys.modules["matplotlib"].use("Agg", force=False)
            if "matplotlib.pyplot" in sys.modules:
                plt = sys.modules["matplotlib.pyplot"]
                plt.show = lambda *_a, **_kw: None
        except Exception:
            pass


def _next_plot_counter(outputs_dir: Path) -> int:
    highest = 0
    if outputs_dir.exists():
        for entry in outputs_dir.glob("plot_*.png"):
            m = re.match(r"^plot_(\d+)\.png$", entry.name)
            if m:
                highest = max(highest, int(m.group(1)))
    return highest


def _harvest_figures(outputs_dir: Path, counter_start: int) -> tuple[list[dict], int]:
    outputs: list[dict] = []
    counter = counter_start
    if "matplotlib.pyplot" not in sys.modules:
        return outputs, counter
    plt = sys.modules["matplotlib.pyplot"]
    fig_nums: list[int] = []
    try:
        fig_nums = list(plt.get_fignums())
        outputs_dir.mkdir(parents=True, exist_ok=True)
        for num in fig_nums:
            fig = plt.figure(num)
            buf = io.BytesIO()
            fig.savefig(buf, format="png", dpi=144, bbox_inches="tight", facecolor=fig.get_facecolor())
            raw = buf.getvalue()
            buf.close()

            counter += 1
            file_name = f"plot_{counter:03d}.png"
            (outputs_dir / file_name).write_bytes(raw)

            outputs.append(
                {
                    "output_type": "display_data",
                    "data": {"image/png": base64.b64encode(raw).decode("ascii"), "text/plain": f"<Figure {num}>"},
                    "metadata": {"saved_path": f"outputs/{file_name}"},
                }
            )
    except Exception as exc:
        outputs.append({"output_type": "stream", "name": "stderr", "text": f"[Figure capture error: {exc}]\n"})
    finally:
        if fig_nums:
            try:
                plt.close("all")
            except Exception:
                pass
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


def _truncate_text(text: str, limit: int) -> str:
    if len(text) <= limit:
        return text
    return text[:limit] + f"\n... [truncated {len(text) - limit} chars]"


def _format_value(value: object) -> tuple[dict, dict | None]:
    data: dict[str, str] = {}
    table = _extract_dataframe_table(value)
    try:
        if not isinstance(value, type) and hasattr(value, "_repr_html_"):
            html = value._repr_html_()
            if isinstance(html, str) and html.strip() and len(html) <= _MAX_HTML_CHARS:
                data["text/html"] = html
    except Exception:
        pass
    try:
        data["text/plain"] = _truncate_text(repr(value), _MAX_REPR_CHARS)
    except Exception:
        data["text/plain"] = str(type(value))
    return data, table


def _format_traceback(exc: BaseException, filename: str = "<cell>") -> dict:
    if isinstance(exc, SyntaxError):
        tb_lines = ["Traceback (most recent call last):\n"]
        tb_lines.extend(traceback.format_exception_only(type(exc), exc))
        return {
            "output_type": "error",
            "ename": type(exc).__name__,
            "evalue": str(exc),
            "traceback": tb_lines,
        }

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


def _find_string_interior_lines(code: str) -> set[int]:
    """Return 0-based line indexes that lie inside a multiline string literal."""
    interior: set[int] = set()
    try:
        for tok in tokenize.generate_tokens(io.StringIO(code).readline):
            if tok.type == tokenize.STRING and tok.start[0] < tok.end[0]:
                for ln in range(tok.start[0] + 1, tok.end[0] + 1):
                    interior.add(ln - 1)
    except (tokenize.TokenError, IndentationError):
        pass
    return interior


class InProcessKernel:
    def __init__(self, cwd: Path) -> None:
        self.cwd = cwd
        self._lock = threading.Lock()
        self._tid_lock = threading.Lock()
        self.namespace: dict = {"__name__": "__main__", "input": _unsupported_input}
        self.exec_count = 0
        self.plot_counter = _next_plot_counter(cwd / "outputs")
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
        with self._lock:
            if "matplotlib.pyplot" in sys.modules:
                try:
                    sys.modules["matplotlib.pyplot"].close("all")
                except Exception:
                    pass
            self.namespace = {"__name__": "__main__", "input": _unsupported_input}
            self.exec_count = 0
            self.busy = False
            self.plot_counter = _next_plot_counter(self.cwd / "outputs")
            return self.status()

    def interrupt(self) -> bool:
        with self._tid_lock:
            tid = self._exec_tid
            if tid is None:
                return False
            try:
                res = _SET_ASYNC_EXC(ctypes.c_ulong(tid), ctypes.py_object(KeyboardInterrupt))
                if res > 1:
                    _SET_ASYNC_EXC(ctypes.c_ulong(tid), None)
                    return False
                return res == 1
            except Exception:
                return False

    def execute(self, code: str) -> dict:
        with self._lock:
            self.exec_count += 1
            self.busy = True
            with self._tid_lock:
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
                interior_lines = _find_string_interior_lines(code)
                measure_time = False
                py_lines: list[str] = []

                for idx, line in enumerate(lines):
                    if idx in interior_lines:
                        py_lines.append(line)
                        continue
                    s = line.strip()
                    if idx == 0 and s == "%%time":
                        measure_time = True
                        py_lines.append("")
                        continue
                    if s.startswith("%") and not s.startswith("%%") and not line[:1].isspace():
                        parts = s.split(None, 1)
                        magic = parts[0]
                        arg = parts[1].strip() if len(parts) > 1 else ""
                        if magic in _SUPPORTED_MAGICS:
                            if magic == "%pip":
                                out, err = _run_pip_magic(arg)
                                if out:
                                    outputs.append({"output_type": "stream", "name": "stdout", "text": out})
                                if err:
                                    outputs.append({"output_type": "stream", "name": "stderr", "text": err})
                            elif magic == "%pwd":
                                outputs.append({"output_type": "stream", "name": "stdout", "text": f"{os.getcwd()}\n"})
                            elif magic == "%ls":
                                target = (Path(os.getcwd()) / arg).resolve() if arg else Path(os.getcwd()).resolve()
                                if target.exists() and target.is_dir():
                                    items = sorted(p.name for p in target.iterdir())
                                    outputs.append({"output_type": "stream", "name": "stdout", "text": "\n".join(items) + "\n"})
                                else:
                                    outputs.append({"output_type": "stream", "name": "stderr", "text": f"ls: directory not found: {arg}\n"})
                            elif magic == "%who":
                                names = sorted(
                                    k for k in self.namespace if not k.startswith("_") and k not in ("__builtins__", "input")
                                )
                                outputs.append({"output_type": "stream", "name": "stdout", "text": "  ".join(names) + "\n"})
                            elif magic == "%whos":
                                rows = []
                                for k in sorted(self.namespace):
                                    if k.startswith("_") or k in ("__builtins__", "input"):
                                        continue
                                    v = self.namespace[k]
                                    tname = type(v).__name__
                                    preview = repr(v)
                                    if len(preview) > 48:
                                        preview = preview[:45] + "..."
                                    rows.append(f"{k:<16} {tname:<14} {preview}")
                                header = f"{'Variable':<16} {'Type':<14} Value\n" + "-" * 52 + "\n"
                                outputs.append({"output_type": "stream", "name": "stdout", "text": header + "\n".join(rows) + "\n"})
                            elif magic == "%reset":
                                if "matplotlib.pyplot" in sys.modules:
                                    try:
                                        sys.modules["matplotlib.pyplot"].close("all")
                                    except Exception:
                                        pass
                                self.namespace = {"__name__": "__main__", "input": _unsupported_input}
                                outputs.append({"output_type": "stream", "name": "stdout", "text": "Namespace cleared.\n"})
                            elif magic == "%matplotlib":
                                _configure_matplotlib()
                            py_lines.append("")
                            continue
                    py_lines.append(line)

                py_code = "\n".join(py_lines)
                stdout_buf = io.StringIO()
                stderr_buf = io.StringIO()
                result_val = None
                has_result = False
                pending_error: dict | None = None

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
                        pending_error = {
                            "output_type": "error",
                            "ename": "KeyboardInterrupt",
                            "evalue": "Interrupted",
                            "traceback": ["KeyboardInterrupt: Execution interrupted\n"],
                        }
                    except BaseException as exc:
                        status = "error"
                        pending_error = _format_traceback(exc)

                # Flush stdout/stderr BEFORE any error traceback so output order matches execution.
                if stdout_buf.getvalue():
                    outputs.append({"output_type": "stream", "name": "stdout", "text": stdout_buf.getvalue()})
                if stderr_buf.getvalue():
                    outputs.append({"output_type": "stream", "name": "stderr", "text": stderr_buf.getvalue()})
                if pending_error is not None:
                    outputs.append(pending_error)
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
                with self._tid_lock:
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

        ns_snapshot = self.namespace.copy()
        try:
            import jedi  # type: ignore

            script = jedi.Interpreter(code, namespaces=[ns_snapshot])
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
            # Lightweight fallback against active namespace snapshot
            match = re.search(r"([A-Za-z_][A-Za-z0-9_]*)\.?([A-Za-z0-9_]*)$", prefix_text)
            if not match:
                return []
            head, tail = match.group(1), match.group(2)
            if "." in match.group(0) and head in ns_snapshot:
                candidates = [k for k in dir(ns_snapshot[head]) if not k.startswith("_") and k.startswith(tail)]
                return [{"name": c, "type": "attr", "complete": c[len(tail) :]} for c in candidates[:12]]
            candidates = [k for k in ns_snapshot if not k.startswith("_") and k.startswith(head)]
            return [{"name": c, "type": "var", "complete": c[len(head) :]} for c in candidates[:12]]

    def diagnostics(self, code: str) -> list[dict]:
        interior_lines = _find_string_interior_lines(code)
        filtered_lines = []
        for idx, ln in enumerate(code.splitlines()):
            if idx in interior_lines:
                filtered_lines.append(ln)
                continue
            s = ln.strip()
            if idx == 0 and s == "%%time":
                filtered_lines.append("")
                continue
            if s.startswith("%") and not s.startswith("%%") and not ln[:1].isspace():
                magic = s.split(None, 1)[0]
                if magic in _SUPPORTED_MAGICS:
                    filtered_lines.append("")
                    continue
            filtered_lines.append(ln)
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


def _require_kernel() -> InProcessKernel:
    if _KERNEL is None:
        raise RuntimeError("Python kernel is not initialized.")
    return _KERNEL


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
            sys.path.append(str(USER_PKGS_DIR))
        if str(ROOT_DIR) not in sys.path:
            sys.path.append(str(ROOT_DIR))

        if not any(ROOT_DIR.glob("*.ipynb")) and WELCOME_IPYNB.exists():
            shutil.copyfile(WELCOME_IPYNB, ROOT_DIR / "welcome.ipynb")

        os.environ.setdefault("MPLBACKEND", "Agg")
        os.environ.setdefault("MPLCONFIGDIR", str(ROOT_DIR / ".mplconfig"))

        if _KERNEL is None:
            _KERNEL = InProcessKernel(ROOT_DIR)
        else:
            _KERNEL.cwd = ROOT_DIR
        return json.dumps(_KERNEL.status(), ensure_ascii=False)


def get_runtime_info() -> str:
    return json.dumps(_require_kernel().status(), ensure_ascii=False)


def execute_code(code: str) -> str:
    return json.dumps(_require_kernel().execute(code), ensure_ascii=False)


def install_package(package_spec: str) -> str:
    cleaned = package_spec.strip()
    if not _SAFE_PKG_SPEC_RE.match(cleaned):
        return json.dumps(
            {
                "status": "error",
                "execution_count": _require_kernel().exec_count,
                "elapsed_ms": 0.0,
                "rss_mb": _rss_memory_mb(),
                "outputs": [
                    {
                        "output_type": "stream",
                        "name": "stderr",
                        "text": f"Invalid package name: {cleaned!r}\n",
                    }
                ],
            },
            ensure_ascii=False,
        )
    start = time.perf_counter()
    out_text, err_text = _run_pip_magic(f"install {cleaned}")
    outputs: list[dict] = []
    if out_text:
        outputs.append({"output_type": "stream", "name": "stdout", "text": out_text})
    if err_text:
        outputs.append({"output_type": "stream", "name": "stderr", "text": err_text})
    return json.dumps(
        {
            "status": "error" if err_text else "ok",
            "execution_count": _require_kernel().exec_count,
            "elapsed_ms": round((time.perf_counter() - start) * 1000, 1),
            "rss_mb": _rss_memory_mb(),
            "outputs": outputs,
        },
        ensure_ascii=False,
    )


def interrupt_kernel() -> bool:
    return _KERNEL.interrupt() if _KERNEL is not None else False


def restart_kernel() -> str:
    return json.dumps(_require_kernel().restart(), ensure_ascii=False)


def complete_code(code: str, cursor_offset: int) -> str:
    return json.dumps(_require_kernel().complete(code, int(cursor_offset)), ensure_ascii=False)


def check_diagnostics(code: str) -> str:
    return json.dumps(_require_kernel().diagnostics(code), ensure_ascii=False)
