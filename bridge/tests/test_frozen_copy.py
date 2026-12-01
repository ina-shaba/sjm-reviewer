import ast
import os
import re
import sys
from pathlib import Path

COPY = Path(__file__).resolve().parents[2] / "scoring"
EVAL = Path(os.environ.get("EVALUATION_DIR") or "~/prompting").expanduser()

if not (EVAL / "score.py").is_file():
    print(f"no evaluation folder at {EVAL}: comparison skipped")
    sys.exit(0)


def evaluated(name: str) -> bytes:
    data = (EVAL / name).read_bytes()
    if name == "sjm.py":
        text = re.sub(r"\n# known misspellings[^\n]*\nALIASES = [^\n]*\n", "", data.decode("utf-8"))
        data = text.replace("return ALIASES.get(key, key)", "return key").encode("utf-8")
    return data


def code(data: bytes) -> str:
    tree = ast.parse(data)
    for node in ast.walk(tree):
        if isinstance(node, (ast.Module, ast.ClassDef, ast.FunctionDef, ast.AsyncFunctionDef)) and node.body:
            first = node.body[0]
            if isinstance(first, ast.Expr) and isinstance(first.value, ast.Constant) and isinstance(first.value.value, str):
                node.body = node.body[1:] or [ast.Pass()]
    return ast.dump(tree)


def same(name: str) -> bool:
    if not (EVAL / name).is_file():
        return False
    if name.endswith(".py"):
        return code((COPY / name).read_bytes()) == code(evaluated(name))
    return (COPY / name).read_bytes() == evaluated(name)


files = [
    str(p.relative_to(COPY))
    for p in sorted(COPY.rglob("*"))
    if p.is_file() and p.name != "README.md" and not p.name.startswith(".") and "__pycache__" not in p.parts
]
differ = [f for f in files if not same(f)]
expected = {"score.py", "criteria.py", "sjm.py"} | {f"prompts/v8/{p.name}" for p in (EVAL / "prompts" / "v8").iterdir()}
missing = sorted(expected - set(files))
for f in differ:
    print("  DIFFERS", f)
for f in missing:
    print("  MISSING", f)
print(f"frozen copy: {len(files) - len(differ)} of {len(files)} files match {EVAL}")
sys.exit(1 if differ or missing else 0)
