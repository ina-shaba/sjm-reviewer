import re

from criteria import (COT_LEVELS, _col, _content, _ev, _in_row, _is_gains, _label, _rownum, connections_phase_tag,
                      cot_row_score, coverage_row_tag, thread_cells, trade_off_tag)

PLACES: dict = {}
ROW_NAME = {"environmental": "Environmental Impact", "social": "Social Impact"}
LEVEL = {"person_or_item": "one person", "group": "a group", "organisation": "an organisation", "society": "society"}


def _short(text, words: int = 14) -> str:
    w = " ".join(str(text or "").split()).split(" ")
    return " ".join(w[:words]) + ("…" if len(w) > words else "")


def _q(item, cells):
    c = _ev(item, cells)
    return (c, _short(item.get("quote", ""))) if c else None


def _text(coord, cells) -> str:
    return str(cells.get(coord, "")).split(":", 1)[-1].strip() if isinstance(cells, dict) else ""


def _order(coords):
    return sorted(coords, key=lambda c: (_rownum(c), _col(c)))


USERS = "user group table"


def _phase(coord) -> str:
    place = PLACES.get(coord)
    if place and place[0] == USERS:
        return f"your {USERS}"
    return f"“{place[1]}”" if place and place[1] else coord


def _where(coord, row: bool = True) -> str:
    place = PLACES.get(coord)
    if not place:
        return coord
    layer, phase = place
    if layer == USERS:
        return f"your {USERS}"
    if row and layer and phase:
        return f"your {layer} row in “{phase}”"
    if phase:
        return f"in “{phase}”"
    return f"your {layer} row" if layer else coord


def _cell(coord) -> str:
    place = PLACES.get(coord)
    if place and place[0] == USERS:
        return f"your {USERS}"
    return f"the {place[0]} cell" if place and place[0] else coord


def _cap(text: str) -> str:
    return text[:1].upper() + text[1:]


def _ex(found, row: bool = True) -> str:
    return f"{_where(found[0], row)}: “{found[1]}”"


def _and(items) -> str:
    items = list(items)
    return ", ".join(items[:-1]) + " or " + items[-1] if len(items) > 1 else (items[0] if items else "")


def _parts(level, shows=None, missing=None, question=None) -> dict:
    return {"level": level, "shows": shows or "", "missing": missing or "", "question": question or ""}


Q_COVERAGE_EMPTY = "What changes for nature, or for people who don't use your product, when many people use it?"


def coverage(p: dict, cells) -> dict:
    tag, how, row_cells = {}, {}, {}
    for key in ROW_NAME:
        row = p.get(key) or {}
        tag[key] = coverage_row_tag(row, cells, key)
        how[key] = [f for f in (_q(i, cells) for i in row.get("explains_how", []))
                    if f and _in_row(f[0], cells, key)]
        row_cells[key] = _order(c for c in cells if _in_row(c, cells, key)) if isinstance(cells, dict) else []

    def example(key):
        if how[key]:
            return how[key][0]
        return next(((c, _short(_text(c, cells))) for c in row_cells[key]), None)

    def result_only(key):
        explained = {c for c, _ in how[key]}
        return next(((c, _short(_text(c, cells))) for c in row_cells[key] if c not in explained), None)

    env, soc = tag["environmental"], tag["social"]
    if env == "absent" and soc == "absent":
        return _parts(0, missing="Your Environmental Impact and Social Impact rows are empty.",
                      question=Q_COVERAGE_EMPTY)
    if "absent" in (env, soc):
        filled = "social" if env == "absent" else "environmental"
        empty = "environmental" if filled == "social" else "social"
        ex = example(filled)
        return _parts(1, f"Your {ROW_NAME[filled]} row is filled" + (f", for example {_ex(ex, row=False)}." if ex else "."),
                      f"Your {ROW_NAME[empty]} row is empty.", Q_COVERAGE_EMPTY)
    if env == "generic" and soc == "generic":
        ex = result_only("environmental") or result_only("social")
        return _parts(1, "Both impact rows are filled.",
                      "They say what happens, but not how." + (f" For example {_ex(ex)}." if ex else ""),
                      "Pick one of these results. What exactly has to happen to get there?")
    if env == "concrete_new" and soc == "concrete_new":
        ex = example("environmental") or example("social")
        return _parts(3, "Both rows explain how things change and add new points"
                      + (f", for example {_ex(ex)}." if ex else "."), None,
                      "Is there a bad effect of your product that your map doesn't show yet?")
    if "generic" in (env, soc):
        good = "social" if env == "generic" else "environmental"
        other = "environmental" if good == "social" else "social"
        ex = example(good)
        return _parts(2, f"Your {ROW_NAME[good]} row explains how things change"
                      + (f", for example {_ex(ex, row=False)}." if ex else "."),
                      f"Your {ROW_NAME[other]} row only names results.",
                      f"In your {ROW_NAME[other]} row: what changes, step by step, and for whom?")
    repeating = [k for k in ROW_NAME if tag[k] == "concrete_repeated"]
    ex = example("environmental") or example("social")
    if len(repeating) == 2:
        missing = "Your Environmental Impact and Social Impact rows mostly repeat your user rows."
        question = "Hide your user rows. What do your Environmental Impact and Social Impact rows tell that they don't?"
    else:
        missing = f"Your {ROW_NAME[repeating[0]]} row mostly repeats your user rows."
        question = f"Hide your user rows. What does your {ROW_NAME[repeating[0]]} row tell that they don't?"
    return _parts(2, "Both rows explain how things change" + (f", for example {_ex(ex)}." if ex else "."),
                  missing, question)


