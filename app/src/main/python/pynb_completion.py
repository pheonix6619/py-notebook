"""Offline VS Code-style Python completion engine for py-nb (Android / Chaquopy).

100% offline with zero network/AI dependencies. Combines:
- Jedi live-namespace + static analysis (when installed)
- Python keywords, soft keywords, and builtins with concise signatures
- Installed third-party packages, user_pkgs, and stdlib modules for import/from
- Attribute lookup on live objects, imported modules, and dotted submodules
- Curated Python & data-science snippets and next-term contextual suggestions
- Current-cell unexecuted symbol extraction (def, class, imports, assignments)
- data/ file path completion inside string literals
- Prefix + case-insensitive + word-boundary fuzzy matching with match indices
"""

from __future__ import annotations

import ast
import builtins
import importlib.metadata
import importlib.util
import inspect
import keyword
import pkgutil
import re
import sys
import time
from dataclasses import dataclass
from pathlib import Path

_POPULAR_MODULES = (
    "numpy",
    "pandas",
    "matplotlib",
    "matplotlib.pyplot",
    "PIL",
    "seaborn",
    "sympy",
    "scipy",
    "openpyxl",
    "requests",
    "jedi",
    "math",
    "os",
    "sys",
    "json",
    "re",
    "random",
    "datetime",
    "pathlib",
    "collections",
    "itertools",
    "functools",
    "csv",
    "time",
    "statistics",
    "typing",
    "io",
    "hashlib",
    "base64",
    "urllib",
    "urllib.parse",
    "urllib.request",
    "sqlite3",
    "dataclasses",
    "enum",
    "copy",
    "string",
    "decimal",
    "fractions",
    "heapq",
    "bisect",
    "glob",
    "shutil",
    "tempfile",
    "textwrap",
    "unittest",
    "pprint",
    "ast",
    "inspect",
)

_POPULAR_MODULE_RANK: dict[str, int] = {name: len(_POPULAR_MODULES) - i for i, name in enumerate(_POPULAR_MODULES)}

_COMMON_IMPORT_ALIASES: dict[str, str] = {
    "numpy": "np",
    "pandas": "pd",
    "matplotlib.pyplot": "plt",
    "seaborn": "sns",
    "tensorflow": "tf",
    "scipy.stats": "stats",
    "datetime": "dt",
    "collections": "col",
    "pathlib": "pl",
}

_DIST_TO_IMPORT_HINTS: dict[str, tuple[str, ...]] = {
    "pillow": ("PIL", "PIL.Image"),
    "scikit-learn": ("sklearn",),
    "pyyaml": ("yaml",),
    "beautifulsoup4": ("bs4",),
    "opencv-python": ("cv2",),
    "python-dateutil": ("dateutil",),
}

_COMMON_BUILTINS_BOOST: dict[str, int] = {
    "print": 120,
    "len": 110,
    "range": 108,
    "list": 102,
    "dict": 100,
    "set": 95,
    "tuple": 95,
    "str": 104,
    "int": 103,
    "float": 101,
    "bool": 94,
    "sum": 98,
    "min": 96,
    "max": 96,
    "abs": 90,
    "round": 90,
    "sorted": 96,
    "reversed": 84,
    "enumerate": 98,
    "zip": 94,
    "map": 86,
    "filter": 86,
    "any": 88,
    "all": 88,
    "type": 94,
    "isinstance": 92,
    "open": 95,
    "input": 78,
    "format": 80,
    "repr": 78,
    "id": 70,
    "dir": 76,
    "help": 76,
    "hasattr": 74,
    "getattr": 74,
    "setattr": 72,
    "super": 82,
    "Exception": 86,
    "ValueError": 88,
    "TypeError": 86,
    "KeyError": 84,
    "IndexError": 82,
    "RuntimeError": 80,
    "ZeroDivisionError": 78,
    "FileNotFoundError": 80,
    "AttributeError": 78,
    "ImportError": 76,
}

_COMMON_ATTR_BOOST: dict[str, int] = {
    # numpy
    "array": 95,
    "arange": 90,
    "linspace": 88,
    "zeros": 86,
    "ones": 86,
    "empty": 72,
    "eye": 70,
    "mean": 92,
    "std": 88,
    "median": 84,
    "var": 78,
    "sum": 90,
    "min": 84,
    "max": 84,
    "dot": 86,
    "matmul": 80,
    "reshape": 90,
    "transpose": 82,
    "concatenate": 80,
    "sqrt": 86,
    "sin": 82,
    "cos": 82,
    "tan": 76,
    "exp": 78,
    "log": 80,
    "pi": 84,
    "random": 88,
    "shape": 90,
    "dtype": 84,
    "ndim": 76,
    "size": 78,
    # pandas
    "read_csv": 96,
    "read_excel": 88,
    "read_json": 86,
    "DataFrame": 98,
    "Series": 94,
    "concat": 86,
    "merge": 88,
    "to_datetime": 84,
    "head": 96,
    "tail": 90,
    "info": 92,
    "describe": 94,
    "groupby": 90,
    "sort_values": 88,
    "dropna": 86,
    "fillna": 86,
    "value_counts": 90,
    "columns": 90,
    "index": 84,
    "iloc": 90,
    "loc": 90,
    "apply": 86,
    "plot": 92,
    "to_csv": 88,
    "isnull": 82,
    "isna": 84,
    "rename": 82,
    "drop": 84,
    "reset_index": 82,
    "unique": 84,
    "nunique": 82,
    # matplotlib.pyplot
    "figure": 92,
    "subplots": 94,
    "scatter": 90,
    "bar": 88,
    "barh": 78,
    "hist": 88,
    "imshow": 86,
    "xlabel": 90,
    "ylabel": 90,
    "title": 92,
    "legend": 90,
    "grid": 86,
    "xlim": 78,
    "ylim": 78,
    "xticks": 74,
    "yticks": 74,
    "tight_layout": 86,
    "savefig": 88,
    "show": 94,
    "close": 80,
    # str / list / dict
    "append": 95,
    "extend": 88,
    "insert": 82,
    "pop": 86,
    "remove": 82,
    "clear": 76,
    "sort": 88,
    "reverse": 78,
    "copy": 82,
    "split": 94,
    "join": 92,
    "strip": 92,
    "lstrip": 76,
    "rstrip": 76,
    "replace": 90,
    "lower": 92,
    "upper": 92,
    "startswith": 88,
    "endswith": 88,
    "find": 86,
    "count": 84,
    "items": 94,
    "keys": 92,
    "values": 92,
    "get": 94,
    "update": 88,
    "setdefault": 78,
}

_BUILTIN_SIGNATURES: dict[str, tuple[str, str]] = {
    "print": ("(*objects, sep=' ', end='\\n')", "Print objects to the text stream."),
    "len": ("(obj)", "Return the number of items in a container."),
    "range": ("(start, stop[, step])", "Return an immutable sequence of integers."),
    "enumerate": ("(iterable, start=0)", "Yield (index, value) pairs."),
    "zip": ("(*iterables, strict=False)", "Iterate over several iterables in parallel."),
    "map": ("(func, *iterables)", "Apply function to every item of iterable."),
    "filter": ("(function, iterable)", "Filter items where function returns true."),
    "sorted": ("(iterable, *, key=None, reverse=False)", "Return a new sorted list."),
    "reversed": ("(seq)", "Return a reverse iterator."),
    "sum": ("(iterable, /, start=0)", "Sum items of an iterable."),
    "min": ("(iterable, *[, key, default])", "Return the smallest item."),
    "max": ("(iterable, *[, key, default])", "Return the largest item."),
    "abs": ("(x)", "Return the absolute value of a number."),
    "round": ("(number, ndigits=None)", "Round a number to a given precision."),
    "open": ("(file, mode='r', encoding=None)", "Open file and return a stream."),
    "isinstance": ("(obj, class_or_tuple)", "Check if object is an instance of class."),
    "issubclass": ("(cls, class_or_tuple)", "Check if class is a subclass."),
    "type": ("(object)", "Return the type of an object."),
    "getattr": ("(object, name[, default])", "Get a named attribute from an object."),
    "setattr": ("(object, name, value)", "Set a named attribute on an object."),
    "hasattr": ("(object, name)", "Check whether object has named attribute."),
    "list": ("([iterable])", "Create a mutable sequence."),
    "dict": ("(**kwargs)", "Create a mapping dictionary."),
    "set": ("([iterable])", "Create an unordered collection of unique elements."),
    "tuple": ("([iterable])", "Create an immutable sequence."),
    "str": ("(object='')", "Create a string object."),
    "int": ("(x=0, base=10)", "Convert number or string to integer."),
    "float": ("(x=0)", "Convert number or string to float."),
    "bool": ("(x=False)", "Convert value to Boolean."),
    "any": ("(iterable)", "Return True if any element is true."),
    "all": ("(iterable)", "Return True if all elements are true."),
    "format": ("(value, format_spec='')", "Format a value using format_spec."),
    "repr": ("(obj)", "Return the canonical string representation."),
    "dir": ("([object])", "Return list of valid attributes."),
}

