import sys
import tempfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import bridge
import feedback
import map_import
from sjm import map_to_text

FIXTURES = Path(__file__).resolve().parent / "fixtures"
FIXTURE = FIXTURES / "figjam_template_2_groups.csv"
failures = []


def check(ok, message):
    if not ok:
        failures.append(message)
        print("  FAIL", message)
    return bool(ok)


with tempfile.TemporaryDirectory() as tmp:
    table, info = map_import.convert(map_import.read_rows(FIXTURE))
    check(info["phases"] == ["Awareness", "Exploration", "Phase 3", "Phase 4", "Phase 5", "Phase 6"],
          f"template phases: {info['phases']}")
    check(info["groups"] == ["User Group 01", "User Group 02"], f"template groups: {info['groups']}")
    check([x["key"] for x in info["layers"]] == ["actions", "goals", "gains", "pains", "interactions",
                                                  "environment", "social"], f"template layers: {info['layers']}")
    check(info["team"] is None and any("team name" in w for w in info["warnings"]), "template: missing team not reported")
    check(info["problems"] == [], f"template: problems {info['problems']}")
    no_social = [r for r in map_import.read_rows(FIXTURE) if "social" not in r[0].lower()]
    _, info4 = map_import.convert(no_social)
    check(len(info4["problems"]) == 1 and "Social Impact" in info4["problems"][0],
          f"a map without a Social Impact row: problems {info4['problems']}")
    rows = map_import.read_rows(FIXTURE)
    pad = [""] * (len(rows[0]) - 2)
    for first_row in (["Team", "ShareCart"] + pad,
                      ["ShareCart", ""] + pad,
                      ["TEAMNAME: ShareCart", ""] + pad,
                      ["TEAMNAME", "ShareCart"] + pad,
                      ["", "ShareCart"] + pad):
        table2, info2 = map_import.convert([first_row] + rows)
        check(info2["team"] == "ShareCart" and table2 == table, f"team row {first_row[:2]}: team {info2['team']!r}, "
              f"map {'unchanged' if table2 == table else 'changed'}")
        check(info2["content_hash"] == info["content_hash"], f"team row {first_row[:2]} changes the content hash")
    table3, info3 = map_import.convert(map_import.read_rows(FIXTURES / "figjam_template_teamname.csv"))
    check(info3["team"] is None and any("team name" in w for w in info3["warnings"]),
          "template with an unfilled TEAMNAME cell: not reported as missing")
    check(table3 == table, "template with a TEAMNAME row: the map the model reads changed")
    out = Path(tmp) / "template.xlsx"
    map_import.write_xlsx(table, out)
    text = map_to_text(out)
    users = bridge.read_map(out)["grid"]["users"]
    check([u["layer"] for u in users] == ["User Group", "User Group 01", "User Group 02"]
          and users[0]["cells"].get("B", "").startswith("What is the role"), f"template: user group table {users}")
    feedback.PLACES = bridge.places(out)
    named = [feedback._where(f"{col}{u['row']}") for u in users for col in ["A", *u["cells"]]]
    check(all(n == "your user group table" for n in named), f"template: user table cells named {set(named)}")
    check(feedback._where(f"B{max(r['row'] for r in bridge.read_map(out)['grid']['rows'])}")
          == "your Social Impact row in “Awareness”", "template: journey cells no longer named by row and phase")
    check("| Environmental Impact |" in text and "| Social Impact |" in text, "template: impact rows not found")
    check("\u2028" not in text, "template: a hidden line separator (U+2028) reached the model")
    print(f"template: {len(info['phases'])} phases, {len(info['groups'])} user groups, {len(info['layers'])} layers, "
          f"{len(info['warnings'])} warnings")

print("all checks passed" if not failures else f"{len(failures)} checks failed")
sys.exit(1 if failures else 0)
