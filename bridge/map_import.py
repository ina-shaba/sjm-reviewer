#!/usr/bin/env python3
import argparse
import csv
import hashlib
import io
import json
import re
import sys
from pathlib import Path

from openpyxl import Workbook, load_workbook
from openpyxl.cell.cell import ILLEGAL_CHARACTERS_RE
from openpyxl.styles import Alignment

LAYERS = [
    ("actions", r"(user )?actions?|core activit(y|ies)",
     "User Actions\nWhat does the user actually do at this stage?"),
    ("goals", r"(user )?goals?",
     "User Goals\nWhat do they want to achieve here?"),
    ("gains", r"gains?",
     "Gains\nWhat benefits or positive outcomes do they get at this stage?"),
    ("pains", r"pains?( points?)?( ?/ ?needs)?",
     "Pain Points / Needs\nWhat problems do they face? What support or resources do they need?"),
    ("interactions", r"interactions?",
     "Interactions\nWhat interactions take place in this phase, and through which medium?"),
    ("environment", r"environment(al)?( impacts?)?( assessment)?",
     "Environmental Impact\nHow does this step affect the environment? (energy use, waste, travel, resources)."),
    ("social", r"(social|societal)( impacts?)?( assessment)?",
     "Social Impact\nHow does this step affect people or communities? (fairness, inclusion, equity, collaboration)."),
    ("data", r"data( ?/ ?others?)?|others?",
     "Data / Others"),
]
LAYER_TEXT = {key: text for key, _, text in LAYERS}
PHASES_LABEL = "Journey Phases\nBreak the experience into clear stages."
TEAM_LABEL = re.compile(r"(your )?(team|team ?name|project|project ?name)\s*:?")
TEAM_INLINE = re.compile(r"(?:team ?name|team)\s*[:\-–]\s*(.+)", re.I)
GROUP_HEADER = re.compile(r"user ?groups?\s*:?")
GROUP_PLACEHOLDER = re.compile(r"user ?group ?0?\d+\s*:?")
TITLE = re.compile(r"(the )?systemic journey map")
DOTS = re.compile(r"[.…\s]*")
# hidden line separators from FigJam and Excel become normal line breaks
_SEPARATORS = str.maketrans({"\u2028": "\n", "\u2029": "\n", "\x0b": "\n", "\x0c": "\n", "\xa0": " "})


class MapFormatError(ValueError):
    pass


def clean(value) -> str:
    text = str(value if value is not None else "")
    text = text.replace("_x000B_", "\n").replace("\r\n", "\n").replace("\r", "\n").translate(_SEPARATORS)
    lines = [re.sub(r"[ \t]+", " ", line).strip() for line in ILLEGAL_CHARACTERS_RE.sub("", text).split("\n")]
    while lines and not lines[0]:
        lines.pop(0)
    while lines and not lines[-1]:
        lines.pop()
    return "\n".join(lines)


def first_line(value) -> str:
    text = clean(value)
    return text.split("\n", 1)[0] if text else ""


def layer_key(label: str):
    words = re.sub(r"\s+", " ", first_line(label).lower()).strip(" :")
    for key, pattern, _ in LAYERS:
        if re.fullmatch(pattern, words):
            return key
    return None


def read_csv(path) -> list:
    raw = Path(path).read_bytes()
    # FigJam exports UTF-8 with commas, Excel may save cp1252 with semicolons
    for encoding in ("utf-8-sig", "cp1252"):
        try:
            text = raw.decode(encoding)
            break
        except UnicodeDecodeError:
            continue
    else:
        raise MapFormatError("This file could not be read. Export the map from FigJam as CSV and upload that file.")
    head = text.split("\n", 1)[0]
    delimiter = ";" if head.count(";") > head.count(",") else ","
    return list(csv.reader(io.StringIO(text, newline=""), delimiter=delimiter))


def read_xlsx(path) -> list:
    try:
        ws = load_workbook(path, data_only=True).worksheets[0]
    except Exception:
        raise MapFormatError("This file could not be opened. Upload the map as CSV (FigJam export) or Excel (.xlsx).")
    return [["" if c.value is None else str(c.value) for c in row]
            for row in ws.iter_rows(min_row=1, max_row=ws.max_row, max_col=ws.max_column)]


def read_rows(path) -> list:
    suffix = Path(path).suffix.lower()
    if suffix == ".csv":
        rows = read_csv(path)
    elif suffix == ".xlsx":
        rows = read_xlsx(path)
    else:
        raise MapFormatError("Upload the map as CSV (FigJam export) or Excel (.xlsx).")
    if not any(any(str(c).strip() for c in row) for row in rows):
        raise MapFormatError("This file is empty. Export the map's table from FigJam as CSV.")
    return rows