_EXCEPTION_NAMES = (
    "Exception",
    "ValueError",
    "TypeError",
    "KeyError",
    "IndexError",
    "ZeroDivisionError",
    "FileNotFoundError",
    "RuntimeError",
    "AttributeError",
    "ImportError",
    "ModuleNotFoundError",
    "NotImplementedError",
    "OSError",
    "StopIteration",
    "KeyboardInterrupt",
)

# (label, insert_text, cursor_back, detail, doc, trigger_contexts)
_SNIPPETS: tuple[tuple[str, str, int, str, str, frozenset[str]], ...] = (
    ("print()", "print()", 1, "snippet · print(...)", "Print expression to output", frozenset({"general", "after_expr"})),
    ('print(f"")', 'print(f"")', 2, "snippet · f-string", "Print formatted f-string", frozenset({"general"})),
    ("for i in range():", "for i in range():\n    ", 6, "snippet · loop", "Counted for-loop", frozenset({"general"})),
    ("for item in :", "for item in :\n    ", 6, "snippet · iterate", "Iterate over collection", frozenset({"general"})),
    ("if :", "if :\n    ", 6, "snippet · branch", "Conditional if block", frozenset({"general"})),
    ("def func():", "def func():\n    ", 6, "snippet · function", "Define a function", frozenset({"general"})),
    ("class Name:", "class Name:\n    def __init__(self):\n        ", 28, "snippet · class", "Define a class", frozenset({"general"})),
    ("try / except", "try:\n    \nexcept Exception as e:\n    print(e)", 30, "snippet · guard", "Exception handling block", frozenset({"general"})),
    ("with open()", 'with open("", "r", encoding="utf-8") as f:\n    ', 35, "snippet · file", "Open file safely", frozenset({"general"})),
    ("import numpy as np", "import numpy as np", 0, "snippet · NumPy", "Import NumPy with standard alias", frozenset({"general", "import_kw"})),
    ("import pandas as pd", "import pandas as pd", 0, "snippet · pandas", "Import pandas with standard alias", frozenset({"general", "import_kw"})),
    ("import matplotlib.pyplot as plt", "import matplotlib.pyplot as plt", 0, "snippet · Matplotlib", "Import pyplot with standard alias", frozenset({"general", "import_kw"})),
    ('pd.read_csv("data/")', 'pd.read_csv("data/")', 2, "snippet · dataset", "Load CSV from workspace data/", frozenset({"general"})),
    ("plt.subplots()", "fig, ax = plt.subplots()", 0, "snippet · plot", "Create figure and axes", frozenset({"general"})),
    ("list comp", "[x for x in ]", 1, "snippet · comprehension", "List comprehension", frozenset({"general", "after_eq"})),
    ("dict comp", "{k: v for k, v in }", 1, "snippet · comprehension", "Dictionary comprehension", frozenset({"general", "after_eq"})),
    ("lambda x:", "lambda x: ", 0, "snippet · anonymous fn", "Inline lambda function", frozenset({"general", "after_eq"})),
)

_MAGIC_COMMANDS: tuple[tuple[str, str, str, int], ...] = (
    ("%pip install ", "magic", "Install pure-Python wheel from PyPI", 0),
    ("%pip list", "magic", "List installed packages", 0),
    ("%pip uninstall ", "magic", "Uninstall package from user_pkgs", 0),
    ("%who", "magic", "List active variable names", 0),
    ("%whos", "magic", "Table of active variables, types & values", 0),
    ("%pwd", "magic", "Print current working directory", 0),
    ("%ls", "magic", "List workspace files", 0),
    ("%ls data", "magic", "List dataset files in data/", 0),
    ("%ls outputs", "magic", "List saved plot files in outputs/", 0),
    ("%reset", "magic", "Clear namespace variables", 0),
    ("%matplotlib", "magic", "Configure Agg Matplotlib backend", 0),
    ("%%time", "magic", "Measure cell execution wall time", 0),
)

_MODULE_CACHE: dict[str, str] | None = None
_MODULE_CACHE_KEY: tuple[float, int, float] | None = None
_MODULE_CACHE_TIME = 0.0
_MODULE_CACHE_TTL_S = 30.0

_KW_SET = frozenset(keyword.kwlist) | frozenset(getattr(keyword, "softkwlist", ()))


@dataclass
class _Candidate:
    name: str
    kind: str
    insert_text: str
    detail: str = ""
    doc: str = ""
    cursor_back: int = 0
    is_snippet: bool = False
    base_boost: int = 0


@dataclass
class _Context:
    kind: str  # general, import_module, from_module, from_import, import_as, attr, magic, path, after_for, after_in, after_except, after_raise, after_eq, after_call_open
    query: str
    replace_start: int
    replace_end: int
    line_no: int
    col_no: int
    target_expr: str = ""
    prev_token: str = ""
    path_prefix: str = ""


def invalidate_module_cache() -> None:
    global _MODULE_CACHE, _MODULE_CACHE_KEY, _MODULE_CACHE_TIME
    _MODULE_CACHE = None
    _MODULE_CACHE_KEY = None
    _MODULE_CACHE_TIME = 0.0


def _discover_modules(user_pkgs_dir: Path | None = None) -> dict[str, str]:
    """Return mapping of importable module name -> short detail string."""
    global _MODULE_CACHE, _MODULE_CACHE_KEY, _MODULE_CACHE_TIME

    user_mtime = 0.0
    if user_pkgs_dir is not None and user_pkgs_dir.exists():
        try:
            user_mtime = user_pkgs_dir.stat().st_mtime
        except OSError:
            pass
    now = time.monotonic()
    cache_key = (user_mtime, len(sys.path), float(len(sys.modules)))
    if _MODULE_CACHE is not None and _MODULE_CACHE_KEY == cache_key and (now - _MODULE_CACHE_TIME) < _MODULE_CACHE_TTL_S:
        return _MODULE_CACHE

    modules: dict[str, str] = {}

    for std_name in getattr(sys, "stdlib_module_names", ()):
        if std_name.startswith("_"):
            continue
        modules[std_name] = "stdlib"

    # Popular stdlib / sci submodules
    for pop in _POPULAR_MODULES:
        if "." in pop:
            root = pop.split(".", 1)[0]
            if root in modules or root in sys.modules:
                modules.setdefault(pop, "module")

    # Installed distributions via importlib.metadata
    try:
        for dist in importlib.metadata.distributions():
            raw_name = (dist.metadata.get("Name") or "").strip()
            ver = (dist.version or "").strip()
            if not raw_name:
                continue
            detail = f"pkg {ver}" if ver else "package"
            norm = raw_name.lower()
            if norm in _DIST_TO_IMPORT_HINTS:
                for imp in _DIST_TO_IMPORT_HINTS[norm]:
                    modules[imp] = detail
            import_guess = raw_name.replace("-", "_")
            if not import_guess.startswith("_"):
                modules[import_guess] = detail
                if import_guess.lower() != import_guess:
                    modules.setdefault(import_guess.lower(), detail)
    except Exception:
        pass

    # Top-level importable packages/modules on sys.path (including user_pkgs)
    try:
        for info in pkgutil.iter_modules():
            name = info.name
            if name.startswith("_") or name in modules:
                continue
            modules[name] = "package" if info.ispkg else "module"
    except Exception:
        pass

    # Already-imported public modules (catches matplotlib.pyplot etc.)
    for mod_name in list(sys.modules.keys()):
        if not mod_name or mod_name.startswith("_") or "._" in mod_name:
            continue
        if mod_name.count(".") <= 1 and mod_name not in modules:
            modules[mod_name] = "loaded"

    _MODULE_CACHE = modules
    _MODULE_CACHE_KEY = cache_key
    _MODULE_CACHE_TIME = now
    return modules


def _discover_submodules(pkg_name: str, modules_only: bool = False) -> list[tuple[str, str]]:
    """List direct child modules (or all public attributes) of pkg_name without importing arbitrary code."""
    results: list[tuple[str, str]] = []
    seen: set[str] = set()
    try:
        spec = importlib.util.find_spec(pkg_name)
    except Exception:
        spec = None

    if spec is not None and spec.submodule_search_locations:
        try:
            for info in pkgutil.iter_modules(list(spec.submodule_search_locations)):
                if info.name.startswith("_") or info.name in seen:
                    continue
                seen.add(info.name)
                results.append((info.name, "package" if info.ispkg else "module"))
        except Exception:
            pass

    mod = sys.modules.get(pkg_name)
    if mod is not None:
        all_names = getattr(mod, "__all__", None)
        names_iter = all_names if isinstance(all_names, (list, tuple)) else dir(mod)
        for name in names_iter:
            if not isinstance(name, str) or name.startswith("_") or name in seen:
                continue
            try:
                val = getattr(mod, name)
                kind = _classify_object(val)
            except Exception:
                if modules_only:
                    continue
                kind = "attribute"
            if modules_only and kind != "module":
                continue
            seen.add(name)
            results.append((name, kind))
    return results


