import re
from pathlib import Path

import openpyxl


def normalise(name: str) -> str:
    key = re.sub(r"[^a-z0-9]", "", str(name).lower())
    return key


def _clean(value) -> str:
    text = str(value).replace("_x000B_", " ").replace("\xa0", " ")
    return re.sub(r"\s+", " ", text).strip()


def _first_line(value) -> str:
    lines = [l for l in str(value).replace("_x000B_", "\n").splitlines() if l.strip()]
    return _clean(lines[0])[:60] if lines else _clean(value)[:60]


def map_to_text(path) -> str:
    ws = openpyxl.load_workbook(path, data_only=True).worksheets[0]
    rows = [row for row in ws.iter_rows() if any(c.value not in (None, "") for c in row)]
    phase_idx = next((i for i, row in enumerate(rows)
                      if "phase" in str(row[0].value or "").lower()), None)
    lines, layer = [], None
    for i, row in enumerate(rows):
        cells = [(c.coordinate, _clean(c.value)) for c in row if c.value not in (None, "")]
        cells = [(coord, text) for coord, text in cells if text]
        if not cells:
            continue
        if phase_idx is not None and i < phase_idx:
            label = "background (user group table)"
        elif phase_idx is not None and i == phase_idx:
            label = "phases"
        elif row[0].value not in (None, ""):
            layer = _first_line(row[0].value)
            label = layer
        else:
            label = f"{layer} (continued)" if layer else "unlabelled"
        body = " || ".join(f"[{coord}] {text}" for coord, text in cells)
        lines.append(f"ROW {row[0].row} | {label} | {body}")
    return "\n".join(lines)


def map_to_text_by_phase(path) -> str:
    if hasattr(path, "seek"):
        path.seek(0)
    ws = openpyxl.load_workbook(path, data_only=True).worksheets[0]
    rows = [row for row in ws.iter_rows() if any(c.value not in (None, "") for c in row)]
    pidx = next((i for i, row in enumerate(rows) if "phase" in str(row[0].value or "").lower()), None)
    if pidx is None:
        if hasattr(path, "seek"):
            path.seek(0)
        return map_to_text(path)
    lines = []
    for row in rows[:pidx]:
        cells = [(c.coordinate, _clean(c.value)) for c in row if c.value not in (None, "")]
        cells = [(k, t) for k, t in cells if t]
        if cells:
            lines.append(f"ROW {row[0].row} | background (user group table) | "
                         + " || ".join(f"[{k}] {t}" for k, t in cells))
    group_col, phases = None, []
    for c in rows[pidx][1:]:
        if c.value in (None, ""):
            continue
        if group_col is None and not phases and "group" in str(c.value).lower():
            group_col = c.column_letter
            continue
        phases.append((c.column_letter, _first_line(c.value)))
    layer, meta = None, []
    for row in rows[pidx + 1:]:
        if row[0].value not in (None, ""):
            layer = _first_line(row[0].value)
        g = ws[f"{group_col}{row[0].row}"].value if group_col else None
        meta.append((row[0].row, layer or "unlabelled", _clean(g) if g else None))
    for col, name in phases:
        lines.append(f"\nPHASE {name} (column {col})")
        for r, lay, g in meta:
            v = ws[f"{col}{r}"].value
            if v in (None, "") or not _clean(v):
                continue
            lines.append(f"  [{col}{r}] {lay}{' (' + g + ')' if g else ''}: {_clean(v)}")
    return "\n".join(lines)


_CELL_AT = re.compile(r"\[([A-Z]{1,2}\d{1,3})\]\s*")


def cells_from_text(text: str) -> dict:
    cells = {}
    for line in text.splitlines():
        if line.startswith("ROW "):
            parts = line.split(" | ", 2)
            if len(parts) < 3:
                continue
            label, body = parts[1], parts[2]
            for seg in body.split(" || "):
                m = _CELL_AT.match(seg.strip())
                if m:
                    cells[m.group(1)] = f"{label}: {seg.strip()[m.end():]}"
        else:
            m = _CELL_AT.match(line.strip())
            if m:                                    # phase view: "[D14] Layer (group): text"
                cells[m.group(1)] = line.strip()[m.end():]
    return cells


def map_name(path: Path) -> str:
    return Path(path).stem


# cohort folders inside maps/, matched loosely (capitals and punctuation ignored)
FOLDER_COHORT = {"sose25": "SS25", "ss25": "SS25", "wise2526": "WS25/26", "ws2526": "WS25/26",
                 "sose26": "SS26", "ss26": "SS26", "projektwoche": "project week", "projectweek": "project week"}


def find_maps(maps_dir: Path):
    maps, duplicates = {}, []
    for p in sorted(Path(maps_dir).rglob("*.xlsx")):
        if p.name.startswith(("~$", ".")):
            continue
        key = normalise(p.stem)
        if key in maps:
            duplicates.append((maps[key], p))
        else:
            maps[key] = p
    return maps, duplicates


def folder_cohort(path: Path, maps_dir: Path):
    rel = Path(path).relative_to(maps_dir)
    if len(rel.parts) < 2:
        return None
    return FOLDER_COHORT.get(re.sub(r"[^a-z0-9]", "", rel.parts[0].lower()), rel.parts[0])


if __name__ == "__main__":
    import sys
    for p in sys.argv[1:]:
        text = map_to_text(Path(p))
        print(f"===== {p} (about {len(text) // 4} tokens) =====")
        print(text)
