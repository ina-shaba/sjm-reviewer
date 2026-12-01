def _nullable(t):
    return {"type": [t, "null"]}

EVIDENCE = {"type": "array", "items": {"type": "string"}}
FLAGS = {
    "undecided": {"type": "boolean"},
    "what_it_turns_on": {"type": "string"},
}

def _obj(props: dict) -> dict:
    return {"type": "object", "properties": props,
            "required": list(props.keys()), "additionalProperties": False}

COVERAGE_TAGS = ["absent", "generic", "concrete_restates", "concrete_distinct"]
ROW_TAG = _obj({"reason": {"type": "string"}, "evidence": EVIDENCE,
                "tag": {"type": "string", "enum": COVERAGE_TAGS}})

PHASE_TAGS = ["empty", "independent", "implied", "visible_local", "visible_reaches"]

SCHEMAS = {
    "coverage": _obj({"environmental": ROW_TAG, "social": ROW_TAG, **FLAGS}),
    "connections": _obj({
        "phases": {"type": "array", "items": _obj({
            "phase": {"type": "string"},
            "reason": {"type": "string"}, "evidence": EVIDENCE,
            "tag": {"type": "string", "enum": PHASE_TAGS}})},
        **FLAGS}),
    "change_over_time": _obj({
        "rows": {"type": "array", "items": _obj({
            "row": {"type": "string"},
            "reason": {"type": "string"}, "evidence": EVIDENCE,
            "order_matters": {"type": "boolean"},
            "grows": {"type": "boolean"},
            "growing_dimension": {"type": "string"},
            "unbroken_chain": {"type": "boolean"},
            "reaches_beyond_actor": {"type": "boolean"}})},
        **FLAGS}),
    "trade_offs": _obj({
        "candidates": {"type": "array", "items": _obj({
            "cell": {"type": "string"},
            "text": {"type": "string"},
            "reason": {"type": "string"},
            "new_cost_of_solution": {"type": "boolean"},
            "wish_not_cost": {"type": "boolean"},
            "affected_party": _nullable("string"),
            "gain_cell": _nullable("string"),
            "shared_mechanism": {"type": "boolean"}})},
        **FLAGS}),
}


def score_coverage(r: dict) -> int:
    env, soc = r["environmental"]["tag"], r["social"]["tag"]
    if env == "absent" and soc == "absent":
        return 0
    if env in ("absent", "generic") or soc in ("absent", "generic"):
        return 1
    if env == "concrete_distinct" and soc == "concrete_distinct":
        return 3
    return 2


def score_connections(r: dict) -> int:
    tags = [p["tag"] for p in r["phases"]]
    n = sum(t != "empty" for t in tags)
    visible = sum(t in ("visible_local", "visible_reaches") for t in tags)
    reaches = any(t == "visible_reaches" for t in tags)
    if visible == 0:
        return 1 if "implied" in tags else 0
    if visible * 2 > n and reaches:
        return 3
    return 2


def _row_score(row: dict) -> int:
    if not row["order_matters"]:
        return 0
    if not row["grows"] or not (row.get("growing_dimension") or "").strip():
        return 1
    if row["unbroken_chain"] and row["reaches_beyond_actor"]:
        return 3
    return 2


def score_change_over_time(r: dict) -> int:
    return max((_row_score(row) for row in r["rows"]), default=0)


def score_trade_offs(r: dict) -> int:
    valid = [c for c in r["candidates"]
             if c["new_cost_of_solution"] and not c["wish_not_cost"]]
    if not valid:
        return 0
    named = [c for c in valid if (c["affected_party"] or "").strip()]
    if any(c["shared_mechanism"] and c["gain_cell"] for c in named):
        return 3
    if named:
        return 2
    return 1


SCORERS = {
    "coverage": score_coverage,
    "connections": score_connections,
    "change_over_time": score_change_over_time,
    "trade_offs": score_trade_offs,
}
CRITERIA = list(SCORERS)