def _classify_object(val: object) -> str:
    if inspect.ismodule(val):
        return "module"
    if inspect.isclass(val):
        return "class"
    if inspect.ismethod(val) or inspect.isbuiltin(val) or inspect.isfunction(val) or callable(val):
        return "function"
    return "variable"


def _object_detail(name: str, val: object) -> str:
    if name in _BUILTIN_SIGNATURES:
        return _BUILTIN_SIGNATURES[name][0]
    if inspect.ismodule(val):
        ver = getattr(val, "__version__", "")
        return f"module {ver}".strip() if isinstance(ver, str) else "module"
    if inspect.isclass(val):
        return f"class {val.__name__}"
    if callable(val):
        try:
            sig = str(inspect.signature(val))
            return sig if len(sig) <= 44 else sig[:41] + "..."
        except (ValueError, TypeError):
            return "callable"
    tname = type(val).__name__
    shape = getattr(val, "shape", None)
    if shape is not None and isinstance(shape, tuple):
        return f"{tname} {shape}"
    return tname


def _fuzzy_match(query: str, candidate: str) -> tuple[int, list[int]] | None:
    """VS Code-style prefix + word-boundary + subsequence fuzzy scoring.

    Returns (score, match_indices) or None if no match.
    """
    if not query:
        return (100, [])

    q_low = query.lower()
    c_low = candidate.lower()
    q_len = len(query)
    c_len = len(candidate)
    if q_len > c_len:
        return None

    # Exact match
    if candidate == query:
        return (1000, list(range(q_len)))
    # Case-sensitive prefix
    if candidate.startswith(query):
        return (900 - min(c_len - q_len, 40), list(range(q_len)))
    # Case-insensitive exact match
    if c_low == q_low:
        return (860, list(range(q_len)))
    # Case-insensitive prefix (e.g. "PR" -> "print")
    if c_low.startswith(q_low):
        return (820 - min(c_len - q_len, 40), list(range(q_len)))

    # Word-boundary / substring check for queries >= 2 chars
    sub_idx = c_low.find(q_low)
    if sub_idx >= 0 and q_len >= 2:
        is_boundary = (
            sub_idx == 0
            or candidate[sub_idx - 1] in ("_", ".", " ")
            or (candidate[sub_idx].isupper() and candidate[sub_idx - 1].islower())
        )
        score = (680 if is_boundary else 540) - sub_idx * 4 - min(c_len - q_len, 30)
        return (score, list(range(sub_idx, sub_idx + q_len)))

    # Subsequence fuzzy match (require >= 2 chars to avoid noisy single-char hits)
    if q_len < 2:
        return None

    indices: list[int] = []
    pos = 0
    score = 320
    prev_match = -2
    for ch in q_low:
        found = c_low.find(ch, pos)
        if found < 0:
            return None
        indices.append(found)
        # Reward consecutive matches and word boundaries
        if found == prev_match + 1:
            score += 40
        elif (
            found == 0
            or candidate[found - 1] in ("_", ".", " ")
            or (candidate[found].isupper() and candidate[found - 1].islower())
        ):
            score += 32
        else:
            score -= (found - pos) * 3
        prev_match = found
        pos = found + 1

    # Penalize overly long gaps or huge candidates
    span = indices[-1] - indices[0] + 1
    if span > max(q_len * 4, 14):
        return None
    score -= min(c_len - q_len, 30)
    return (score, indices)


def _inside_comment_or_string(code_prefix: str) -> tuple[bool, str | None]:
    """Scan code_prefix (including multiline triple-quoted strings) for comments/strings.

    Returns (is_comment, open_string_content_on_current_line_or_None).
    """
    in_quote: str | None = None
    in_comment = False
    escaped = False
    quote_start = -1
    i = 0
    n = len(code_prefix)
    while i < n:
        ch = code_prefix[i]
        if in_comment:
            if ch == "\n":
                in_comment = False
            i += 1
            continue
        if in_quote is not None:
            if escaped:
                escaped = False
                i += 1
                continue
            if ch == "\\":
                escaped = True
                i += 1
                continue
            if len(in_quote) == 3:
                if code_prefix.startswith(in_quote, i):
                    in_quote = None
                    quote_start = -1
                    i += 3
                    continue
                i += 1
                continue
            if ch == in_quote:
                in_quote = None
                quote_start = -1
            elif ch == "\n":
                # Single-quoted string cannot span an unescaped newline; recover cleanly
                in_quote = None
                quote_start = -1
            i += 1
            continue
        if ch == "#":
            in_comment = True
            i += 1
            continue
        if ch in ("'", '"'):
            if code_prefix.startswith(ch * 3, i):
                in_quote = ch * 3
                quote_start = i + 3
                i += 3
                continue
            in_quote = ch
            quote_start = i + 1
        i += 1
    if in_comment:
        return (True, None)
    if in_quote is not None:
        return (False, code_prefix[quote_start:])
    return (False, None)


_LITERAL_ATTR_TYPES: tuple[tuple[str, str], ...] = (
    (r'(?:"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\')', "str"),
    (r"\[[^\]]*\]", "list"),
    (r"\{[^}]*\}", "dict"),
    (r"\([^)]*\)", "tuple"),
)

_BUILTIN_CALL_RETURN_TYPES: dict[str, str] = {
    "str": "str",
    "list": "list",
    "dict": "dict",
    "set": "set",
    "tuple": "tuple",
    "int": "int",
    "float": "float",
    "bool": "bool",
    "complex": "complex",
    "bytes": "bytes",
    "bytearray": "bytearray",
    "frozenset": "frozenset",
    "range": "range",
    "sorted": "list",
    "reversed": "list",
}

_INFERABLE_BUILTIN_TYPES = frozenset(_BUILTIN_CALL_RETURN_TYPES.values())

_REGEX_ASSIGN_RE = re.compile(
    r"^\s*([A-Za-z_][A-Za-z0-9_]*)(?:\s*:\s*([A-Za-z_][A-Za-z0-9_]*)(?:\[[^\]]*\])?)?\s*(?:=(?!=)\s*(.+))?$"
)


def _match_literal_or_call_attr(line_prefix: str) -> tuple[str, str] | None:
    """Detect attribute access on literals or simple builtin constructors.

    Returns (target_type_name, attr_query) or None.
    """
    m_call = re.search(r"\b([A-Za-z_][A-Za-z0-9_]*)\([^()]*\)\.([A-Za-z0-9_]*)$", line_prefix)
    if m_call:
        fn_name, q = m_call.group(1), m_call.group(2)
        if fn_name in _BUILTIN_CALL_RETURN_TYPES:
            return (_BUILTIN_CALL_RETURN_TYPES[fn_name], q)
    for pat, tname in _LITERAL_ATTR_TYPES:
        m = re.search(pat + r"\.([A-Za-z0-9_]*)$", line_prefix)
        if m:
            return (tname, m.group(1))
    return None


