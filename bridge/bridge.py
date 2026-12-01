#!/usr/bin/env python3
import argparse
import contextlib
import json
import os
import random
import re
import sys
import time
from collections import Counter
from pathlib import Path
from types import SimpleNamespace
from urllib.parse import urlsplit

HERE = Path(__file__).resolve().parent
SCORING_DIR = Path(os.environ.get("SCORING_DIR") or HERE.parent / "scoring").expanduser().resolve()
sys.dont_write_bytecode = True  # keeps __pycache__ out of the frozen scoring folder
sys.path[:0] = [str(HERE), str(SCORING_DIR)]
CRITERIA = ["coverage", "connections", "change_over_time", "trade_offs"]


class MapFormatError(ValueError):
    pass


def _clean(v) -> str:
    return re.sub(r"\s+", " ", str(v).replace("_x000B_", " ").replace("\xa0", " ")).strip()


def _first_line(v) -> str:
    lines = [l for l in str(v).replace("_x000B_", "\n").splitlines() if l.strip()]
    return _clean(lines[0])[:60] if lines else _clean(v)[:60]


def read_map(path: Path) -> dict:
    import openpyxl
    from sjm import map_to_text
    try:
        wb = openpyxl.load_workbook(path, data_only=True)
    except Exception:
        raise MapFormatError("This file could not be opened. Upload the map as an Excel file (.xlsx).")
    ws = wb.worksheets[0]
    rows = [row for row in ws.iter_rows() if any(c.value not in (None, "") for c in row)]
    phase_idx = next((i for i, row in enumerate(rows) if "phase" in str(row[0].value or "").lower()), None)
    if phase_idx is None:
        raise MapFormatError("No phases row found. Column A of the first sheet needs a row labelled "
                             "'Phases' or 'Journey Phases', with one phase per column.")
    group_col, phases = None, []
    for c in rows[phase_idx][1:]:
        if c.value in (None, ""):
            continue
        if group_col is None and not phases and "group" in _clean(c.value).lower():
            group_col = c.column_letter
            continue
        phases.append({"col": c.column_letter, "name": _first_line(c.value)})
    if not phases:
        raise MapFormatError("The phases row has no phase names. Put one phase name per column.")
    grid_rows, layer = [], None
    for row in rows[phase_idx + 1:]:
        r = row[0].row
        if row[0].value not in (None, ""):
            layer = _first_line(row[0].value)
        g = ws[f"{group_col}{r}"].value if group_col else None
        cells = {p["col"]: _clean(ws[f"{p['col']}{r}"].value)[:500]
                 for p in phases if ws[f"{p['col']}{r}"].value not in (None, "")}
        grid_rows.append({"row": r, "layer": layer or "", "group": _clean(g) if g else None, "cells": cells})
    users = []
    for row in rows[:phase_idx]:
        cells = {c.column_letter: _clean(c.value)[:500] for c in row[1:] if c.value not in (None, "") and _clean(c.value)}
        label = _first_line(row[0].value) if row[0].value not in (None, "") else ""
        if label or cells:
            users.append({"row": row[0].row, "layer": label, "group": None, "cells": cells})
    labels = " ".join(x["layer"].lower() for x in grid_rows)
    warnings = []
    if "environment" not in labels:
        warnings.append("No Environmental Impact row found. The check needs it for two of the four criteria.")
    if "social" not in labels and "societ" not in labels:
        warnings.append("No Social Impact row found. The check needs it for two of the four criteria.")
    if len(wb.worksheets) > 1:
        warnings.append("Only the first sheet is read. Make sure the map is on the first sheet.")
    return {"grid": {"phases": phases, "rows": grid_rows, "users": users, "group_col": group_col},
            "text": map_to_text(path), "warnings": warnings}


def import_map(upload: Path, out: Path) -> dict:
    import map_import
    try:
        info = map_import.import_map(upload, out)
    except map_import.MapFormatError as e:
        raise MapFormatError(str(e))
    shown = read_map(out)
    return {**{k: info[k] for k in ("team", "phases", "groups", "layers", "warnings", "problems", "content_hash")},
            "grid": shown["grid"], "text": shown["text"]}