# v0 "guide" mode: the model reads the guide as written and returns the score directly.
DIRECT_SCHEMA = _obj({"reason": {"type": "string"}, "evidence": EVIDENCE,
                      "score": {"type": "integer", "enum": [0, 1, 2, 3]}, **FLAGS})


# ---- variant "evidence" for Change over time (v4): every yes must point to a quoted cell ----
_CELL = __import__("re").compile(r"\b([A-Z]{1,2}\d{1,3})\b")

SCHEMA_VARIANTS = {
    ("change_over_time", "evidence"): _obj({
        "rows": {"type": "array", "minItems": 1, "maxItems": 3, "items": _obj({
            "row": {"type": "string"},
            "reason": {"type": "string"},
            "order_matters": {"type": "boolean"},
            "growing_dimension": {"type": "string"},
            "first_cell": _nullable("string"),
            "last_cell": _nullable("string"),
            "each_phase_new_benefit": {"type": "boolean"},
            "grows": {"type": "boolean"},
            "chain_break": {"type": "string"},
            "unbroken_chain": {"type": "boolean"},
            "reach_cell": _nullable("string"),
            "reaches_beyond_actor": {"type": "boolean"}})},
        **FLAGS}),
}


def _cell(value, valid):
    found = _CELL.findall(str(value or ""))
    if not found:
        return None
    return found[0] if valid is None or found[0] in valid else None


def _row_score_evidence(row: dict, valid) -> int:
    if not row.get("order_matters"):
        return 0
    first, last = _cell(row.get("first_cell"), valid), _cell(row.get("last_cell"), valid)
    grows = (row.get("grows") and (row.get("growing_dimension") or "").strip() and first and last
             and first != last and not row.get("each_phase_new_benefit"))
    if not grows:
        return 1
    if (row.get("unbroken_chain") and not (row.get("chain_break") or "").strip()
            and row.get("reaches_beyond_actor") and _cell(row.get("reach_cell"), valid)):
        return 3
    return 2


def _score_cot_evidence(r: dict, valid=None) -> int:
    rows = r.get("rows", [])[:3]
    if not rows:
        raise ValueError("no rows assessed")     # counts as a failed call and is retried, never as a 0
    return max(_row_score_evidence(row, valid) for row in rows)


VARIANT_SCORERS = {("change_over_time", "evidence"): _score_cot_evidence}

# ---- variant "pattern" for Change over time (v5): one choice between four patterns per row ----
COT_PATTERNS = ["shuffled", "steps", "grows_local", "grows_reaches"]
SCHEMA_VARIANTS[("change_over_time", "pattern")] = _obj({
    "rows": {"type": "array", "minItems": 1, "maxItems": 3, "items": _obj({
        "row": {"type": "string"},
        "reason": {"type": "string"},
        "growing_dimension": {"type": "string"},
        "first_cell": _nullable("string"),
        "last_cell": _nullable("string"),
        "reach_cell": _nullable("string"),
        "pattern": {"type": "string", "enum": COT_PATTERNS}})},
    **FLAGS})


def _row_score_pattern(row: dict, valid) -> int:
    pattern = row.get("pattern")
    if pattern == "shuffled":
        return 0
    if pattern not in ("grows_local", "grows_reaches"):
        return 1
    first, last = _cell(row.get("first_cell"), valid), _cell(row.get("last_cell"), valid)
    if not ((row.get("growing_dimension") or "").strip() and first and last and first != last):
        return 1
    if pattern == "grows_reaches" and _cell(row.get("reach_cell"), valid):
        return 3
    return 2


def _score_cot_pattern(r: dict, valid=None) -> int:
    rows = r.get("rows", [])[:3]
    if not rows:
        raise ValueError("no rows assessed")
    return max(_row_score_pattern(row, valid) for row in rows)