def _analyze_context(code: str, cursor_offset: int) -> _Context:
    safe_offset = max(0, min(cursor_offset, len(code)))
    prefix_text = code[:safe_offset]

    if not prefix_text:
        return _Context("empty", "", safe_offset, safe_offset, 1, 0)

    lines = prefix_text.splitlines()
    if prefix_text.endswith("\n"):
        line_no = len(lines) + 1
        col_no = 0
        line_prefix = ""
    else:
        line_no = max(1, len(lines))
        line_prefix = lines[-1] if lines else ""
        col_no = len(line_prefix)

    line_start = safe_offset - len(line_prefix)
    stripped_lead = line_prefix.lstrip()

    # Check comments & strings (multiline-aware)
    is_comment, open_str = _inside_comment_or_string(prefix_text)
    if is_comment:
        return _Context("comment", "", safe_offset, safe_offset, line_no, col_no)
    if open_str is not None:
        if "\n" not in open_str and (open_str.startswith("data/") or open_str == "data"):
            rel_path = open_str[5:] if open_str.startswith("data/") else ""
            if "/" in rel_path:
                subdir_rel, leaf = rel_path.rsplit("/", 1)
            else:
                subdir_rel, leaf = "", rel_path
            return _Context(
                "path",
                leaf,
                safe_offset - len(leaf),
                safe_offset,
                line_no,
                col_no,
                path_prefix=subdir_rel,
            )
        return _Context("string", "", safe_offset, safe_offset, line_no, col_no)

    # Magic commands on line start
    if stripped_lead.startswith("%"):
        q = stripped_lead
        return _Context("magic", q, safe_offset - len(q), safe_offset, line_no, col_no)

    # "import numpy as " or "import numpy as n" -> suggest conventional alias
    m_imp_as_alias = re.match(r"^\s*import\s+([A-Za-z_][A-Za-z0-9_.]*)\s+as\s+([A-Za-z_][A-Za-z0-9_]*)?$", line_prefix)
    if m_imp_as_alias:
        mod_name = m_imp_as_alias.group(1)
        alias_part = m_imp_as_alias.group(2) or ""
        return _Context(
            "import_as_alias",
            alias_part,
            safe_offset - len(alias_part),
            safe_offset,
            line_no,
            col_no,
            target_expr=mod_name,
        )

    # "import numpy " -> suggest "as np"
    m_imp_as = re.match(r"^\s*import\s+([A-Za-z_][A-Za-z0-9_.]*)\s+(a?s?)$", line_prefix)
    if m_imp_as:
        mod_name, as_part = m_imp_as.group(1), m_imp_as.group(2)
        return _Context(
            "import_as",
            as_part,
            safe_offset - len(as_part),
            safe_offset,
            line_no,
            col_no,
            target_expr=mod_name,
        )

    # "from pkg.sub import item1, ite"
    m_from_imp = re.match(r"^\s*from\s+([A-Za-z_][A-Za-z0-9_.]*)\s+import\s+(?:.*,\s*)?([A-Za-z_][A-Za-z0-9_]*)?$", line_prefix)
    if m_from_imp:
        mod_name = m_from_imp.group(1)
        q = m_from_imp.group(2) or ""
        return _Context(
            "from_import",
            q,
            safe_offset - len(q),
            safe_offset,
            line_no,
            col_no,
            target_expr=mod_name,
        )

    # "from pan"
    m_from_mod = re.match(r"^\s*from\s+([A-Za-z_][A-Za-z0-9_.]*)?$", line_prefix)
    if m_from_mod:
        q = m_from_mod.group(1) or ""
        return _Context(
            "from_module",
            q,
            safe_offset - len(q),
            safe_offset,
            line_no,
            col_no,
        )

    # "import os, pa"
    m_imp_mod = re.match(r"^\s*import\s+(?:.*,\s*)?([A-Za-z_][A-Za-z0-9_.]*)?$", line_prefix)
    if m_imp_mod:
        q = m_imp_mod.group(1) or ""
        return _Context(
            "import_module",
            q,
            safe_offset - len(q),
            safe_offset,
            line_no,
            col_no,
        )

    # Attribute access on literals or builtin calls: "".sp, [1, 2].ap, {"a": 1}.g, str(1).up
    lit_attr = _match_literal_or_call_attr(line_prefix)
    if lit_attr is not None:
        target_type, q = lit_attr
        return _Context(
            "attr",
            q,
            safe_offset - len(q),
            safe_offset,
            line_no,
            col_no,
            target_expr=target_type,
        )

    # Attribute access: "np.arr", "df.gr", "foo.bar."
    m_attr = re.search(r"([A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)*)\.([A-Za-z0-9_]*)$", line_prefix)
    if m_attr:
        target = m_attr.group(1)
        q = m_attr.group(2)
        return _Context(
            "attr",
            q,
            safe_offset - len(q),
            safe_offset,
            line_no,
            col_no,
            target_expr=target,
        )

    # Empty or trailing newline: don't spam popup
    if not line_prefix.strip():
        return _Context("empty", "", safe_offset, safe_offset, line_no, col_no)

    # "for i " -> suggest "in "
    if re.match(r"^\s*(?:async\s+)?for\s+[A-Za-z_][A-Za-z0-9_]*(?:\s*,\s*[A-Za-z_][A-Za-z0-9_]*)*\s+$", line_prefix):
        return _Context("after_for_var", "", safe_offset, safe_offset, line_no, col_no, prev_token="for")

    # Contextual next-term after keyword + space
    m_kw_space = re.search(r"\b(for|in|except|raise|if|elif|while|return|assert|with|not|and|or)\s+$", line_prefix)
    if m_kw_space:
        kw = m_kw_space.group(1)
        if kw == "for":
            return _Context("after_for", "", safe_offset, safe_offset, line_no, col_no, prev_token=kw)
        if kw == "in":
            return _Context("after_in", "", safe_offset, safe_offset, line_no, col_no, prev_token=kw)
        if kw == "except":
            return _Context("after_except", "", safe_offset, safe_offset, line_no, col_no, prev_token=kw)
        if kw == "raise":
            return _Context("after_raise", "", safe_offset, safe_offset, line_no, col_no, prev_token=kw)
        return _Context("after_eq", "", safe_offset, safe_offset, line_no, col_no, prev_token=kw)

    # Next-term after assignment / comparison / open paren
    if re.search(r"(?:[=+\-*/<>!,:\[]|==|!=|<=|>=)\s+$", line_prefix):
        return _Context("after_eq", "", safe_offset, safe_offset, line_no, col_no)
    if re.search(r"[A-Za-z_][A-Za-z0-9_.]*\(\s*$", line_prefix):
        # Don't treat function/class definition headers as call sites
        if re.match(r"^\s*(?:async\s+)?(?:def|class)\s+[A-Za-z_][A-Za-z0-9_]*\(\s*$", line_prefix):
            return _Context("empty", "", safe_offset, safe_offset, line_no, col_no)
        fn_m = re.search(r"([A-Za-z_][A-Za-z0-9_.]*)\(\s*$", line_prefix)
        return _Context(
            "after_call_open",
            "",
            safe_offset,
            safe_offset,
            line_no,
            col_no,
            target_expr=fn_m.group(1) if fn_m else "",
        )

    # General identifier prefix
    m_ident = re.search(r"([A-Za-z_][A-Za-z0-9_]*)$", line_prefix)
    if m_ident:
        q = m_ident.group(1)
        return _Context(
            "general",
            q,
            line_start + m_ident.start(1),
            safe_offset,
            line_no,
            col_no,
        )

    return _Context("empty", "", safe_offset, safe_offset, line_no, col_no)


def _extract_local_symbols(code: str) -> list[_Candidate]:
    """Extract variables, functions, classes, and import aliases from current cell text."""
    seen: set[str] = set()
    items: list[_Candidate] = []

    def add(name: str, kind: str, detail: str, boost: int) -> None:
        if not name or name.startswith("_") or name in seen or name in _KW_SET:
            return
        seen.add(name)
        items.append(_Candidate(name=name, kind=kind, insert_text=name, detail=detail, base_boost=boost))

    try:
        tree = ast.parse(code)
        for node in ast.walk(tree):
            if isinstance(node, ast.FunctionDef) or isinstance(node, ast.AsyncFunctionDef):
                args = [a.arg for a in node.args.args]
                add(node.name, "function", f"({', '.join(args)})", 95)
            elif isinstance(node, ast.ClassDef):
                add(node.name, "class", "class", 92)
            elif isinstance(node, ast.Import):
                for alias in node.names:
                    bound = alias.asname or alias.name.split(".", 1)[0]
                    add(bound, "module", f"import {alias.name}", 96)
            elif isinstance(node, ast.ImportFrom):
                for alias in node.names:
                    if alias.name == "*":
                        continue
                    bound = alias.asname or alias.name
                    add(bound, "variable", f"from {node.module or ''}", 90)
            elif isinstance(node, ast.Assign):
                for target in node.targets:
                    if isinstance(target, ast.Name):
                        add(target.id, "variable", "local var", 88)
                    elif isinstance(target, (ast.Tuple, ast.List)):
                        for elt in target.elts:
                            if isinstance(elt, ast.Name):
                                add(elt.id, "variable", "local var", 86)
            elif isinstance(node, ast.AnnAssign) and isinstance(node.target, ast.Name):
                add(node.target.id, "variable", "local var", 88)
            elif isinstance(node, ast.For):
                if isinstance(node.target, ast.Name):
                    add(node.target.id, "variable", "loop var", 84)
        return items
    except SyntaxError:
        pass

    # Regex fallback for incomplete/in-progress cell code
    for m in re.finditer(r"^\s*(?:async\s+)?def\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(([^)]*)\)", code, re.M):
        add(m.group(1), "function", f"({m.group(2).strip()})", 95)
    for m in re.finditer(r"^\s*class\s+([A-Za-z_][A-Za-z0-9_]*)", code, re.M):
        add(m.group(1), "class", "class", 92)
    for m in re.finditer(r"^\s*import\s+([A-Za-z_][A-Za-z0-9_.]*)(?:\s+as\s+([A-Za-z_][A-Za-z0-9_]*))?", code, re.M):
        bound = m.group(2) or m.group(1).split(".", 1)[0]
        add(bound, "module", f"import {m.group(1)}", 96)
    for m in re.finditer(r"^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(?!=)", code, re.M):
        add(m.group(1), "variable", "local var", 88)
    return items


