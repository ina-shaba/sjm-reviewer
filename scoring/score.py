import argparse
import csv
import threading
from concurrent.futures import ThreadPoolExecutor, as_completed
import json
import os
import platform
import re
import shutil
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

from openai import OpenAI

from criteria import CRITERIA, schema_for, score_for
from sjm import cells_from_text, find_maps, map_name, map_to_text, map_to_text_by_phase, normalise

HERE = Path(__file__).parent
DEFAULT_PROMPTS = HERE / "prompts" / "v3"
FIELDS = ["map", "criterion", "repeat", "score", "undecided", "what_it_turns_on",
          "seconds", "prompt_tokens", "completion_tokens"]


def now():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def prompt_meta(prompts_dir: Path) -> dict:
    meta = Path(prompts_dir) / "version.json"
    return json.loads(meta.read_text()) if meta.exists() else {}


def prompt_mode(prompts_dir: Path) -> str:
    return prompt_meta(prompts_dir).get("mode", "tags")


VIEWS = {"rows": map_to_text, "by_phase": map_to_text_by_phase}
CELL_TAG = re.compile(r"\[([A-Z]{1,2}\d{1,3})\]")


def load_prompt(criterion: str, prompts_dir: Path = DEFAULT_PROMPTS) -> str:
    prompts_dir = Path(prompts_dir)
    return (prompts_dir / "preamble.md").read_text() + "\n\n" + (prompts_dir / f"{criterion}.md").read_text()


class ModelOutputError(Exception):
    def __init__(self, message, raw_text):
        super().__init__(message)
        self.raw_text = raw_text


def extract_json(text: str) -> dict:
    text = re.sub(r"<think>.*?</think>", "", text or "", flags=re.S).strip()
    text = re.sub(r"^```(?:json)?|```$", "", text.strip(), flags=re.M).strip()
    try:
        return json.loads(text)
    except Exception:
        pass
    decoder, found = json.JSONDecoder(), None
    for i, ch in enumerate(text):
        if ch == "{":
            try:
                obj, _ = decoder.raw_decode(text[i:])
                if isinstance(obj, dict):
                    found = obj
            except ValueError:
                continue
    if found is None:
        raise ValueError("no complete JSON object in the answer")
    return found


def salvage(text: str, schema: dict) -> dict:
    text = re.sub(r"<think>.*?</think>", "", text or "", flags=re.S)
    props, dec, out = schema.get("properties", {}), json.JSONDecoder(), {}
    for key in schema.get("required", []):
        spec = props.get(key, {})
        want = {"object": dict, "array": list, "string": str, "boolean": bool}.get(spec.get("type"))
        for m in re.finditer(r'"%s"\s*:\s*' % re.escape(key), text):
            try:
                val, _ = dec.raw_decode(text[m.end():])
            except ValueError:
                continue
            if want is None or isinstance(val, want):
                out[key] = val
                break
        if key not in out and spec.get("type") == "array" and spec.get("items", {}).get("type") == "object":
            need, items, i = set(spec["items"].get("required", [])), [], 0
            while (j := text.find("{", i)) >= 0:
                try:
                    obj, end = dec.raw_decode(text[j:])
                except ValueError:
                    i = j + 1
                    continue
                if isinstance(obj, dict) and need <= set(obj):
                    items.append(obj)
                    i = j + end
                else:
                    i = j + 1
            if items:
                out[key] = items[: spec.get("maxItems", len(items))]
    return out


def _read(resp):
    msg = resp.choices[0].message
    content = msg.content or ""
    thinking = getattr(msg, "reasoning_content", None) or getattr(msg, "reasoning", None) or ""
    u = getattr(resp, "usage", None)
    usage = {"prompt_tokens": getattr(u, "prompt_tokens", None),
             "completion_tokens": getattr(u, "completion_tokens", None)} if u else {}
    return content, str(thinking), usage


def _complete(parsed, schema) -> bool:
    if isinstance(parsed, dict):             # the two flags are optional extras: fill them instead of retrying
        props = schema.get("properties", {})
        if "undecided" in props:
            parsed.setdefault("undecided", False)
        if "what_it_turns_on" in props:
            parsed.setdefault("what_it_turns_on", "")
    return isinstance(parsed, dict) and all(k in parsed for k in schema.get("required", []))


_ALNUM = re.compile(r"[A-Za-zÀ-ÿ0-9]")