def _phase_count(cells, tags) -> int:
    if isinstance(cells, dict):
        return len({re.match(r"[A-Z]+", c).group(0) for c in cells if not _label(c, cells).startswith("background")})
    return len(tags)


def _map_phases(cells) -> list:
    if not isinstance(cells, dict):
        return []
    found = [(re.match(r"[A-Z]+", c).group(0), _text(c, cells)) for c in cells if _label(c, cells) == "phases"]
    return sorted(((col, name) for col, name in found if col != "A" and name and "group" not in name.lower()),
                  key=lambda x: _col(x[0]))


def connections(p: dict, cells) -> dict:
    tags = {}
    for ph in p.get("phases", []):
        key = re.sub(r"[^A-Z]", "", str(ph.get("column", "")).upper()) or ph.get("phase")
        tags.setdefault(key, (connections_phase_tag(ph, cells), ph))  # first entry per phase counts, as in scoring
    n = _phase_count(cells, tags)
    visible = [ph for t, ph in tags.values() if t.startswith("visible")]
    ripples = [ph for t, ph in tags.values() if t == "visible_ripples"]
    map_phases = _map_phases(cells)

    link = next(((ph.get("phase"), c, e) for ph in visible
                 for c, e in [(_q(ph.get("cause"), cells), _q(ph.get("effect"), cells))] if c and e), None)
    shows = None
    if visible:
        shows = f"In {len(visible)} of {n} phases, your cells explain each other"
        shows += (f", for example in “{link[0]}”: {_cell(link[1][0])} (“{_short(link[1][1], 8)}”) leads to "
                  f"{_cell(link[2][0])} (“{_short(link[2][1], 8)}”)." if link else ".")

    if all(t == "independent" for t, _ in tags.values()):
        first = next((ph.get("phase") for _, ph in tags.values() if ph.get("phase")), None) \
            or (map_phases[0][1] if map_phases else None)
        return _parts(0, None, "In your phases, the cells stand next to each other but don't say how they "
                      "belong together.", f"In “{first}”: which cell leads to which, and why?" if first
                      else "Pick one phase: which cell leads to which, and why?")
    if len(visible) * 2 < n:
        quiet = [(ph.get("phase"), ph) for t, ph in tags.values() if not t.startswith("visible") and ph.get("phase")]
        seen_cols = {re.sub(r"[^A-Z]", "", str(ph.get("column", "")).upper()) for _, ph in tags.values()}
        quiet += [(name, {"column": col}) for col, name in map_phases if col not in seen_cols]
        names = [q[0] for q in quiet[:2]]
        missing = (f"In phases like “{names[0]}” and “{names[1]}”, the “because” is missing." if len(names) == 2
                   else f"In “{names[0]}”, the “because” is missing." if names
                   else "In most phases, the “because” is missing.")
        if names:
            ph = quiet[0][1]
            col = re.sub(r"[^A-Z]", "", str(ph.get("column", "")).upper())
            cause = _q(ph.get("cause"), cells)
            cell = cause[0] if cause else None
            if not cell and col and isinstance(cells, dict):
                cell = next((c for c in _order(cells) if re.match(r"[A-Z]+", c).group(0) == col
                             and _content(c, cells)), None)
            question = (f"In “{names[0]}”: what does {_cell(cell)} lead to? Can you write the “because” into the cells?"
                        if cell else f"In “{names[0]}”: which cell leads to which? Can you write the “because” "
                                     "into the cells?")
        else:
            question = "Pick one phase: which cell leads to which? Can you write the “because” into the cells?"
        return _parts(1, shows, missing, question)
    if ripples:
        ph = ripples[0]
        r = _q(ph.get("ripple"), cells)
        who = (ph.get("who_outside") or "").strip()
        return _parts(3, "Your cells explain each other, and your map reaches people outside your users: "
                      + who + (f" ({_where(r[0])})." if r else "."), None,
                      "Is that good for everyone, or does someone lose out?")
    return _parts(2, shows, "All effects stay with your users.",
                  "Who else notices when many people use your product: neighbours, shops, a city?")