def _resolve_import_aliases(code: str) -> dict[str, str]:
    """Return alias -> real dotted module path mapping declared in the current cell."""
    aliases: dict[str, str] = {}
    try:
        tree = ast.parse(code)
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                for alias in node.names:
                    bound = alias.asname or alias.name.split(".", 1)[0]
                    aliases[bound] = alias.name
            elif isinstance(node, ast.ImportFrom) and node.module and node.level == 0:
                for alias in node.names:
                    if alias.name == "*":
                        continue
                    bound = alias.asname or alias.name
                    aliases[bound] = f"{node.module}.{alias.name}"
        return aliases
    except SyntaxError:
        pass

    for m in re.finditer(r"^\s*import\s+(.+)$", code, re.M):
        clause = m.group(1).split("#", 1)[0]
        for part in clause.split(","):
            pm = re.match(r"^\s*([A-Za-z_][A-Za-z0-9_.]*)(?:\s+as\s+([A-Za-z_][A-Za-z0-9_]*))?\s*$", part)
            if pm:
                mod_name = pm.group(1)
                bound = pm.group(2) or mod_name.split(".", 1)[0]
                aliases[bound] = mod_name
    for m in re.finditer(r"^\s*from\s+([A-Za-z_][A-Za-z0-9_.]*)\s+import\s+(.+)$", code, re.M):
        base_mod = m.group(1)
        clause = m.group(2).split("#", 1)[0]
        for part in clause.split(","):
            pm = re.match(r"^\s*([A-Za-z_][A-Za-z0-9_]*)(?:\s+as\s+([A-Za-z_][A-Za-z0-9_]*))?\s*$", part)
            if pm:
                item_name = pm.group(1)
                bound = pm.group(2) or item_name
                aliases[bound] = f"{base_mod}.{item_name}"
    return aliases


def _strip_inline_comment(text: str) -> str:
    in_q: str | None = None
    esc = False
    for i, ch in enumerate(text):
        if in_q is not None:
            if esc:
                esc = False
            elif ch == "\\":
                esc = True
            elif ch == in_q:
                in_q = None
        elif ch in ("'", '"'):
            in_q = ch
        elif ch == "#":
            return text[:i]
    return text


def _scan_matching_delim(expr: str, open_ch: str, close_ch: str) -> tuple[int, bool, bool]:
    """Scan balanced delimiter starting at index 0.

    Returns (close_index_or_-1, has_top_level_colon, has_top_level_comma).
    """
    depth = 0
    in_q: str | None = None
    esc = False
    has_colon = False
    has_comma = False
    for i in range(1, len(expr)):
        ch = expr[i]
        if in_q is not None:
            if esc:
                esc = False
            elif ch == "\\":
                esc = True
            elif ch == in_q:
                in_q = None
        elif ch in ("'", '"'):
            in_q = ch
        elif ch in "([{":
            depth += 1
        elif ch in ")]}":
            if depth == 0:
                if ch == close_ch:
                    return (i, has_colon, has_comma)
                return (-1, has_colon, has_comma)
            depth -= 1
        elif depth == 0:
            if ch == ":":
                has_colon = True
            elif ch == ",":
                has_comma = True
    return (-1, has_colon, has_comma)


def _infer_method_return_type(recv_type: str | None, attr: str) -> str | None:
    if attr == "copy" and recv_type in ("list", "dict", "set", "bytearray"):
        return recv_type
    if attr in ("split", "rsplit", "splitlines") and recv_type in ("str", "bytes"):
        return "list"
    if attr == "decode" and recv_type in ("bytes", "bytearray"):
        return "str"
    if attr == "encode" and recv_type == "str":
        return "bytes"
    if (
        attr in ("strip", "lstrip", "rstrip", "lower", "upper", "title", "capitalize", "swapcase", "replace", "join", "format")
        and recv_type == "str"
    ):
        return "str"
    return None


def _infer_trailing_method(base_type: str | None, rest: str) -> str | None:
    """Apply trailing .method(...) suffix after a literal/call/name in regex fallback."""
    tail = rest.strip()
    if not tail:
        return base_type
    m_attr = re.match(r"^\.\s*([A-Za-z_][A-Za-z0-9_]*)\s*\(", tail)
    if m_attr:
        return _infer_method_return_type(base_type, m_attr.group(1))
    return None


def _infer_rhs_regex(rhs: str, known_types: dict[str, str], next_lines: list[str] | None = None) -> str | None:
    expr = _strip_inline_comment(rhs).strip()
    if not expr:
        return None
    if expr in ("True", "False"):
        return "bool"
    if expr.startswith("["):
        end_idx, _, _ = _scan_matching_delim(expr, "[", "]")
        if end_idx >= 0:
            return _infer_trailing_method("list", expr[end_idx + 1 :])
        return "list"
    if expr.startswith("("):
        end_idx, _, has_comma = _scan_matching_delim(expr, "(", ")")
        if end_idx < 0:
            return "tuple"
        inner = expr[1:end_idx].strip()
        if not inner or has_comma:
            base_type: str | None = "tuple"
        else:
            base_type = _infer_rhs_regex(inner, known_types)
        return _infer_trailing_method(base_type, expr[end_idx + 1 :])
    if expr.startswith("{"):
        end_idx, has_colon, _ = _scan_matching_delim(expr, "{", "}")
        if end_idx >= 0:
            inner = expr[1:end_idx].strip()
            base_type = "dict" if (not inner or has_colon) else "set"
            return _infer_trailing_method(base_type, expr[end_idx + 1 :])
        # Multiline brace literal: peek ahead until matching '}'
        combined = expr
        if next_lines:
            for extra in next_lines:
                combined += "\n" + _strip_inline_comment(extra)
                end_idx, has_colon, _ = _scan_matching_delim(combined, "{", "}")
                if end_idx >= 0:
                    inner = combined[1:end_idx].strip()
                    return "dict" if (not inner or has_colon) else "set"
        return "dict" if (expr == "{" or has_colon) else "set"
    m_bytes = re.match(r"^(?:[bB][rR]?|[rR][bB])(\"\"\"|'''|'|\")", expr)
    if m_bytes:
        quote = m_bytes.group(1)
        i = m_bytes.end()
        while i < len(expr):
            if expr[i] == "\\":
                i += 2
                continue
            if expr.startswith(quote, i):
                return _infer_trailing_method("bytes", expr[i + len(quote) :])
            i += 1
        return "bytes"
    m_str = re.match(r"^(?:[fFrRuU]{1,2})?(\"\"\"|'''|'|\")", expr)
    if m_str:
        quote = m_str.group(1)
        i = m_str.end()
        while i < len(expr):
            if expr[i] == "\\":
                i += 2
                continue
            if expr.startswith(quote, i):
                return _infer_trailing_method("str", expr[i + len(quote) :])
            i += 1
        return "str"
    if re.match(r"^-?(?:\d[\d_]*\.\d[\d_]*(?:[eE][+-]?\d[\d_]*)?|\d[\d_]*[eE][+-]?\d[\d_]*)$", expr):
        return "float"
    if re.match(r"^-?\d[\d_]*(?:\.\d[\d_]*)?[jJ]$", expr):
        return "complex"
    if re.match(r"^-?(?:0[xX][0-9a-fA-F_]+|0[bB][01_]+|0[oO][0-7_]+|\d[\d_]*)$", expr):
        return "int"
    m_call = re.match(r"^([A-Za-z_][A-Za-z0-9_]*)\s*\(", expr)
    if m_call and m_call.group(1) in _BUILTIN_CALL_RETURN_TYPES:
        base_type = _BUILTIN_CALL_RETURN_TYPES[m_call.group(1)]
        paren_pos = expr.index("(")
        end_idx, _, _ = _scan_matching_delim(expr[paren_pos:], "(", ")")
        if end_idx >= 0:
            return _infer_trailing_method(base_type, expr[paren_pos + end_idx + 1 :])
        return base_type
    m_var_call = re.match(r"^([A-Za-z_][A-Za-z0-9_]*)\s*\.\s*([A-Za-z_][A-Za-z0-9_]*)\s*\(", expr)
    if m_var_call:
        return _infer_method_return_type(known_types.get(m_var_call.group(1)), m_var_call.group(2))
    if re.match(r"^[A-Za-z_][A-Za-z0-9_]*$", expr):
        return known_types.get(expr)
    return None