VARIANT_SCORERS[("change_over_time", "pattern")] = _score_cot_pattern


def schema_for(criterion: str, mode: str, variant: str | None = None) -> dict:
    if mode == "direct":
        return DIRECT_SCHEMA
    return SCHEMA_VARIANTS.get((criterion, variant), SCHEMAS[criterion])


def score_for(criterion: str, mode: str, result: dict, variant: str | None = None, valid=None) -> int:
    if mode == "direct":
        return int(result["score"])
    if (criterion, variant) in VARIANT_SCORERS:
        return VARIANT_SCORERS[(criterion, variant)](result, valid)
    return SCORERS[criterion](result)


# =====================================================================================
# v6: all four criteria rebuilt from the final scoring guide (30 Sep 2026).
# =====================================================================================
_re = __import__("re")

QUOTE = _obj({"cell": {"type": "string"}, "quote": {"type": "string"}})
QUOTES = {"type": "array", "items": QUOTE}
_STR, _BOOL = {"type": "string"}, {"type": "boolean"}

_ARROWS = _re.compile(r"(-{1,2}>|=>|⇒|→|➔|➜)")
_WORD = _re.compile(r"[a-z0-9äöüß]{3,}")
_PUNCT = " .,;:\"'()"


def _norm(s) -> str:
    s = str(s or "").lower().replace("_x000b_", " ")
    s = _ARROWS.sub(" -> ", s)
    s = s.translate(str.maketrans({"“": '"', "”": '"', "„": '"', "‘": "'", "’": "'",
                                   "–": "-", "—": "-", "\xa0": " "}))
    return _re.sub(r"\s+", " ", s).strip(_PUNCT)


def quote_ok(quote, cell_text) -> bool:
    q, t = _norm(quote), _norm(cell_text)
    if len(q) < 3:
        return False
    pieces = [p.strip(_PUNCT) for p in _re.split(r"\.\.\.|…", q) if p.strip(_PUNCT)]
    if pieces and all(p in t for p in pieces):
        return True
    words = _WORD.findall(q)
    have = set(_WORD.findall(t))
    return bool(words) and sum(w in have for w in words) / len(words) >= 0.8


def _ev(item, cells):
    if not isinstance(item, dict):
        return None
    coord = _cell(item.get("cell"), None)
    if not coord:
        return None
    if cells is None:
        return coord
    if coord not in cells:
        return None
    if isinstance(cells, dict) and (not _content(coord, cells) or not quote_ok(item.get("quote"), cells[coord])):
        return None                       # labels, group names, the phases row and the user group table are no evidence
    return coord


def _label(coord, cells) -> str:
    return cells.get(coord, "").split(":", 1)[0].lower() if isinstance(cells, dict) else ""


def _col(coord) -> int:
    n = 0
    for ch in _re.match(r"[A-Z]+", coord).group(0):
        n = n * 26 + ord(ch) - 64
    return n


def _rownum(coord) -> int:
    return int(_re.search(r"\d+", coord).group(0))


# ---- Coverage v6 ---------------------------------------------------------------------
COV_ROW_V6 = _obj({
    "reason": _STR,
    "explains_how": QUOTES,
    "new_points": {"type": "array", "items": _obj({"point": _STR, "cell": _STR, "quote": _STR})},
})
SCHEMA_VARIANTS[("coverage", "v6")] = _obj({"environmental": COV_ROW_V6, "social": COV_ROW_V6, **FLAGS})
_ROW_WORDS = {"environmental": ("environment",), "social": ("social", "societ")}


def _content(coord, cells) -> bool:
    if not isinstance(cells, dict):
        return True
    group_cols = {_re.match(r"[A-Z]+", k).group(0) for k, v in cells.items()
                  if v.lower().startswith("phases:") and "group" in v.lower()}
    col = _re.match(r"[A-Z]+", coord).group(0)
    lab = _label(coord, cells)
    return col != "A" and col not in group_cols and lab != "phases" and not lab.startswith("background")