NAMES = {"coverage": "Coverage", "connections": "Connections", "change_over_time": "Change over time",
         "trade_offs": "Trade-offs"}


def export_xlsx(data: dict, out: Path) -> dict:
    from openpyxl import Workbook
    from openpyxl.styles import Alignment, Font
    wb = Workbook()
    ws = wb.active
    ws.title = "Scores"
    head = ["Source", "Team", "Version", "Added"]
    for c in CRITERIA:
        head += [f"{NAMES[c]} (model)", f"{NAMES[c]} unsure", f"{NAMES[c]} (reviewer)"]
    head += ["Total (model)", "Total (reviewer)", "Levels that match", "Notes"]
    ws.append(head)
    for cell in ws[1]:
        cell.font = Font(bold=True)
        cell.alignment = Alignment(wrap_text=True, vertical="top")
    rows = data.get("rows") or []
    for r in rows:
        crit = r.get("criteria") or {}
        line = [r.get("source", ""), r.get("team", ""), r.get("version"), r.get("added", "")]
        model_total = reviewer_total = matches = 0
        model_all = reviewer_all = True
        notes = []
        for c in CRITERIA:
            x = crit.get(c) or {}
            m, y = x.get("model"), x.get("yours")
            line += [m, "yes" if x.get("unsure") else ("no" if m is not None else None), y]
            model_all &= m is not None
            reviewer_all &= y is not None
            model_total += m or 0
            reviewer_total += y or 0
            matches += int(m is not None and y is not None and m == y)
            if (x.get("note") or "").strip():
                notes.append(f"{NAMES[c]}: {x['note'].strip()}")
        line += [model_total if model_all else None, reviewer_total if reviewer_all else None,
                 matches if model_all and reviewer_all else None, "\n".join(notes) or None]
        ws.append(line)
        for cell in ws[ws.max_row]:
            if isinstance(cell.value, str) and cell.value.startswith("="):
                cell.data_type = "s"
    widths = [16, 22, 9, 20] + [11] * (3 * len(CRITERIA)) + [11, 11, 11, 50]
    for i, w in enumerate(widths, start=1):
        ws.column_dimensions[ws.cell(row=1, column=i).column_letter].width = w
    ws.freeze_panes = "C2"
    wb.save(out)
    return {"rows": len(rows), "xlsx": str(out)}


def places(path: Path) -> dict:
    try:
        grid = read_map(path)["grid"]
    except MapFormatError:
        return {}
    import feedback
    out = {f"{p['col']}{r['row']}": (r["layer"], p["name"]) for r in grid["rows"] for p in grid["phases"]}
    for r in grid.get("users", []):
        for col in ["A", *r["cells"]]:
            out.setdefault(f"{col}{r['row']}", (feedback.USERS, ""))
    return out


def make_client(timeout: float = 900):
    from openai import OpenAI
    return OpenAI(base_url=os.environ.get("LLM_BASE_URL", "http://localhost:1234/v1"),
                  api_key=os.environ.get("LLM_API_KEY", "local"), timeout=timeout, max_retries=0)


class RetryingClient:

    RATE_LIMIT_TRIES, ERROR_TRIES = 10, 3

    def __init__(self, client):
        self.send = client.chat.completions.create
        self.chat = SimpleNamespace(completions=SimpleNamespace(create=self.create))
        self.sleep = time.sleep

    def create(self, **request):
        import openai
        refused = failed = 0
        while True:
            try:
                return self.send(**request)
            except (openai.APIStatusError, openai.APIConnectionError) as e:
                status = getattr(e, "status_code", None)
                # rate limited: wait 20-40 s and send the same request again
                if status == 429 and refused < self.RATE_LIMIT_TRIES - 1:
                    refused += 1
                    self.sleep(random.uniform(20, 40))
                elif (status is None or status in (408, 409) or status >= 500) and failed < self.ERROR_TRIES - 1:
                    failed += 1
                    self.sleep(2 * failed)
                else:
                    raise