def _annotation_type_name(ann: ast.expr) -> str | None:
    if isinstance(ann, ast.Name) and ann.id in _INFERABLE_BUILTIN_TYPES:
        return ann.id
    if isinstance(ann, ast.Subscript) and isinstance(ann.value, ast.Name) and ann.value.id in _INFERABLE_BUILTIN_TYPES:
        return ann.value.id
    return None


def _infer_ast_expr_type(expr: ast.expr, known_types: dict[str, str]) -> str | None:
    if isinstance(expr, (ast.List, ast.ListComp)):
        return "list"
    if isinstance(expr, (ast.Dict, ast.DictComp)):
        return "dict"
    if isinstance(expr, (ast.Set, ast.SetComp)):
        return "set"
    if isinstance(expr, ast.Tuple):
        return "tuple"
    if isinstance(expr, ast.JoinedStr):
        return "str"
    if isinstance(expr, ast.Constant):
        val = expr.value
        if isinstance(val, bool):
            return "bool"
        if isinstance(val, int):
            return "int"
        if isinstance(val, float):
            return "float"
        if isinstance(val, complex):
            return "complex"
        if isinstance(val, str):
            return "str"
        if isinstance(val, bytes):
            return "bytes"
        return None
    if isinstance(expr, ast.Name):
        return known_types.get(expr.id)
    if isinstance(expr, ast.UnaryOp) and isinstance(expr.op, (ast.UAdd, ast.USub)):
        inner = _infer_ast_expr_type(expr.operand, known_types)
        return inner if inner in ("int", "float", "complex") else None
    if isinstance(expr, ast.Call):
        if isinstance(expr.func, ast.Name):
            return _BUILTIN_CALL_RETURN_TYPES.get(expr.func.id)
        if isinstance(expr.func, ast.Attribute):
            recv_type = _infer_ast_expr_type(expr.func.value, known_types)
            return _infer_method_return_type(recv_type, expr.func.attr)
        return None
    if isinstance(expr, ast.BinOp):
        left = _infer_ast_expr_type(expr.left, known_types)
        right = _infer_ast_expr_type(expr.right, known_types)
        if isinstance(expr.op, ast.Add) and left == right and left in ("str", "bytes", "list", "tuple"):
            return left
        if isinstance(expr.op, ast.Mult):
            if left in ("str", "bytes", "list", "tuple") and right == "int":
                return left
            if right in ("str", "bytes", "list", "tuple") and left == "int":
                return right
        return None
    return None


def _parse_lenient_ast(code: str, line_no: int) -> ast.Module | None:
    try:
        return ast.parse(code)
    except SyntaxError:
        pass
    lines = code.splitlines()
    idx = line_no - 1
    if 0 <= idx < len(lines):
        # Strip trailing incomplete dot access (e.g. "x." -> "x")
        patched = lines[:]
        stripped = re.sub(r"\.\s*$", "", patched[idx])
        if stripped != patched[idx]:
            patched[idx] = stripped if stripped.strip() else "pass"
            try:
                return ast.parse("\n".join(patched))
            except SyntaxError:
                pass
        # Fallback: replace cursor line with indentation-preserving pass
        indent = re.match(r"^\s*", lines[idx]).group(0)
        patched_pass = lines[:]
        patched_pass[idx] = f"{indent}pass"
        try:
            return ast.parse("\n".join(patched_pass))
        except SyntaxError:
            pass
    if idx > 0:
        try:
            return ast.parse("\n".join(lines[:idx]))
        except SyntaxError:
            pass
    return None


def _apply_named_exprs(node: ast.AST, types: dict[str, str], shadowed: set[str]) -> None:
    for sub in ast.walk(node):
        if isinstance(sub, ast.NamedExpr) and isinstance(sub.target, ast.Name):
            inferred = _infer_ast_expr_type(sub.value, types)
            if inferred is not None:
                types[sub.target.id] = inferred
                shadowed.discard(sub.target.id)
            else:
                types.pop(sub.target.id, None)
                shadowed.add(sub.target.id)


def _infer_local_types_with_shadowed(code: str, line_no: int, col_no: int) -> tuple[dict[str, str], set[str]]:
    """Infer builtin types and explicitly rebound/shadowed unknown names before cursor."""
    types: dict[str, str] = {}
    shadowed: set[str] = set()
    tree = _parse_lenient_ast(code, line_no)
    if tree is not None:
        def bind_name(name: str, inferred: str | None, cur_types: dict[str, str], cur_shadowed: set[str]) -> None:
            if inferred is not None:
                cur_types[name] = inferred
                cur_shadowed.discard(name)
            else:
                cur_types.pop(name, None)
                cur_shadowed.add(name)

        def walk_body(stmts: list[ast.stmt], cur_types: dict[str, str], cur_shadowed: set[str]) -> tuple[dict[str, str], set[str]]:
            for stmt in stmts:
                if stmt.lineno > line_no:
                    return cur_types, cur_shadowed
                if stmt.lineno == line_no and stmt.col_offset >= col_no:
                    return cur_types, cur_shadowed
                if isinstance(stmt, ast.Assign):
                    inferred = _infer_ast_expr_type(stmt.value, cur_types)
                    for target in stmt.targets:
                        if isinstance(target, ast.Name):
                            bind_name(target.id, inferred, cur_types, cur_shadowed)
                elif isinstance(stmt, ast.AnnAssign) and isinstance(stmt.target, ast.Name):
                    inferred = _infer_ast_expr_type(stmt.value, cur_types) if stmt.value is not None else None
                    if inferred is None:
                        inferred = _annotation_type_name(stmt.annotation)
                    bind_name(stmt.target.id, inferred, cur_types, cur_shadowed)
                elif isinstance(stmt, (ast.FunctionDef, ast.AsyncFunctionDef)):
                    end_line = stmt.end_lineno or line_no
                    if stmt.lineno <= line_no <= end_line:
                        inner_types = cur_types.copy()
                        inner_shadowed = cur_shadowed.copy()
                        all_args = (
                            list(stmt.args.posonlyargs)
                            + list(stmt.args.args)
                            + list(stmt.args.kwonlyargs)
                        )
                        if stmt.args.vararg is not None:
                            all_args.append(stmt.args.vararg)
                        if stmt.args.kwarg is not None:
                            all_args.append(stmt.args.kwarg)
                        for arg in all_args:
                            ann_type = _annotation_type_name(arg.annotation) if arg.annotation is not None else None
                            bind_name(arg.arg, ann_type, inner_types, inner_shadowed)
                        return walk_body(stmt.body, inner_types, inner_shadowed)
                elif isinstance(stmt, ast.ClassDef):
                    end_line = stmt.end_lineno or line_no
                    if stmt.lineno <= line_no <= end_line:
                        return walk_body(stmt.body, cur_types.copy(), cur_shadowed.copy())
                elif isinstance(stmt, ast.If):
                    _apply_named_exprs(stmt.test, cur_types, cur_shadowed)
                    walk_body(stmt.body, cur_types, cur_shadowed)
                    walk_body(stmt.orelse, cur_types, cur_shadowed)
                elif isinstance(stmt, ast.While):
                    _apply_named_exprs(stmt.test, cur_types, cur_shadowed)
                    walk_body(stmt.body, cur_types, cur_shadowed)
                    walk_body(stmt.orelse, cur_types, cur_shadowed)
                elif isinstance(stmt, (ast.For, ast.AsyncFor)):
                    walk_body(stmt.body, cur_types, cur_shadowed)
                    walk_body(stmt.orelse, cur_types, cur_shadowed)
                elif isinstance(stmt, (ast.With, ast.AsyncWith)):
                    walk_body(stmt.body, cur_types, cur_shadowed)
                elif isinstance(stmt, ast.Try):
                    walk_body(stmt.body, cur_types, cur_shadowed)
                    for handler in stmt.handlers:
                        walk_body(handler.body, cur_types, cur_shadowed)
                    walk_body(stmt.orelse, cur_types, cur_shadowed)
                    walk_body(stmt.finalbody, cur_types, cur_shadowed)
                elif hasattr(ast, "TryStar") and isinstance(stmt, ast.TryStar):
                    walk_body(stmt.body, cur_types, cur_shadowed)
                    for handler in stmt.handlers:
                        walk_body(handler.body, cur_types, cur_shadowed)
                    walk_body(stmt.orelse, cur_types, cur_shadowed)
                    walk_body(stmt.finalbody, cur_types, cur_shadowed)
            return cur_types, cur_shadowed

        return walk_body(tree.body, types, shadowed)

    # Regex fallback when AST cannot parse the cell at all (scope-aware by indentation)
    lines = code.splitlines()
    # Stack entries: (header_indent, saved_types, saved_shadowed)
    scope_stack: list[tuple[int, dict[str, str], set[str]]] = []
    for i, line in enumerate(lines, start=1):
        if i > line_no:
            break
        scan_line = line[:col_no] if i == line_no else line
        stripped = _strip_inline_comment(scan_line).strip()
        if not stripped:
            continue
        indent = len(line) - len(line.lstrip(" \t"))
        # Pop def/class scopes that ended before this line
        while scope_stack and indent <= scope_stack[-1][0]:
            _, types, shadowed = scope_stack.pop()
        if re.match(r"^(?:async\s+)?(?:def|class)\s+[A-Za-z_][A-Za-z0-9_]*\b", stripped):
            scope_stack.append((indent, types.copy(), shadowed.copy()))
            continue
        next_lines = lines[i : min(len(lines), i + 20)]
        for part in scan_line.split(";"):
            m = _REGEX_ASSIGN_RE.match(part)
            if not m:
                continue
            name, ann, rhs = m.group(1), m.group(2), m.group(3)
            if name in _KW_SET:
                continue
            inferred = _infer_rhs_regex(rhs, types, next_lines=next_lines) if rhs else None
            if inferred is None and ann in _INFERABLE_BUILTIN_TYPES:
                inferred = ann
            if inferred is not None:
                types[name] = inferred
                shadowed.discard(name)
            elif rhs is not None:
                types.pop(name, None)
                shadowed.add(name)
    return types, shadowed