def _in_row(coord, cells, key) -> bool:
    return not isinstance(cells, dict) or (any(w in _label(coord, cells) for w in _ROW_WORDS[key])
                                           and _content(coord, cells))


def coverage_row_tag(row: dict, cells, key: str) -> str:
    how = {c for c in (_ev(i, cells) for i in row.get("explains_how", [])) if c and _in_row(c, cells, key)}
    if isinstance(cells, dict):
        row_cells = {c for c in cells if _in_row(c, cells, key)}
        if not row_cells:
            return "absent"
        if not how or len(how) * 2 < len(row_cells):       # at least half of the row must explain how
            return "generic"
    elif not how:
        return "generic"
    points = {_norm(p.get("point"))[:80] for p in row.get("new_points", [])
              if (p.get("point") or "").strip() and (c := _ev(p, cells)) and _in_row(c, cells, key)}
    return "concrete_new" if len(points) >= 2 else "concrete_repeated"


def _score_coverage_v6(r: dict, cells=None) -> int:
    env = coverage_row_tag(r["environmental"], cells, "environmental")
    soc = coverage_row_tag(r["social"], cells, "social")
    if env == "absent" and soc == "absent":
        return 0
    if "absent" in (env, soc) or (env == "generic" and soc == "generic"):
        return 1
    if env == "concrete_new" and soc == "concrete_new":
        return 3
    return 2


VARIANT_SCORERS[("coverage", "v6")] = _score_coverage_v6


# ---- Connections v6 ------------------------------------------------------------------
SCHEMA_VARIANTS[("connections", "v6")] = _obj({
    "phases": {"type": "array", "items": _obj({
        "phase": _STR, "column": _STR, "reason": _STR,
        "linked": _BOOL, "cause": QUOTE, "effect": QUOTE, "because": _STR, "visible": _BOOL,
        "ripples": _BOOL, "ripple": QUOTE, "who_outside": _STR})},
    **FLAGS})


def connections_phase_tag(p: dict, cells) -> str:
    col = _re.sub(r"[^A-Z]", "", str(p.get("column", "")).upper())
    if not p.get("linked"):
        return "independent"
    in_col = lambda c: bool(c) and (not col or _re.match(r"[A-Z]+", c).group(0) == col)
    x, y = _ev(p.get("cause"), cells), _ev(p.get("effect"), cells)
    if not (p.get("visible") and in_col(x) and in_col(y) and x != y and (p.get("because") or "").strip()):
        return "implied"
    rp = _ev(p.get("ripple"), cells)
    who = (p.get("who_outside") or "").strip()
    if p.get("ripples") and in_col(rp) and who and (not isinstance(cells, dict) or _named_in(who, cells[rp])):
        return "visible_ripples"
    return "visible_inside"


_GENERIC = {"the", "and", "with", "from", "that", "this", "their", "they", "them", "user", "users", "people",
            "more", "less", "into", "through", "other", "outside", "product", "app"}


# Words that name a resource, not someone or something that is affected ("energy consumption", "server load").
_RESOURCE = {"energy", "consumption", "power", "electricity", "battery", "batteries", "server", "servers", "data",
             "cloud", "carbon", "footprint", "emission", "emissions", "co2", "paper", "printing", "printed", "print",
             "resource", "resources", "storage", "environment", "environmental", "planet", "climate", "usage", "use",
             "impact", "waste", "fuel", "load", "cost", "costs"}
_base = lambda w: w[:-1] if w.endswith("s") and len(w) > 4 else w


def _named_in(who: str, cell_text: str) -> bool:
    words = {_base(w) for w in _WORD.findall(_norm(who))
             if len(w) >= 4 and w not in _GENERIC and w not in _RESOURCE}
    return bool(words & {_base(w) for w in _WORD.findall(_norm(cell_text))})