def finished_runs(call, repeats: int, keep: Path = None, settings: dict = None) -> list:
    answers = []
    for n in range(1, max(1, repeats) + 1):
        kept = keep / f"run-{n}.json" if keep else None
        try:
            saved = json.loads(kept.read_text(encoding="utf-8")) if kept else {}
        except (OSError, ValueError):
            saved = {}
        if isinstance(saved, dict) and "answer" in saved and saved.get("settings") == settings:
            answers.append(saved["answer"])
            continue
        answer = call()
        if kept:
            keep.mkdir(parents=True, exist_ok=True)
            # write to .part first, so a stopped server never leaves half a file
            part = kept.with_suffix(".part")
            part.write_text(json.dumps({"settings": settings, "answer": answer}, ensure_ascii=False), encoding="utf-8")
            part.replace(kept)
        answers.append(answer)
    return answers


def check_model() -> dict:
    import openai
    base_url = os.environ.get("LLM_BASE_URL", "http://localhost:1234/v1")
    model = os.environ.get("LLM_MODEL", "openai/gpt-oss-20b")
    server = urlsplit(base_url).netloc or base_url
    out = {"model": model, "server": server, "ok": False, "problem": None, "message": None, "models": []}
    try:
        offered = sorted({m.id for m in make_client(timeout=20).with_options(max_retries=0).models.list().data})
    except (openai.AuthenticationError, openai.PermissionDeniedError):
        return {**out, "problem": "key", "message": f"{server} did not accept the key."}
    except openai.APIConnectionError:
        local = server.split(":")[0] in ("localhost", "127.0.0.1", "host.docker.internal")
        hint = ("Is LM Studio's server running?" if local
                else "Outside the TUM network, it needs the TUM VPN." if server.endswith("tum.de")
                else "Check the address.")
        return {**out, "problem": "connection", "message": f"{server} cannot be reached. {hint}"}
    except openai.APIStatusError as e:
        return {**out, "problem": "server", "message": f"{server} answered with an error ({e.status_code})."}
    if model and model not in offered:
        return {**out, "models": offered, "problem": "model", "message": f"{server} does not offer {model}."}
    return {**out, "models": offered, "ok": True}