def convert(rows: list, normalise: bool = True):
    width = max(len(r) for r in rows)
    table = [[clean(c) for c in r] + [""] * (width - len(r)) for r in rows]
    warnings = []

    p = next((i for i, r in enumerate(table) if "phase" in first_line(r[0]).lower()), None)
    if p is None:
        raise MapFormatError("No 'Journey Phases' row found. The first column of the table needs a cell "
                             "'Journey Phases', with one phase per column to its right.")

    team = None
    header = next((i for i in range(p) if GROUP_HEADER.fullmatch(first_line(table[i][0]).lower())), p)
    # team name: a "Team" row, "Team: name" in one cell, or the TEAMNAME cell filled in
    for i in range(header):
        filled = [first_line(c) for c in table[i] if c]
        label = first_line(table[i][0])
        if TEAM_LABEL.fullmatch(label.lower()):
            team = next((first_line(c) for c in table[i][1:] if c), None)
        elif len(filled) == 1 and TEAM_INLINE.fullmatch(filled[0]):
            team = TEAM_INLINE.fullmatch(filled[0]).group(1).strip()
        elif len(filled) == 1 and not TITLE.fullmatch(filled[0].lower()) and not layer_key(filled[0]):
            team = filled[0]
        else:
            continue
        del table[i]
        p -= 1
        break
    if team and TEAM_LABEL.fullmatch(team.lower()):
        team = None
    if not team:
        warnings.append("No team name in the file.")

    group_col = 1 if width > 1 and "group" in first_line(table[p][1]).lower() else None
    grid = table[p + 1:]

    phases = []
    for j in range(1, width):
        if j == group_col:
            continue
        name = first_line(table[p][j])
        if name and not DOTS.fullmatch(name):
            phases.append(name)
        elif any(r[j] for r in grid):
            label = f"Phase {len(phases) + 1}"
            warnings.append(f"{label} has no name yet. Give it a name in FigJam, or keep '{label}'.")
            if normalise:
                table[p][j] = label
            phases.append(label)
        elif normalise:
            table[p][j] = ""
    if not phases:
        raise MapFormatError("The 'Journey Phases' row has no phase names. Put one phase name per column.")
    if normalise:
        table[p][0] = PHASES_LABEL

    groups = []
    for i in range(p):
        row = table[i]
        name = first_line(row[0]).lower()
        if not name or GROUP_HEADER.fullmatch(name) or TITLE.fullmatch(name):
            continue
        if GROUP_PLACEHOLDER.fullmatch(name):
            if not any(row[1:]):
                if normalise:
                    table[i] = [""] * width
                continue
            warnings.append(f"The user group '{first_line(row[0])}' has no name yet.")
        groups.append(first_line(row[0]))

    layers, current = [], None
    for r in grid:
        label = first_line(r[0])
        filled = sum(1 for j, c in enumerate(r) if j > 0 and j != group_col and c)
        if not label:
            if filled and current is None:
                warnings.append("A row under the phases has no name in its first cell.")
            elif filled and layers:
                layers[-1]["filled"] += filled
            continue
        key = layer_key(label)
        if key and normalise:
            r[0] = LAYER_TEXT[key]
        elif not key:
            warnings.append(f"The row '{label}' is not part of the template. The model still reads it.")
        current = first_line(r[0])
        layers.append({"label": current, "key": key, "filled": filled})
    problems = []
    for key, name in (("environment", "Environmental Impact"), ("social", "Social Impact")):
        found = [x for x in layers if x["key"] == key]
        if not found:
            problems.append(f"No {name} row found. The check needs it for two of the four criteria.")
        elif not any(x["filled"] for x in found):
            warnings.append(f"The {name} row is empty.")

    digest = hashlib.sha256(json.dumps(table, ensure_ascii=False).encode()).hexdigest()
    return table, {"team": team, "phases": phases, "groups": groups, "layers": layers, "warnings": warnings,
                   "problems": problems, "content_hash": digest}


def write_xlsx(table: list, path) -> None:
    wb = Workbook()
    ws = wb.active
    ws.title = "Map"
    for i, row in enumerate(table, start=1):
        for j, value in enumerate(row, start=1):
            if not value:
                continue
            cell = ws.cell(row=i, column=j, value=value)
            if value.startswith("="):
                cell.data_type = "s"  # text like "= more users", not a formula
            cell.alignment = Alignment(wrap_text=True, vertical="top")
    wb.save(path)


def import_map(src, xlsx_path, normalise: bool = True) -> dict:
    table, info = convert(read_rows(src), normalise)
    write_xlsx(table, xlsx_path)
    return {**info, "xlsx": str(xlsx_path)}


def main() -> int:
    ap = argparse.ArgumentParser(description="Turn an uploaded map (FigJam CSV export or Excel file) into the Excel layout the evaluated scoring reads.")
    ap.add_argument("map", type=Path, help="the uploaded map: .csv (FigJam export) or .xlsx")
    ap.add_argument("--out", type=Path, required=True, help="the Excel file to write")
    ap.add_argument("--keep-labels", action="store_true", help="keep the template's labels as they are")
    args = ap.parse_args()
    try:
        out, code = import_map(args.map, args.out, normalise=not args.keep_labels), 0
    except MapFormatError as e:
        out, code = {"error": str(e), "kind": "map_format"}, 2
    except Exception as e:
        out, code = {"error": f"{e.__class__.__name__}: {e}"[:2000], "kind": "internal"}, 1
    sys.stdout.write(json.dumps(out, ensure_ascii=False))
    return code


if __name__ == "__main__":
    sys.exit(main())