def _names_someone(who: str) -> bool:
    return any(w not in _RESOURCE and w not in {"the", "and", "for", "with", "who", "only", "a"}
               for w in _WORD.findall(_norm(who)))


def _score_connections_v6(r: dict, cells=None) -> int:
    tags = {}
    for p in r.get("phases", []):
        key = _re.sub(r"[^A-Z]", "", str(p.get("column", "")).upper()) or p.get("phase")
        tags.setdefault(key, connections_phase_tag(p, cells))       # first entry per phase counts
    if isinstance(cells, dict):      # N comes from the map itself, so skipping phases cannot shrink it
        n = len({_re.match(r"[A-Z]+", c).group(0) for c in cells if not _label(c, cells).startswith("background")})
    else:
        n = len(tags)
    visible = sum(t.startswith("visible") for t in tags.values())
    if all(t == "independent" for t in tags.values()):
        return 0
    if visible * 2 < n:
        return 1
    return 3 if "visible_ripples" in tags.values() else 2


VARIANT_SCORERS[("connections", "v6")] = _score_connections_v6


# ---- Change over time v6 -------------------------------------------------------------
COT_LEVELS = ["person_or_item", "group", "organisation", "society"]
SCHEMA_VARIANTS[("change_over_time", "v6")] = _obj({
    "rows": {"type": "array", "minItems": 1, "maxItems": 3, "items": _obj({
        "row": _STR, "reason": _STR,
        "pattern": {"type": "string", "enum": ["shuffled", "list", "grows"]},
        "growing_thing": _STR, "starts": QUOTE, "biggest": QUOTE,
        "follows": _BOOL, "break_at": _STR,
        "first_affected": {"type": "string", "enum": COT_LEVELS}, "first_cell": QUOTE,
        "last_affected": {"type": "string", "enum": COT_LEVELS}, "last_cell": QUOTE})},
    **FLAGS})


def cot_row_score(row: dict, cells) -> int:
    if "thread" in row:
        return _cot_thread_score(row, cells)
    if row.get("pattern") == "shuffled":
        return 0
    if row.get("pattern") != "grows":
        return 1
    a, b = _ev(row.get("starts"), cells), _ev(row.get("biggest"), cells)
    if not ((row.get("growing_thing") or "").strip() and a and b and a != b
            and _rownum(a) == _rownum(b) and _col(a) < _col(b)):
        return 1
    if any(w in _label(a, cells) for w in ("action", "core activ")):    # User Actions don't count
        return 1
    f, l = _ev(row.get("first_cell"), cells), _ev(row.get("last_cell"), cells)
    lv = lambda x: COT_LEVELS.index(x) if x in COT_LEVELS else 0
    climbs = (f and l and _rownum(f) == _rownum(a) == _rownum(l) and _col(f) < _col(l)
              and lv(row.get("last_affected")) > lv(row.get("first_affected")))
    if row.get("follows") and not (row.get("break_at") or "").strip() and climbs:
        return 3
    return 2


def thread_cells(row: dict, cells) -> list:
    out = []
    for i in row.get("thread", []):
        c = _ev(i, cells)
        if c and c not in out:
            out.append(c)
    return out


def _cot_thread_score(row: dict, cells) -> int:
    t = thread_cells(row, cells)
    if not (len(t) >= 3 and row.get("same_thing_bigger") and (row.get("growing_thing") or "").strip()):
        return 1
    cols = [_col(c) for c in t]
    if len({_rownum(c) for c in t}) != 1 or cols != sorted(cols) or len(set(cols)) < 3:
        return 1
    if any(w in _label(t[0], cells) for w in ("action", "core activ")):     # User Actions don't count
        return 1
    lv = lambda x: COT_LEVELS.index(x) if x in COT_LEVELS else 0
    if row.get("follows") and not (row.get("break_at") or "").strip() \
            and lv(row.get("last_affected")) > lv(row.get("first_affected")):
        return 3
    return 2