def check(path: Path, criterion: str, prompts: Path, repeats: int, runs_dir: Path = None) -> dict:
    import criteria
    import feedback
    import reasons
    import score
    from sjm import cells_from_text, map_to_text, map_to_text_by_phase
    if criterion not in CRITERIA:
        raise ValueError(f"unknown criterion {criterion}")
    meta = score.prompt_meta(prompts)
    mode, variant = meta.get("mode", "tags"), meta.get("schema_variants", {}).get(criterion)
    view = meta.get("views", {}).get(criterion, "rows")
    text = (map_to_text_by_phase if view == "by_phase" else map_to_text)(path)
    cells = cells_from_text(text)
    system, schema = score.load_prompt(criterion, prompts), criteria.schema_for(criterion, mode, variant)
    model = os.environ.get("LLM_MODEL", "openai/gpt-oss-20b")
    temperature = float(os.environ.get("CHECK_TEMPERATURE", "0.7"))
    extra = {"reasoning_effort": os.environ["REASONING_EFFORT"]} if os.environ.get("REASONING_EFFORT") else {}
    client, t0 = RetryingClient(make_client()), time.time()

    def ask():
        return score.call_model(client, model, system, "MAP TO ASSESS:\n" + text, schema, temperature, extra)[0]

    settings = dict(model=model, prompts=meta.get("version", prompts.name), temperature=temperature, extra=extra)
    answers = finished_runs(ask, repeats, runs_dir / criterion if runs_dir else None, settings)
    runs = [(criteria.score_for(criterion, mode, parsed, variant, cells), parsed) for parsed in answers]
    scores = [s for s, _ in runs]
    counts = Counter(scores).most_common()
    tied = sorted(s for s, n in counts if n == counts[0][1])
    majority = tied[len(tied) // 2]  # three different levels: the middle one counts
    parsed = next(p for s, p in runs if s == majority)
    undecided = len(set(scores)) > 1  # only the runs decide this, not the model's own flag
    feedback.PLACES = places(path)
    parts = feedback.PARTS[criterion](parsed, cells)
    why = reasons.WHY[criterion](parsed, cells)
    return {"criterion": criterion, "score": majority, "run_scores": scores, "undecided": undecided,
            "what_it_turns_on": next((str(p.get("what_it_turns_on")) for _, p in runs if p.get("what_it_turns_on")), ""),
            "shows": parts["shows"], "missing": parts["missing"], "question": parts["question"],
            "feedback_level": parts["level"], "evidence": feedback.evidence(parsed, cells),
            "evidence_items": reasons.evidence_items(parsed, cells), "why": why,
            "tags": parsed, "prompt_version": meta.get("version", prompts.name), "model": model,
            "seconds": round(time.time() - t0, 1)}


def main() -> int:
    ap = argparse.ArgumentParser(description="The scoring bridge. The server runs it as a command and reads exactly one JSON object from standard output.")
    sub = ap.add_subparsers(dest="cmd", required=True)
    im = sub.add_parser("import-map")
    im.add_argument("upload", type=Path)
    im.add_argument("--out", type=Path, required=True)
    ex = sub.add_parser("export-xlsx", help="reads the scores as JSON from standard input")
    ex.add_argument("--out", type=Path, required=True)
    rm = sub.add_parser("read-map")
    rm.add_argument("map", type=Path)
    ck = sub.add_parser("check")
    ck.add_argument("map", type=Path)
    ck.add_argument("--criterion", required=True, choices=CRITERIA)
    ck.add_argument("--prompts", type=Path, default=SCORING_DIR / "prompts" / "v8")
    ck.add_argument("--repeats", type=int, default=int(os.environ.get("CHECK_REPEATS", "1")))
    ck.add_argument("--runs", type=Path, help="folder that keeps the finished calls")
    sub.add_parser("check-model", help="whether the model server accepts the key, and which models it offers")
    args = ap.parse_args()
    if args.cmd == "check" and not args.prompts.is_absolute():
        args.prompts = SCORING_DIR / args.prompts

    out, code = None, 0
    with contextlib.redirect_stdout(sys.stderr):
        try:
            if not (SCORING_DIR / "score.py").is_file():
                raise RuntimeError(f"No scoring found in {SCORING_DIR}: set SCORING_DIR")
            if args.cmd == "import-map":
                out = import_map(args.upload, args.out)
            elif args.cmd == "export-xlsx":
                out = export_xlsx(json.loads(sys.stdin.read() or "{}"), args.out)
            elif args.cmd == "read-map":
                out = read_map(args.map)
            elif args.cmd == "check-model":
                out = check_model()
            else:
                out = check(args.map, args.criterion, args.prompts, args.repeats, args.runs)
        except MapFormatError as e:
            out, code = {"error": str(e), "kind": "map_format"}, 2
        except Exception as e:
            kind = "model" if args.cmd == "check" else "internal"
            message = f"{e.__class__.__name__}: {e}"
            if e.__class__.__name__ in ("AuthenticationError", "PermissionDeniedError"):
                message = ("The model server did not accept the key. Save the right key in Settings, then try again. "
                           f"({message})")
            elif "RateLimitError" in (type(e).__name__, type(e.__context__).__name__):
                kind = "rate_limit"
                message = ("The model server's rate limit still refused the call after about five minutes of waiting. "
                           f"The check runs again by itself. ({message})")
            out, code = {"error": message[:2000], "kind": kind}, 1
    sys.stdout.write(json.dumps(out, ensure_ascii=False))
    sys.stdout.flush()
    return code


if __name__ == "__main__":
    sys.exit(main())
