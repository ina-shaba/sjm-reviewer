import re

import feedback as fb
from criteria import _is_gains, connections_phase_tag, cot_row_score, coverage_row_tag, thread_cells, trade_off_tag, _ev

ROW_WORDS = {
    "absent": "empty",
    "generic": "fewer than half of its cells explain how",
    "concrete_repeated": "explains how, but adds fewer than two points of its own",
    "concrete_new": "explains how and adds points of its own",
}


def _list(items) -> str:
    items = [f"“{x}”" for x in items]
    return ", ".join(items[:-1]) + " and " + items[-1] if len(items) > 1 else (items[0] if items else "")


def coverage(p: dict, cells) -> str:
    env = coverage_row_tag(p.get("environmental") or {}, cells, "environmental")
    soc = coverage_row_tag(p.get("social") or {}, cells, "social")
    return f"Environmental Impact row: {ROW_WORDS[env]}. Social Impact row: {ROW_WORDS[soc]}."


def connections(p: dict, cells) -> str:
    tags = {}
    for ph in p.get("phases", []):
        key = re.sub(r"[^A-Z]", "", str(ph.get("column", "")).upper()) or ph.get("phase")
        tags.setdefault(key, (connections_phase_tag(ph, cells), ph))
    if all(t == "independent" for t, _ in tags.values()):
        return "No phase links its cells: they stand next to each other."
    n = fb._phase_count(cells, tags)
    visible = [ph for t, ph in tags.values() if t.startswith("visible")]
    implied = [ph.get("phase") for t, ph in tags.values() if t == "implied" and ph.get("phase")]
    ripples = [ph for t, ph in tags.values() if t == "visible_ripples"]
    names = [ph.get("phase") for ph in visible if ph.get("phase")]
    out = [f"A visible link in {len(visible)} of {n} phases" + (f" ({_list(names)})" if names else "") + "."]
    if implied:
        out.append(f"Implied, but not written into the cells, in {_list(implied)}.")
    if len(visible) * 2 < n:
        out.append("That is fewer than half of the phases.")
    elif ripples:
        who = (ripples[0].get("who_outside") or "").strip()
        out.append("An effect reaches people outside the users" + (f": {who}." if who else "."))
    else:
        out.append("No effect reaches people outside the users.")
    return " ".join(out)


def change_over_time(p: dict, cells) -> str:
    rows = (p.get("rows") or [])[:3]
    if not rows:
        return "No row was assessed."
    scored = [(cot_row_score(r, cells), _is_gains(r, cells), r) for r in rows]
    gains = [x for x in scored if x[1] and x[0] >= 2]
    s, _, r = max(gains or scored, key=lambda x: x[0])
    name = (r.get("row") or "Gains").strip()
    if s == 0:
        return f"{name} row: the phases are in no order that makes sense."
    if s == 1:
        return f"{name} row: something different in each phase; nothing comes back and grows."
    thing = (r.get("growing_thing") or "").strip()
    t = thread_cells(r, cells) if "thread" in r else [c for c in (_ev(r.get("starts"), cells),
                                                                  _ev(r.get("biggest"), cells)) if c]
    span = f" from {fb._phase(t[0])} to {fb._phase(t[-1])}" if len(t) >= 2 else ""
    grows = f"{name} row: one thing grows{span}" + (f" ({thing})" if thing else "")
    first = fb.LEVEL.get(r.get("first_affected"), "one person")
    if s >= 3:
        last = fb.LEVEL.get(r.get("last_affected"), "more people")
        return f"{grows}. Each phase follows from the one before, and it reaches from {first} to {last}."
    brk = (r.get("break_at") or "").strip()
    brk = fb._phase(brk) if re.fullmatch(r"[A-Z]{1,2}\d{1,3}", brk) else brk
    if not r.get("follows") or brk:
        return f"{grows}. But " + (f"{brk} doesn't follow from the phase before." if brk
                                   else "one phase doesn't follow from the one before.")
    return f"{grows}. But it stays with {first}."


def trade_offs(p: dict, cells) -> str:
    rank = {"not_a_cost": 0, "unnamed": 1, "named": 2, "both_sides": 3}
    cands = [(rank[trade_off_tag(c, cells)], c) for c in p.get("candidates", [])]
    if not cands:
        return "No cost: the map shows only good things."
    best, c = max(cands, key=lambda x: x[0])
    cost = fb._q(c.get("cost"), cells)
    if best == 0 or not cost:
        return "No cost the product causes: what the model found is an old problem, or not in the map."
    where = fb._where(cost[0])
    if best == 1:
        return f"A cost in {where}, but not who pays for it."
    if best == 2:
        who = (c.get("who_pays") or "").strip()
        return f"A cost in {where}, and who pays" + (f": {who}" if who else "") + ". The gain behind it is in another cell."
    return f"Gain and cost in one cell, {where}: who gains, and who pays."


WHY = {"coverage": coverage, "connections": connections, "change_over_time": change_over_time, "trade_offs": trade_offs}


def evidence_items(parsed: dict, cells) -> list:
    found, stack = [], [parsed]
    while stack:
        x = stack.pop(0)
        if isinstance(x, dict):
            if {"cell", "quote"} <= set(x):
                c = _ev(x, cells)
                item = {"cell": c, "quote": " ".join(str(x.get("quote") or "").split())}
                if c and item["quote"] and item not in found:
                    found.append(item)
            stack.extend(v for v in x.values() if isinstance(v, (dict, list)))
        elif isinstance(x, list):
            stack.extend(x)
    return found
