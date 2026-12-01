import csv
import glob
import io
import json
import os
import sys
import tempfile
from pathlib import Path
from types import SimpleNamespace

EVAL = Path(os.environ.get("EVALUATION_DIR") or "~/prompting").expanduser()
if not (EVAL / "score.py").is_file():
    print(f"no evaluation folder at {EVAL}: skipped")
    sys.exit(0)
os.environ.setdefault("SCORING_DIR", str(EVAL))
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import bridge
import map_import
import openpyxl
from sjm import find_maps, map_to_text, map_to_text_by_phase, normalise

failures = []


def check(ok, message):
    if not ok:
        failures.append(message)
        print("  FAIL", message)
    return bool(ok)


def as_figjam_csv(xlsx: Path, team: str) -> str:
    ws = openpyxl.load_workbook(xlsx, data_only=True).worksheets[0]
    out = io.StringIO()
    writer = csv.writer(out, lineterminator="\r\n")
    writer.writerow(["Team", team] + [""] * (ws.max_column - 2))
    for row in ws.iter_rows(min_row=1, max_row=ws.max_row, max_col=ws.max_column):
        writer.writerow(["" if c.value is None else str(c.value).replace("_x000B_", "\u2028") for c in row])
    return out.getvalue()


def student_cells(xlsx: Path) -> dict:
    ws = openpyxl.load_workbook(xlsx, data_only=True).worksheets[0]
    return {c.coordinate: map_import.clean(c.value) for row in ws.iter_rows() for c in row
            if c.column > 1 and map_import.clean(c.value)}


def unchanged(before: Path, after: Path) -> set:
    a, b = student_cells(before), student_cells(after)
    return {k for k in a.keys() | b.keys() if a.get(k) != b.get(k)
            and not (map_import.DOTS.fullmatch(a.get(k, "")) and k not in b)}


def replay(maps: dict) -> tuple:
    ok = bad = 0
    for f in sorted(f for run in ("v8-dev", "v8-holdout")
                    for f in glob.glob(str(EVAL / "runs" / run / "raw" / "*__1.json"))):
        d = json.load(open(f))
        name, crit, _ = os.path.basename(f)[:-5].split("__")
        raw = d.get("raw_text") or json.dumps(d["parsed"])

        def client(raw=raw):
            msg = SimpleNamespace(content=raw, reasoning_content="")
            create = lambda **_: SimpleNamespace(choices=[SimpleNamespace(message=msg)], usage=None)
            return SimpleNamespace(chat=SimpleNamespace(completions=SimpleNamespace(create=create)))

        bridge.make_client = client
        out = bridge.check(maps[normalise(name)], crit, EVAL / "prompts" / "v8", 1)
        if check(out["score"] == d["score"], f"{name} {crit}: {out['score']} after import, {d['score']} in the evaluation"):
            ok += 1
        else:
            bad += 1
    return ok, bad


files, _ = find_maps(EVAL / "maps")
same_text = kept_csv = kept_xlsx = teams = 0
from_csv, from_xlsx = {}, {}
with tempfile.TemporaryDirectory() as tmp:
    tmp = Path(tmp)
    for key, path in sorted(files.items()):
        name = path.stem
        csv_path = tmp / f"{name}.csv"
        csv_path.write_text(as_figjam_csv(path, f"Team {name}"), encoding="utf-8", newline="")

        plain = tmp / f"{name}.plain.xlsx"
        map_import.import_map(csv_path, plain, normalise=False)
        same_text += check(map_to_text(plain) == map_to_text(path) and map_to_text_by_phase(plain) == map_to_text_by_phase(path),
                           f"{name}: the model text changes in a CSV round trip")

        info = map_import.import_map(csv_path, tmp / f"{name}.csv.xlsx")
        teams += check(info["team"] == f"Team {name}", f"{name}: team read as {info['team']!r}")
        check(not any("systemic journey map" in g.lower() for g in info["groups"]), f"{name}: title counted as a group")
        kept_csv += check(not unchanged(path, tmp / f"{name}.csv.xlsx"), f"{name}: cells differ after the CSV import")
        from_csv[key] = tmp / f"{name}.csv.xlsx"

        map_import.import_map(path, tmp / f"{name}.xlsx.xlsx")
        kept_xlsx += check(not unchanged(path, tmp / f"{name}.xlsx.xlsx"), f"{name}: cells differ after the Excel import")
        from_xlsx[key] = tmp / f"{name}.xlsx.xlsx"

    n = len(files)
    print(f"model text: {same_text} of {n} maps give exactly the same text after a CSV round trip")
    print(f"import: every student cell kept in {kept_csv} of {n} maps from CSV and {kept_xlsx} of {n} from Excel; "
          f"{teams} of {n} teams read")
    ok_csv, bad_csv = replay(from_csv)
    ok_xlsx, bad_xlsx = replay(from_xlsx)
    print(f"replay: {ok_csv} of {ok_csv + bad_csv} stored answers give the same score on maps imported from CSV, "
          f"{ok_xlsx} of {ok_xlsx + bad_xlsx} from Excel")


print("all checks passed" if not failures else f"{len(failures)} checks failed")
sys.exit(1 if failures else 0)