def degenerate(obj) -> bool:
    strings = []
    def walk(x):
        if isinstance(x, dict):
            for v in x.values():
                walk(v)
        elif isinstance(x, list):
            for v in x:
                walk(v)
        elif isinstance(x, str):
            strings.append(x)
    walk(obj)
    for t in strings:
        t = t.strip()
        if len(t) >= 6 and len(_ALNUM.findall(t)) / len(t) < 0.5:
            return True
    return False


def call_model(client, model, system, user, schema, temperature, extra):
    messages = [{"role": "system", "content": system},
                {"role": "user", "content": user + "\n\nAnswer with one JSON object that matches this schema:\n"
                 + json.dumps(schema)}]
    base = dict(model=model, temperature=temperature, extra_body=extra or None)
    attempts, errors = [], []

    def usable(content):
        try:
            parsed = extract_json(content)
        except ValueError:
            parsed = {}
        if not _complete(parsed, schema):                    # broken structure: rescue the complete parts
            parsed = {**salvage(content, schema), **{k: v for k, v in parsed.items() if k in schema.get("required", [])}}
        if not _complete(parsed, schema):
            raise ValueError("the answer is missing required fields")
        if degenerate(parsed):
            raise ValueError("the answer contains garbled text")
        return parsed

    for attempt in ("free", "free_again"):
        msgs = messages if attempt == "free" else messages + [
            {"role": "assistant", "content": attempts[-1][:4000]},
            {"role": "user", "content": f"That answer could not be used ({errors[-1]}). "
                                        "Reply again with only the complete JSON object, no other text."}]
        content, thinking, usage = _read(client.chat.completions.create(**base, messages=msgs))
        attempts.append(content)
        try:
            parsed = usable(content)
        except ValueError as e:
            errors.append(str(e))
            continue
        info = {**usage, "output_mode": attempt, "thinking": thinking[:6000]}
        if errors:
            info["first_error"] = errors[0]
        return parsed, content, info

    try:
        resp = client.chat.completions.create(**base, messages=messages, response_format={
            "type": "json_schema", "json_schema": {"name": "assessment", "strict": True, "schema": schema}})
    except Exception as e:
        raise ModelOutputError(f"no usable answer ({'; '.join(errors)}), and the enforced format was rejected: {e}",
                               "\n--- retry ---\n".join(attempts))
    content, thinking, usage = _read(resp)
    attempts.append(content)
    try:
        parsed = usable(content)
    except ValueError as e:
        raise ModelOutputError(f"no usable answer after three attempts ({'; '.join(errors)}; forced: {e})",
                               "\n--- retry ---\n".join(attempts))
    return parsed, content, {**usage, "output_mode": "enforced_retry", "thinking": thinking[:6000],
                             "first_error": errors[0]}


def select_maps(args) -> list[Path]:
    if args.maps:
        return args.maps
    files, duplicates = find_maps(args.maps_dir)
    if duplicates:
        sys.exit("Two files for the same map: " + "; ".join(f"{a} and {b}" for a, b in duplicates))
    with (HERE / "cohorts.csv").open() as f:
        wanted = [r["map"] for r in csv.DictReader(f) if args.set in ("all", r["set"])]
    missing = [m for m in wanted if normalise(m) not in files]
    if missing:
        sys.exit(f"Missing map files in {args.maps_dir}: {', '.join(missing)}")
    return [files[normalise(m)] for m in wanted]


