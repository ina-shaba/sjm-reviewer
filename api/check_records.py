#!/usr/bin/env python3
import re
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[1]
CONTRACT = yaml.safe_load((ROOT / "api" / "openapi.yaml").read_text(encoding="utf-8"))
JAVA = (ROOT / "server" / "src" / "main" / "java" / "de" / "tum" / "cit" / "aet" / "sjmreviewer" / "dto"
        / "ApiModels.java").read_text(encoding="utf-8")


def components(params: str) -> list:
    depth, part, parts = 0, "", []
    for ch in params:
        depth += ch == "<"
        depth -= ch == ">"
        if ch == "," and depth == 0:
            parts.append(part)
            part = ""
        else:
            part += ch
    parts.append(part)
    return [p.split()[-1] for p in (x.strip() for x in parts) if p]


records = {m.group(1): components(m.group(2))
           for m in re.finditer(r"public record (\w+)\(([^)]*)\)", JAVA)}
schemas = {name: list((s.get("properties") or {}).keys())
           for name, s in CONTRACT["components"]["schemas"].items() if s.get("type") == "object"}

problems = []
for name, fields in sorted(schemas.items()):
    if name not in records:
        problems.append(f"{name}: in the contract, but no record in ApiModels.java")
        continue
    missing = [f for f in fields if f not in records[name]]
    extra = [f for f in records[name] if f not in fields]
    if missing or extra:
        problems.append(f"{name}: record lacks {missing}, record has more {extra}")
for name in sorted(set(records) - set(schemas)):
    problems.append(f"{name}: a record in ApiModels.java, but no schema in the contract")

for p in problems:
    print("  DIFFERS", p)
print(f"records: {len(schemas) - len([p for p in problems if ':' in p])} of {len(schemas)} schemas match their record"
      if problems else f"records: all {len(schemas)} schemas match their record field for field")
sys.exit(1 if problems else 0)