def _infer_local_types(code: str, line_no: int, col_no: int) -> dict[str, str]:
    """Infer builtin type names for unexecuted local variable assignments before cursor."""
    types, _ = _infer_local_types_with_shadowed(code, line_no, col_no)
    return types


def _resolve_dotted_object(target_expr: str, ns_snapshot: dict, cell_aliases: dict[str, str]) -> object | None:
    parts = target_expr.split(".")
    head = parts[0]
    obj = ns_snapshot.get(head)
    if obj is None and head in cell_aliases:
        alias_target = cell_aliases[head]
        obj = sys.modules.get(alias_target)
        if obj is None and "." in alias_target:
            # Resolve e.g. "from os import path as p" -> sys.modules["os"].path
            parent_name, child_name = alias_target.rsplit(".", 1)
            parent_mod = sys.modules.get(parent_name)
            if parent_mod is not None:
                try:
                    obj = getattr(parent_mod, child_name)
                except Exception:
                    obj = None
    if obj is None:
        obj = sys.modules.get(head)
    if obj is None:
        obj = getattr(builtins, head, None)
    if obj is None:
        return None
    for part in parts[1:]:
        try:
            obj = getattr(obj, part)
        except Exception:
            return None
    return obj


def _get_jedi_candidates(code: str, line_no: int, col_no: int, ns_snapshot: dict) -> list[_Candidate]:
    out: list[_Candidate] = []
    try:
        import jedi  # type: ignore

        script = jedi.Interpreter(code, namespaces=[ns_snapshot])
        completions = script.complete(line_no, col_no)
        for comp in completions:
            name = comp.name
            if not name or name.startswith("_"):
                continue
            ctype = comp.type or "name"
            detail = ""
            try:
                sigs = comp.get_signatures()
                if sigs:
                    raw_sig = sigs[0].to_string()
                    detail = raw_sig if len(raw_sig) <= 44 else raw_sig[:41] + "..."
            except Exception:
                pass
            if not detail:
                detail = ctype
            out.append(
                _Candidate(
                    name=name,
                    kind=ctype,
                    insert_text=name,
                    detail=detail,
                    base_boost=100 if ctype in ("instance", "variable", "module", "function") else 70,
                )
            )
            if len(out) >= 40:
                break
    except Exception:
        return []
    return out


def _builtin_candidates() -> list[_Candidate]:
    out: list[_Candidate] = []
    for name in dir(builtins):
        if name.startswith("_"):
            continue
        val = getattr(builtins, name, None)
        if inspect.isclass(val):
            kind = "class"
        elif callable(val):
            kind = "function"
        else:
            kind = "variable"
        sig_info = _BUILTIN_SIGNATURES.get(name)
        detail = sig_info[0] if sig_info else kind
        doc = sig_info[1] if sig_info else ""
        out.append(
            _Candidate(
                name=name,
                kind=kind,
                insert_text=name,
                detail=detail,
                doc=doc,
                base_boost=_COMMON_BUILTINS_BOOST.get(name, 20),
            )
        )
    return out


def _keyword_candidates() -> list[_Candidate]:
    return [
        _Candidate(name=kw, kind="keyword", insert_text=kw, detail="keyword", base_boost=60)
        for kw in sorted(_KW_SET)
    ]


def _snippet_candidates(ctx_kind: str) -> list[_Candidate]:
    allowed_tag = "import_kw" if ctx_kind == "import_module" else ctx_kind
    out: list[_Candidate] = []
    for label, insert_text, cursor_back, detail, doc, tags in _SNIPPETS:
        if ctx_kind == "general" and "general" in tags:
            out.append(_Candidate(label, "snippet", insert_text, detail, doc, cursor_back, True, 45))
        elif allowed_tag in tags:
            out.append(_Candidate(label, "snippet", insert_text, detail, doc, cursor_back, True, 55))
    return out


def _namespace_candidates(ns_snapshot: dict, iterables_only: bool = False) -> list[_Candidate]:
    out: list[_Candidate] = []
    for name, val in ns_snapshot.items():
        if name.startswith("_") or name in ("__builtins__", "input"):
            continue
        if iterables_only:
            if not hasattr(val, "__iter__") or inspect.isclass(val):
                continue
        kind = _classify_object(val)
        detail = _object_detail(name, val)
        out.append(_Candidate(name=name, kind=kind, insert_text=name, detail=detail, base_boost=130))
    return out


def _format_result(
    cand: _Candidate,
    ctx: _Context,
    match_indices: list[int],
) -> dict:
    # Ghost continuation text: show remaining suffix when prefix matches (case-sensitive or CI)
    # and it's not a multi-line snippet.
    ghost_suffix = ""
    if not cand.is_snippet and ctx.query and cand.insert_text.lower().startswith(ctx.query.lower()):
        ghost_suffix = cand.insert_text[len(ctx.query) :]
    elif not ctx.query and not cand.is_snippet and ctx.kind in ("import_as", "import_as_alias", "after_for_var", "attr", "path"):
        ghost_suffix = cand.insert_text

    return {
        "name": cand.name,
        "type": cand.kind,
        "complete": ghost_suffix,
        "insert_text": cand.insert_text,
        "replace_start": ctx.replace_start,
        "replace_end": ctx.replace_end,
        "cursor_back": cand.cursor_back,
        "match_indices": match_indices,
        "detail": cand.detail,
        "doc": cand.doc,
        "is_snippet": cand.is_snippet,
    }


