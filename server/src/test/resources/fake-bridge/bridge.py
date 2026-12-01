#!/usr/bin/env python3
import hashlib
import json
import os
import sys
from pathlib import Path

LEVELS = {"coverage": 3, "connections": 2, "change_over_time": 1, "trade_offs": 0}
MODELS = ["fake-model", "fake-model-large"]


def answer(out: dict, code: int = 0) -> int:
    sys.stdout.write(json.dumps(out, ensure_ascii=False))
    sys.stdout.flush()
    return code


def arg(name: str) -> str:
    return sys.argv[sys.argv.index(name) + 1]


def main() -> int:
    cmd = sys.argv[1]
    if cmd == "import-map":
        data = Path(sys.argv[2]).read_bytes()
        text = data.decode("utf-8", errors="replace")
        if "BROKEN" in text:
            return answer({"error": "No phases row found.", "kind": "map_format"}, 2)
        first = text.splitlines()[0] if text.splitlines() else ""
        team = first.split(",", 1)[1].strip() if first.startswith("Team,") else None
        Path(arg("--out")).write_bytes(b"fake map\n" + data)
        problems = ["No Social Impact row found. The check needs it for two of the four criteria."] \
            if "NOSOCIAL" in text else []
        return answer({
            "team": team, "phases": ["Phase 1", "Phase 2"], "groups": ["User Group 01"],
            "layers": [{"key": "actions", "label": "Actions"}, {"key": "social", "label": "Social Impact"}],
            "warnings": ["Phase 2 has no name."] if "WARN" in text else [], "problems": problems,
            "content_hash": hashlib.sha256(data).hexdigest(),
            "grid": {"phases": [{"col": "C", "name": "Phase 1"}, {"col": "D", "name": "Phase 2"}],
                     "rows": [{"row": 3, "layer": "Actions", "group": "User Group 01",
                               "cells": {"C": "first step", "D": "second step"}}],
                     "users": [{"row": 1, "layer": "User Group", "group": None, "cells": {"B": "What is the role?"}},
                               {"row": 2, "layer": "User Group 01", "group": None, "cells": {"B": "Shoppers"}}],
                     "group_col": "B"},
            "text": "| Actions | first step | second step |"})
    if cmd == "check":
        content = Path(sys.argv[2]).read_bytes()
        if not content.startswith(b"fake map"):
            return answer({"error": "not a converted map", "kind": "internal"}, 1)
        criterion = arg("--criterion")
        if b"FAILCHECK" in content:
            return answer({"error": "APIConnectionError: Connection error.", "kind": "model"}, 1)
        if b"RATELIMIT" in content:
            refusals = Path(arg("--runs")) / criterion
            refusals.mkdir(parents=True, exist_ok=True)
            seen = len(list(refusals.glob("refused-*")))
            if seen < 3:
                (refusals / f"refused-{seen + 1}").touch()
                return answer({"error": "RateLimitError: Error code: 429", "kind": "rate_limit"}, 1)
        level, repeats = LEVELS[criterion], int(arg("--repeats"))
        runs = [level] * repeats
        if criterion == "trade_offs" and repeats > 1:
            runs[-1] = min(3, level + 1)
        key = os.environ.get("LLM_API_KEY", "")
        return answer({
            "criterion": criterion, "score": level, "run_scores": runs,
            "undecided": len(set(runs)) > 1,
            "why": f"Fake reason for {criterion}." + (f" Key …{key[-4:]}." if key else ""),
            "evidence_items": [{"cell": "C3", "quote": "first step"}], "evidence": ["C3"],
            "shows": f"What the map shows for {criterion}.", "missing": "What is missing.",
            "question": "What happens next?", "model": os.environ.get("LLM_MODEL", "fake-model"),
            "prompt_version": "v8"})
    if cmd == "check-model":
        key, model = os.environ.get("LLM_API_KEY", ""), os.environ.get("LLM_MODEL", "")
        server = os.environ.get("LLM_BASE_URL", "").split("//")[-1].split("/")[0]
        out = {"model": model, "server": server, "ok": False, "problem": None, "message": None, "models": []}
        if "WRONG" in key or (server.startswith("keyed.") and not key):
            return answer({**out, "problem": "key", "message": f"{server} did not accept the key."})
        if "OFFLINE" in key or server.startswith("offline."):
            return answer({**out, "problem": "connection", "message": f"{server} cannot be reached."})
        if model and model not in MODELS:
            return answer({**out, "models": MODELS, "problem": "model", "message": f"{server} does not offer {model}."})
        return answer({**out, "models": MODELS, "ok": True})
    if cmd == "export-xlsx":
        data = json.loads(sys.stdin.read() or "{}")
        Path(arg("--out")).write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
        return answer({"rows": len(data.get("rows") or []), "xlsx": arg("--out")})
    return answer({"error": f"unknown command {cmd}", "kind": "internal"}, 1)


if __name__ == "__main__":
    sys.exit(main())