def _is_gains(row: dict, cells) -> bool:
    if "thread" in row:
        t = thread_cells(row, cells)
        return "gain" in (_label(t[0], cells) if t else str(row.get("row", "")).lower())
    a = _ev(row.get("starts"), cells)
    return "gain" in (_label(a, cells) if a else str(row.get("row", "")).lower())


def _score_cot_v6(r: dict, cells=None) -> int:
    rows = r.get("rows", [])[:3]
    if not rows:
        raise ValueError("no rows assessed")      # retried as a failed call, never scored 0
    scored = [(cot_row_score(x, cells), _is_gains(x, cells)) for x in rows]
    growing_gains = [s for s, g in scored if g and s >= 2]
    return max(growing_gains) if growing_gains else max(s for s, _ in scored)   # a growing Gains row decides


VARIANT_SCORERS[("change_over_time", "v6")] = _score_cot_v6


# ---- Trade-offs v6 -------------------------------------------------------------------
SCHEMA_VARIANTS[("trade_offs", "v6")] = _obj({
    "candidates": {"type": "array", "maxItems": 5, "items": _obj({
        "cost": QUOTE, "reason": _STR, "exists_without_product": _BOOL,
        "both_sides": _BOOL, "gain": QUOTE, "who_pays": _STR, "only_a_resource": _BOOL})},
    **FLAGS})


def trade_off_tag(c: dict, cells) -> str:
    cost = _ev(c.get("cost"), cells)
    old_problem = (c.get("exists_without_product") if "exists_without_product" in c
                   else not c.get("caused_by_product", False))            # v7 asks the question the other way round
    if not cost or old_problem:
        return "not_a_cost"
    gain = _ev(c.get("gain"), cells)
    if (c.get("both_sides") and gain == cost
            and _norm((c.get("gain") or {}).get("quote")) != _norm((c.get("cost") or {}).get("quote"))):
        return "both_sides"                        # both sides in the same cell, as the guide requires
    if _names_someone(c.get("who_pays") or ""):           # decided from the words, not from the model's flag
        return "named"
    return "unnamed"


def _score_trade_offs_v6(r: dict, cells=None) -> int:
    rank = {"not_a_cost": 0, "unnamed": 1, "named": 2, "both_sides": 3}
    return max((rank[trade_off_tag(c, cells)] for c in r.get("candidates", [])), default=0)


VARIANT_SCORERS[("trade_offs", "v6")] = _score_trade_offs_v6

V6_TAGGERS = {"connections": connections_phase_tag, "change_over_time": cot_row_score,
              "trade_offs": trade_off_tag}


# ---- v7: Change over time evidence first, Trade-offs asked the other way round (30 Sep 2026) ----
SCHEMA_VARIANTS[("change_over_time", "v7")] = _obj({
    "rows": {"type": "array", "minItems": 1, "maxItems": 3, "items": _obj({
        "row": _STR, "thread": QUOTES, "growing_thing": _STR, "same_thing_bigger": _BOOL, "reason": _STR,
        "follows": _BOOL, "break_at": _STR,
        "first_affected": {"type": "string", "enum": COT_LEVELS},
        "last_affected": {"type": "string", "enum": COT_LEVELS}})},
    **FLAGS})
VARIANT_SCORERS[("change_over_time", "v7")] = _score_cot_v6          # cot_row_score recognises v7 rows

SCHEMA_VARIANTS[("trade_offs", "v7")] = _obj({
    "candidates": {"type": "array", "maxItems": 5, "items": _obj({
        "cost": QUOTE, "reason": _STR, "caused_by_product": _BOOL,
        "both_sides": _BOOL, "gain": QUOTE, "who_pays": _STR})},
    **FLAGS})
VARIANT_SCORERS[("trade_offs", "v7")] = _score_trade_offs_v6        # trade_off_tag recognises v7 candidates
