import glob
import json
import os
import sys
from pathlib import Path
from types import SimpleNamespace

EVAL = Path(os.environ.get("EVALUATION_DIR") or "~/prompting").expanduser()
if not (EVAL / "score.py").is_file():
    print(f"no evaluation folder at {EVAL}: skipped")
    sys.exit(0)
os.environ.setdefault("SCORING_DIR", str(EVAL))
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import bridge
from sjm import find_maps, normalise


class Replay:
    def __init__(self, text):
        self.chat = SimpleNamespace(completions=SimpleNamespace(create=self._create))
        self.text = text

    def _create(self, **_):
        msg = SimpleNamespace(content=self.text, reasoning_content="")
        return SimpleNamespace(choices=[SimpleNamespace(message=msg)], usage=None)


files, _ = find_maps(EVAL / "maps")
read_ok = sum(bool(bridge.read_map(p)["grid"]["phases"]) for p in files.values())
print(f"read_map: {read_ok} of {len(files)} maps read")

ok = bad = 0
parts_ok = parts_bad = 0
answers = sorted(f for run in ("v8-dev", "v8-holdout") for f in glob.glob(str(EVAL / "runs" / run / "raw" / "*__1.json")))
for f in answers:
    d = json.load(open(f))
    name, crit, _ = os.path.basename(f)[:-5].split("__")
    raw = d.get("raw_text") or json.dumps(d["parsed"])
    bridge.make_client = lambda raw=raw: Replay(raw)
    out = bridge.check(files[normalise(name)], crit, EVAL / "prompts" / "v8", 1)
    if out["score"] == d["score"]:
        ok += 1
    else:
        bad += 1
        print("  DIFFERS", name, crit, "bridge", out["score"], "evaluation", d["score"])
    q = out.get("question", "")
    if (q.endswith("?") and (out.get("shows") or out.get("missing")) and out["feedback_level"] == out["score"]
            and (out["score"] < 3 or not out.get("missing"))):
        parts_ok += 1
    else:
        parts_bad += 1
        print("  FEEDBACK", name, crit, "score", out["score"], "situation", out.get("feedback_level"),
              [out.get("shows"), out.get("missing"), q])
if not answers:
    print(f"no stored v8 answers found in {EVAL}/runs (v8-dev, v8-holdout); replay skipped")
print(f"replay: {ok} of {ok + bad} stored answers give the same level")
print(f"feedback: {parts_ok} of {parts_ok + parts_bad} give a question, and what the map shows or what is missing, "
      "for the situation that matches the level")
sys.exit(0 if bad == 0 and parts_bad == 0 and read_ok == len(files) else 1)