def complete_code_offline(
    code: str,
    cursor_offset: int,
    ns_snapshot: dict,
    cwd: Path | None = None,
    user_pkgs_dir: Path | None = None,
    max_results: int = 16,
) -> list[dict]:
    """Return ranked VS Code-style completion suggestions for the cursor position."""
    if not code:
        return []

    ctx = _analyze_context(code, cursor_offset)
    if ctx.kind in ("empty", "comment", "string"):
        return []

    pool: list[_Candidate] = []

    if ctx.kind == "magic":
        for cmd, kind, detail, back in _MAGIC_COMMANDS:
            pool.append(_Candidate(cmd.strip(), kind, cmd, detail, cursor_back=back, base_boost=100))

    elif ctx.kind == "path":
        if cwd is None:
            return []
        data_dir = (cwd / "data").resolve()
        if not data_dir.exists() or not data_dir.is_dir():
            return []
        target_dir = data_dir
        if ctx.path_prefix:
            candidate_dir = (data_dir / ctx.path_prefix).resolve()
            if not candidate_dir.is_relative_to(data_dir) or not candidate_dir.is_dir():
                return []
            target_dir = candidate_dir
        rel_detail = f"data/{ctx.path_prefix}/" if ctx.path_prefix else "data/"
        try:
            entries = sorted(target_dir.iterdir(), key=lambda e: (not e.is_dir(), e.name.lower()))
        except OSError:
            return []
        for entry in entries:
            if entry.name.startswith("."):
                continue
            if entry.is_dir():
                pool.append(_Candidate(f"{entry.name}/", "path", f"{entry.name}/", rel_detail, base_boost=95))
            elif entry.is_file():
                pool.append(_Candidate(entry.name, "file", entry.name, rel_detail, base_boost=100))

    elif ctx.kind == "import_as":
        alias = _COMMON_IMPORT_ALIASES.get(ctx.target_expr)
        if alias:
            pool.append(_Candidate(f"as {alias}", "snippet", f"as {alias}", f"alias for {ctx.target_expr}", base_boost=200))
        pool.append(_Candidate("as ", "keyword", "as ", "keyword", base_boost=80))

    elif ctx.kind == "import_as_alias":
        alias = _COMMON_IMPORT_ALIASES.get(ctx.target_expr)
        if alias:
            pool.append(_Candidate(alias, "variable", alias, f"alias for {ctx.target_expr}", base_boost=200))
        if not pool:
            return []

    elif ctx.kind in ("import_module", "from_module"):
        modules = _discover_modules(user_pkgs_dir)
        for mod_name, detail in modules.items():
            boost = _POPULAR_MODULE_RANK.get(mod_name, 0) * 3
            if detail.startswith("pkg "):
                boost += 55
            elif detail == "loaded":
                boost += 40
            pool.append(_Candidate(mod_name, "module", mod_name, detail, base_boost=boost))
        if "." in ctx.query:
            parent_pkg = ctx.query.rsplit(".", 1)[0]
            if parent_pkg:
                for sub, sub_kind in _discover_submodules(parent_pkg, modules_only=True):
                    full_name = f"{parent_pkg}.{sub}"
                    pool.append(_Candidate(full_name, sub_kind, full_name, sub_kind, base_boost=80))
        # Also include local import snippets like "import numpy as np"
        if ctx.kind == "import_module" and ctx.query:
            for label, insert_text, back, detail, doc, _ in _SNIPPETS:
                if insert_text.startswith("import "):
                    stripped = insert_text[len("import ") :]
                    pool.append(_Candidate(stripped, "snippet", stripped, detail, doc, back, True, 90))

    elif ctx.kind == "from_import":
        pool.extend(_get_jedi_candidates(code, ctx.line_no, ctx.col_no, ns_snapshot))
        for sub_name, sub_kind in _discover_submodules(ctx.target_expr):
            pool.append(_Candidate(sub_name, sub_kind, sub_name, sub_kind, base_boost=_COMMON_ATTR_BOOST.get(sub_name, 40)))

    elif ctx.kind == "attr":
        cell_aliases = _resolve_import_aliases(code)
        target_obj = None
        is_shadowed = False
        if "." not in ctx.target_expr:
            local_types, shadowed = _infer_local_types_with_shadowed(code, ctx.line_no, ctx.col_no)
            inferred_type = local_types.get(ctx.target_expr)
            if inferred_type is not None:
                target_obj = getattr(builtins, inferred_type, None)
            elif ctx.target_expr in shadowed:
                is_shadowed = True
        if target_obj is None and not is_shadowed:
            target_obj = _resolve_dotted_object(ctx.target_expr, ns_snapshot, cell_aliases)
        if target_obj is not None:
            for attr_name in dir(target_obj):
                if attr_name.startswith("_"):
                    continue
                try:
                    val = getattr(target_obj, attr_name)
                    kind = _classify_object(val)
                    detail = _object_detail(attr_name, val)
                except Exception:
                    kind = "attribute"
                    detail = "attribute"
                pool.append(
                    _Candidate(
                        name=attr_name,
                        kind=kind,
                        insert_text=attr_name,
                        detail=detail,
                        base_boost=_COMMON_ATTR_BOOST.get(attr_name, 25),
                    )
                )
        pool.extend(_get_jedi_candidates(code, ctx.line_no, ctx.col_no, ns_snapshot))

    elif ctx.kind == "after_for_var":
        pool.append(_Candidate("in ", "keyword", "in ", "loop keyword", base_boost=200))

    elif ctx.kind == "after_for":
        pool.append(_Candidate("i in range():", "snippet", "i in range():\n    ", "loop snippet", cursor_back=6, is_snippet=True, base_boost=140))
        pool.append(_Candidate("item in ", "snippet", "item in ", "loop snippet", is_snippet=True, base_boost=120))
        pool.append(_Candidate("k, v in ", "snippet", "k, v in ", "dict loop snippet", is_snippet=True, base_boost=110))
        pool.extend(_Candidate(n, "variable", n, "loop var", base_boost=100) for n in ("i", "x", "item", "row", "idx"))

    elif ctx.kind == "after_in":
        pool.extend(_namespace_candidates(ns_snapshot, iterables_only=True))
        for local in _extract_local_symbols(code):
            if local.kind == "variable":
                pool.append(local)
        pool.append(_Candidate("range()", "snippet", "range()", "sequence of ints", cursor_back=1, is_snippet=True, base_boost=115))
        pool.append(_Candidate("enumerate()", "snippet", "enumerate()", "index + value", cursor_back=1, is_snippet=True, base_boost=105))
        pool.append(_Candidate("zip()", "snippet", "zip()", "parallel iteration", cursor_back=1, is_snippet=True, base_boost=95))

    elif ctx.kind == "after_except":
        for exc_name in _EXCEPTION_NAMES:
            pool.append(_Candidate(exc_name, "class", exc_name, "exception", base_boost=100))

    elif ctx.kind == "after_raise":
        for exc_name in _EXCEPTION_NAMES:
            pool.append(_Candidate(f"{exc_name}()", "snippet", f"{exc_name}()", "raise exception", cursor_back=1, is_snippet=True, base_boost=100))

    elif ctx.kind == "after_eq":
        pool.extend(_namespace_candidates(ns_snapshot))
        pool.extend(_extract_local_symbols(code))
        for kw in ("True", "False", "None", "not"):
            pool.append(_Candidate(kw, "keyword", kw, "keyword", base_boost=95))
        for bn in ("len", "list", "dict", "set", "tuple", "str", "int", "float", "sum", "min", "max", "sorted", "range", "isinstance"):
            sig_info = _BUILTIN_SIGNATURES.get(bn)
            pool.append(_Candidate(bn, "function", bn, sig_info[0] if sig_info else "builtin", sig_info[1] if sig_info else "", base_boost=85))
        pool.extend(_snippet_candidates("after_eq"))

    elif ctx.kind == "after_call_open":
        pool.extend(_namespace_candidates(ns_snapshot))
        pool.extend(_extract_local_symbols(code))
        if ctx.target_expr == "print":
            pool.append(_Candidate('f""', "snippet", 'f""', "f-string", cursor_back=1, is_snippet=True, base_boost=120))
            pool.append(_Candidate('sep=" "', "snippet", 'sep=" "', "separator arg", is_snippet=True, base_boost=80))
            pool.append(_Candidate('end="\\n"', "snippet", 'end="\\n"', "line ending arg", is_snippet=True, base_boost=78))
        elif ctx.target_expr in ("pd.read_csv", "open"):
            pool.append(_Candidate('"data/"', "snippet", '"data/"', "workspace dataset path", cursor_back=1, is_snippet=True, base_boost=140))

    else:  # general identifier completion
        pool.extend(_namespace_candidates(ns_snapshot))
        pool.extend(_extract_local_symbols(code))
        pool.extend(_get_jedi_candidates(code, ctx.line_no, ctx.col_no, ns_snapshot))
        pool.extend(_builtin_candidates())
        pool.extend(_keyword_candidates())
        pool.extend(_snippet_candidates("general"))

    # Deduplicate by (name, is_snippet), keeping highest base_boost & richest detail
    deduped: dict[tuple[str, bool], _Candidate] = {}
    for cand in pool:
        key = (cand.name, cand.is_snippet)
        prev = deduped.get(key)
        if prev is None or cand.base_boost > prev.base_boost or (cand.base_boost == prev.base_boost and len(cand.detail) > len(prev.detail)):
            deduped[key] = cand

    scored: list[tuple[int, _Candidate, list[int]]] = []
    for cand in deduped.values():
        match_target = cand.name
        if ctx.kind == "magic":
            res = _fuzzy_match(ctx.query, cand.name)
        elif ctx.kind == "import_module" and cand.is_snippet:
            parts = cand.name.split()
            mod_res = _fuzzy_match(ctx.query, parts[0])
            alias_res = None
            if len(parts) >= 3 and parts[1] == "as":
                alias_name = parts[2]
                alias_start = cand.name.rfind(alias_name)
                if alias_name.lower() == ctx.query.lower():
                    alias_res = (960, list(range(alias_start, alias_start + len(alias_name))))
                elif alias_name.lower().startswith(ctx.query.lower()):
                    alias_res = (860, list(range(alias_start, alias_start + len(ctx.query))))
            if alias_res is not None and (mod_res is None or alias_res[0] >= mod_res[0]):
                res = alias_res
            else:
                res = mod_res
        else:
            res = _fuzzy_match(ctx.query, match_target)
        if res is None:
            continue
        match_score, match_indices = res
        total_score = match_score + cand.base_boost
        # Prefer shorter names slightly when scores tie
        total_score -= min(len(cand.name), 32)
        scored.append((total_score, cand, match_indices))

    scored.sort(key=lambda item: (-item[0], len(item[1].name), item[1].name.lower()))
    return [_format_result(cand, ctx, indices) for _, cand, indices in scored[:max_results]]