def append_row(path: Path, fields: list, row: dict):
    new = not path.exists()
    with path.open("a", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        if new:
            w.writeheader()
        w.writerow(row)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("maps", nargs="*", type=Path, help="map files (or use --maps-dir with --set)")
    ap.add_argument("--maps-dir", type=Path, default=HERE / "maps")
    ap.add_argument("--set", choices=["dev", "holdout", "all"], default="dev")
    ap.add_argument("--prompts", type=Path, required=True, help="e.g. prompts/v0")
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--repeats", type=int, default=3)
    ap.add_argument("--temperature", type=float, default=0.7)
    ap.add_argument("--criteria", nargs="+", default=CRITERIA, choices=CRITERIA)
    ap.add_argument("--parallel", type=int, default=1,
                    help="requests sent at the same time; match the server's PARALLEL setting (LM Studio: 4)")
    args = ap.parse_args()

    maps = select_maps(args)
    meta = prompt_meta(args.prompts)
    mode = meta.get("mode", "tags")
    views, variants = meta.get("views", {}), meta.get("schema_variants", {})
    base_url = os.environ.get("LLM_BASE_URL", "http://localhost:1234/v1")
    model = os.environ["LLM_MODEL"]
    extra = {"reasoning_effort": os.environ["REASONING_EFFORT"]} if os.environ.get("REASONING_EFFORT") else {}
    client = OpenAI(base_url=base_url, api_key=os.environ.get("LLM_API_KEY", "local"), timeout=900)

    out = args.out
    (out / "raw").mkdir(parents=True, exist_ok=True)
    shutil.copytree(args.prompts, out / "prompts_used", dirs_exist_ok=True)
    config_path = out / "run_config.json"
    config = json.loads(config_path.read_text()) if config_path.exists() else {"started": now()}
    config.update({"model": model, "base_url": base_url, "prompts": str(args.prompts), "mode": mode,
                   "views": views, "schema_variants": variants, "parallel": args.parallel,
                   "set": args.set, "maps": [m.stem for m in maps], "temperature": args.temperature,
                   "repeats": args.repeats, "criteria": args.criteria, "extra": extra,
                   "machine": f"{platform.system()} {platform.machine()}",
                   "context_length": os.environ.get("CONTEXT_LENGTH", "set this in env.sh"),
                   "quantization": os.environ.get("QUANTIZATION", "set this in env.sh")})
    config_path.write_text(json.dumps(config, indent=2))

    results_path = out / "results.csv"
    done = set()
    if results_path.exists():
        with results_path.open() as f:
            done = {(r["map"], r["criterion"], r["repeat"]) for r in csv.DictReader(f)}
    total = len(maps) * len(args.criteria) * args.repeats
    print(f"{len(maps)} maps x {len(args.criteria)} criteria x {args.repeats} repeats = {total} calls, "
          f"{len(done)} already done, mode={mode}, parallel={args.parallel}")

    jobs = []
    for path in maps:
        name = map_name(path)
        texts = {}
        for criterion in args.criteria:
            view = views.get(criterion, "rows")
            if view not in texts:
                texts[view] = VIEWS[view](path)
            for rep in range(1, args.repeats + 1):
                if (name, criterion, str(rep)) not in done:
                    jobs.append((name, criterion, rep, texts[view]))

    lock = threading.Lock()
    failures = 0

    def run_one(job):
        name, criterion, rep, text = job
        system = load_prompt(criterion, args.prompts)
        variant = variants.get(criterion)
        schema = schema_for(criterion, mode, variant)
        valid = cells_from_text(text)     # {cell: text}: lets v6 check that quotes come from the cited cell
        t0, raw_text = time.time(), None
        try:
            result, raw_text, usage = call_model(client, model, system, "MAP TO ASSESS:\n" + text,
                                                 schema, args.temperature, extra)
            score = score_for(criterion, mode, result, variant, valid)
        except Exception as e:
            return job, None, None, getattr(e, "raw_text", raw_text), f"{e.__class__.__name__}: {e}", 0
        return job, result, score, raw_text, usage, round(time.time() - t0, 1)

    with ThreadPoolExecutor(max_workers=max(1, args.parallel)) as pool:
        for fut in as_completed([pool.submit(run_one, j) for j in jobs]):
            (name, criterion, rep, _), result, score, raw_text, info, secs = fut.result()
            with lock:
                if result is None:
                    failures += 1
                    append_row(out / "errors.csv", ["time", "map", "criterion", "repeat", "error", "raw_text"],
                               {"time": now(), "map": name, "criterion": criterion, "repeat": rep,
                                "error": info, "raw_text": (raw_text or "")[:4000]})
                    print(f"FAILED {name} {criterion} #{rep}: {info}", file=sys.stderr)
                    continue
                (out / "raw" / f"{name}__{criterion}__{rep}.json").write_text(json.dumps(
                    {"parsed": result, "score": score, "raw_text": raw_text, "usage": info,
                     "seconds": secs, "time": now()}, indent=2, ensure_ascii=False))
                append_row(results_path, FIELDS, {
                    "map": name, "criterion": criterion, "repeat": rep, "score": score,
                    "undecided": str(result.get("undecided", False)).strip().lower() == "true",
                    "what_it_turns_on": result.get("what_it_turns_on", ""), "seconds": secs,
                    "prompt_tokens": info.get("prompt_tokens"), "completion_tokens": info.get("completion_tokens")})
                print(f"{name:22s} {criterion:17s} #{rep}  score={score}  ({secs}s)", flush=True)

    config["finished"] = now()
    config["failures_this_session"] = failures
    config_path.write_text(json.dumps(config, indent=2))
    print(f"Done. {failures} failures." + (" See errors.csv, then rerun to retry them." if failures else ""))


if __name__ == "__main__":
    main()
