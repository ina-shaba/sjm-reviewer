import glob
import json
import os
import re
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
import openpyxl
from sjm import cells_from_text, find_maps, map_to_text, normalise

CODE = re.compile(r"(?<![A-Za-z])[A-Z]{1,2}\d{1,3}(?!\d)")

EXPECT = {
    "coverage": {0: ["row: empty. Social Impact row: empty"], 3: ["adds points of its own. Social", "adds points of its own."]},
    "connections": {0: ["No phase links"], 1: ["fewer than half"], 2: ["No effect reaches"], 3: ["reaches people outside"]},
    "change_over_time": {0: ["no order"], 1: ["nothing comes back"], 2: [". But "], 3: ["Each phase follows"]},
    "trade_offs": {0: ["No cost"], 1: ["not who pays"], 2: ["and who pays"], 3: ["Gain and cost in one cell"]},
}

failures = []


def check(ok, message):
    if not ok:
        failures.append(message)
        print("  FAIL", message)
    return bool(ok)


def replay_client(raw):
    msg = SimpleNamespace(content=raw, reasoning_content="")
    create = lambda **_: SimpleNamespace(choices=[SimpleNamespace(message=msg)], usage=None)
    return SimpleNamespace(chat=SimpleNamespace(completions=SimpleNamespace(create=create)))


files, _ = find_maps(EVAL / "maps")
answers = sorted(f for run in ("v8-dev", "v8-holdout") for f in glob.glob(str(EVAL / "runs" / run / "raw" / "*__1.json")))
ok = 0
for f in answers:
    d = json.load(open(f))
    name, crit, _ = os.path.basename(f)[:-5].split("__")
    raw = d.get("raw_text") or json.dumps(d["parsed"])
    bridge.make_client = lambda raw=raw: replay_client(raw)
    path = files[normalise(name)]
    out = bridge.check(path, crit, EVAL / "prompts" / "v8", 1)
    why, level = out.get("why", ""), out["score"]
    good = check(out["score"] == d["score"], f"{name} {crit}: score {out['score']}, evaluation {d['score']}")
    good &= check(why.strip().endswith("."), f"{name} {crit}: no reason ({why!r})")
    good &= check(not CODE.search(re.sub(r"“[^”]*”", "", why)), f"{name} {crit}: cell code in the reason: {why}")
    wanted = EXPECT[crit].get(level)
    good &= check(not wanted or any(w in why for w in wanted), f"{name} {crit} level {level}: reason {why!r}")
    cells = cells_from_text(map_to_text(path))
    for item in out.get("evidence_items", []):
        good &= check(item["cell"] in cells and item["quote"], f"{name} {crit}: evidence {item} not in the map")
    good &= check(set(out.get("evidence", [])) == {i["cell"] for i in out.get("evidence_items", [])},
                  f"{name} {crit}: evidence cells and evidence items differ")
    ok += good

print(f"reasons: {ok} of {len(answers)} answers have a reason that matches their level, and valid evidence")

with tempfile.TemporaryDirectory() as tmp:
    out = Path(tmp) / "scores.xlsx"
    rows = [{"source": "WiSe 26/27", "team": "ShareCart", "version": 2, "added": "2026-10-21",
             "criteria": {"coverage": {"model": 3, "unsure": False, "yours": 3, "note": ""},
                          "connections": {"model": 2, "unsure": True, "yours": 3, "note": "reaches non-users"},
                          "change_over_time": {"model": 2, "unsure": False, "yours": 2},
                          "trade_offs": {"model": 2, "unsure": False, "yours": None}}}]
    bridge.export_xlsx({"rows": rows}, out)
    ws = openpyxl.load_workbook(out).worksheets[0]
    head = [c.value for c in ws[1]]
    line = dict(zip(head, [c.value for c in ws[2]]))
    check(line["Team"] == "ShareCart" and line["Connections (model)"] == 2 and line["Connections unsure"] == "yes"
          and line["Connections (reviewer)"] == 3, f"export: {line}")
    check(line["Total (model)"] == 9 and line["Total (reviewer)"] is None and line["Levels that match"] is None,
          f"export totals: {line}")
    check(line["Notes"] == "Connections: reaches non-users", f"export notes: {line['Notes']!r}")
    formula = [{"source": "=1+1", "team": "=HYPERLINK(\"https://example.org\")", "version": 1, "added": "2026-10-21",
                "criteria": {"coverage": {"model": 1, "unsure": False, "yours": 1, "note": "=SUM(1,1)"}}}]
    bridge.export_xlsx({"rows": formula}, out)
    row = openpyxl.load_workbook(out).worksheets[0][2]
    check(all(c.data_type != "f" for c in row), f"export: a formula was written: {[c.value for c in row]}")
    check(row[1].value == '=HYPERLINK("https://example.org")', f"export: team {row[1].value!r}")
    print("export: one map written and read back; text that starts with = stays text")

print("all checks passed" if not failures else f"{len(failures)} checks failed")
sys.exit(1 if failures else 0)
