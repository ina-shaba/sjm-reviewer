import os
import sys
import tempfile
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import bridge
import openai

failures = []


def check(ok, message):
    if not ok:
        failures.append(message)
        print("  FAIL", message)


class Refused(openai.APIStatusError):
    def __init__(self, status):
        Exception.__init__(self, f"Error code: {status}")
        self.status_code = status


class Unreachable(openai.APIConnectionError):
    def __init__(self):
        Exception.__init__(self, "Connection error.")


class Server:
    def __init__(self, *errors):
        self.errors, self.requests = list(errors), []
        self.chat = SimpleNamespace(completions=SimpleNamespace(create=self.create))

    def create(self, **request):
        self.requests.append(request)
        if self.errors:
            raise self.errors.pop(0)
        return "answer"


REQUEST = {"model": "m", "messages": [{"role": "user", "content": "the map"}], "temperature": 0.7}


def send(*errors):
    server = Server(*errors)
    client, waits = bridge.RetryingClient(server), []
    client.sleep = waits.append
    try:
        result = client.chat.completions.create(**REQUEST)
    except Exception as e:
        result = e
    return result, server.requests, waits


result, requests, waits = send(Refused(429), Refused(429))
check(result == "answer" and requests == [REQUEST] * 3 and len(waits) == 2 and all(20 <= w <= 40 for w in waits),
      f"refused twice: the same request again after 20 to 40 s, then the answer ({len(requests)} requests, {waits})")
result, requests, waits = send(*[Refused(429)] * 10)
check(isinstance(result, Refused) and len(requests) == 10 and len(waits) == 9,
      f"refused ten times: it gives up after ten requests ({len(requests)} requests)")
result, requests, waits = send(Unreachable(), Refused(502))
check(result == "answer" and len(requests) == 3 and waits == [2, 4],
      f"a broken connection, then a server error: sent again after 2 and 4 s ({waits})")
result, requests, waits = send(Refused(500), Refused(500), Refused(500))
check(isinstance(result, Refused) and len(requests) == 3, "three server errors in a row: it gives up")
result, requests, waits = send(Refused(400))
check(isinstance(result, Refused) and len(requests) == 1 and not waits, "a wrong request: no second try")

SETTINGS = {"model": "m", "prompts": "v8", "temperature": 0.7, "extra": {}}
calls = []


def call(refuse_at=None):
    calls.append(1)
    if len(calls) == refuse_at:
        raise Refused(429)
    return {"answer": len(calls)}


with tempfile.TemporaryDirectory() as tmp:
    keep = Path(tmp) / "v1.runs" / "coverage"
    try:
        bridge.finished_runs(lambda: call(refuse_at=3), 3, keep, SETTINGS)
        check(False, "a refused third call stops the check")
    except Refused:
        kept = sorted(p.name for p in keep.glob("*"))
        check(kept == ["run-1.json", "run-2.json"], f"a check stopped at its third call keeps the first two ({kept})")
    calls.clear()
    answers = bridge.finished_runs(call, 3, keep, SETTINGS)
    check(len(calls) == 1 and answers == [{"answer": 1}, {"answer": 2}, {"answer": 1}],
          f"run again, it sends only the missing call ({len(calls)} sent)")
    calls.clear()
    check(bridge.finished_runs(call, 3, keep, SETTINGS) == answers and not calls,
          "with every call kept, nothing is sent")
    calls.clear()
    bridge.finished_runs(call, 3, keep, {**SETTINGS, "model": "another"})
    check(len(calls) == 3, f"kept calls of another model do not count ({len(calls)} sent)")
    (keep / "run-2.json").write_text("{half", encoding="utf-8")
    calls.clear()
    bridge.finished_runs(call, 3, keep, {**SETTINGS, "model": "another"})
    check(len(calls) == 1, f"a damaged kept call is sent again ({len(calls)} sent)")
    calls.clear()
    bridge.finished_runs(call, 2, None, SETTINGS)
    check(len(calls) == 2, "without a folder, every call is sent")


class Rejected(openai.AuthenticationError):
    def __init__(self):
        Exception.__init__(self, "Error code: 401")
        self.status_code = 401


class Models:
    def __init__(self, ids=(), error=None):
        self.ids, self.error = list(ids), error
        self.models = SimpleNamespace(list=self.list)

    def with_options(self, **options):
        return self

    def list(self):
        if self.error:
            raise self.error
        return SimpleNamespace(data=[SimpleNamespace(id=i) for i in self.ids])


def offer(server, base_url, model):
    bridge.make_client = lambda timeout=900: server
    os.environ["LLM_BASE_URL"], os.environ["LLM_MODEL"] = base_url, model
    return bridge.check_model()


LOGOS = "https://logos.aet.cit.tum.de/v1"
answer = offer(Models(["openai/gpt-oss-120b", "a-model"]), LOGOS, "openai/gpt-oss-120b")
check(answer["ok"] and answer["models"] == ["a-model", "openai/gpt-oss-120b"]
      and answer["server"] == "logos.aet.cit.tum.de",
      f"a server that offers the model: connected, with its models in order ({answer})")
answer = offer(Models(["a-model"]), LOGOS, "openai/gpt-oss-120b")
check(answer["problem"] == "model" and answer["models"] == ["a-model"]
      and answer["message"] == "logos.aet.cit.tum.de does not offer openai/gpt-oss-120b.",
      f"a model the server does not offer: the problem, and what it offers instead ({answer})")
answer = offer(Models(["a-model"]), LOGOS, "")
check(answer["ok"] and answer["models"] == ["a-model"], f"no model yet: whether it answers and what it offers ({answer})")
answer = offer(Models(error=Rejected()), LOGOS, "")
check(answer["problem"] == "key" and answer["message"] == "logos.aet.cit.tum.de did not accept the key.",
      f"a key the server refuses ({answer})")
for base_url, hint in [(LOGOS, "TUM VPN"), ("http://host.docker.internal:1234/v1", "LM Studio"),
                       ("https://models.example.org/v1", "Check the address.")]:
    answer = offer(Models(error=Unreachable()), base_url, "m")
    check(answer["problem"] == "connection" and hint in answer["message"],
          f"{base_url} cannot be reached: the hint fits the server ({answer['message']})")

print("all checks passed" if not failures else f"{len(failures)} checks failed")
sys.exit(1 if failures else 0)