def change_over_time(p: dict, cells) -> dict:
    rows = (p.get("rows") or [])[:3]
    if not rows:
        return _parts(0, None, "None of your rows changes from phase to phase yet.",
                      "Which row of your map tells a story from the first phase to the last?")
    scored = [(cot_row_score(r, cells), _is_gains(r, cells), r) for r in rows]
    # a growing Gains row decides, as in scoring
    gains = [x for x in scored if x[1] and x[0] >= 2]
    s, _, r = max(gains or scored, key=lambda x: x[0])
    name, thing = f"“{(r.get('row') or 'Gains').strip()}”", (r.get("growing_thing") or "").strip()
    t = thread_cells(r, cells) if "thread" in r else [c for c in (_ev(r.get("starts"), cells),
                                                                  _ev(r.get("biggest"), cells)) if c]
    span = f" from {_phase(t[0])} to {_phase(t[-1])}" if len(t) >= 2 else ""
    what = f": {thing}" if thing else ""
    grows = f"In your {name} row, one thing grows{span}{what}"
    if s >= 3:
        return _parts(3, f"In your {name} row, one thing grows{span} and reaches from "
                      f"{LEVEL.get(r.get('first_affected'), 'one person')} to "
                      f"{LEVEL.get(r.get('last_affected'), 'more people')}{what}.", None,
                      "What does this growth cost, and who pays for it?")
    if s == 2:
        brk = (r.get("break_at") or "").strip()
        brk = _phase(brk) if re.fullmatch(r"[A-Z]{1,2}\d{1,3}", brk) else brk
        if not r.get("follows") or brk:
            return _parts(2, grows + ".",
                          f"{_cap(brk)} doesn't follow from the phase before." if brk
                          else "One phase doesn't follow from the phase before.",
                          f"What in the phase before makes {brk} possible?" if brk
                          else "Which phase doesn't follow from the one before, and what would make it possible?")
        start = r.get("first_affected") if r.get("first_affected") in LEVEL else "person_or_item"
        higher = [LEVEL[x] for x in COT_LEVELS[COT_LEVELS.index(start) + 1:]]
        return _parts(2, grows + ".", f"It stays with {LEVEL[start]}.",
                      f"By the last phase, who else changes because of this: {_and(higher)}?" if higher
                      else "By the last phase, who else changes because of this?")
    if s == 1:
        return _parts(1, f"Your {name} row shows a different benefit in each phase.", "Nothing comes back and grows.",
                      "What could come back in every phase and get bigger, like a habit that becomes a team routine?")
    return _parts(0, None, "Your phases are in no order that makes sense.",
                  "What happens first in your journey, and what follows from it?")


def trade_offs(p: dict, cells) -> dict:
    rank = {"not_a_cost": 0, "unnamed": 1, "named": 2, "both_sides": 3}
    cands = [(rank[trade_off_tag(c, cells)], c) for c in p.get("candidates", [])]
    best, c = max(cands, key=lambda x: x[0]) if cands else (0, {})
    cost = _q(c.get("cost"), cells) if c else None
    if best == 0 or not cost:
        return _parts(0, None, "Your map shows only good things.",
                      "What does your product cost: for users, for other people, for nature, or in money? "
                      "And who pays?")
    if best == 1:
        return _parts(1, f"You name a cost in {_ex(cost)}.", "It doesn't say who pays for it.",
                      "Who exactly pays this cost: which person, group or place?")
    if best == 2:
        who = (c.get("who_pays") or "").strip()
        return _parts(2, f"You name a cost and who pays in {_ex(cost)} ({who}).",
                      "The gain behind this cost is in another cell, or missing.",
                      "Which gain of your product causes this cost? Can you put both in one cell?")
    gain = _q(c.get("gain"), cells)
    return _parts(3, f"{_cap(_where(cost[0]))} shows both sides: “{gain[1] if gain else ''}”, but “{cost[1]}”.", None,
                  "Can you keep the gain and make the cost smaller?")


PARTS = {"coverage": coverage, "connections": connections,
         "change_over_time": change_over_time, "trade_offs": trade_offs}


def evidence(parsed: dict, cells) -> list[str]:
    found, stack = [], [parsed]
    while stack:
        x = stack.pop(0)
        if isinstance(x, dict):
            if {"cell", "quote"} <= set(x):
                c = _ev(x, cells)
                if c and c not in found:
                    found.append(c)
            stack.extend(v for v in x.values() if isinstance(v, (dict, list)))
        elif isinstance(x, list):
            stack.extend(x)
    return found
