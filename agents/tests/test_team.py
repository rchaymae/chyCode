"""Runs the real Strands Swarm and Ollama client against a scripted fake Ollama and a fake chyCode backend."""

from __future__ import annotations

import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any

import pytest

from chycode_agents import app as service
from chycode_agents.app import RunRequest


def serve(handler: type[BaseHTTPRequestHandler]) -> ThreadingHTTPServer:
    server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    return server


def text(content: str) -> list[dict[str, Any]]:
    return [chunk({"role": "assistant", "content": content}, False), chunk({"role": "assistant", "content": ""}, True)]


def tool_call(name: str, arguments: dict[str, Any]) -> list[dict[str, Any]]:
    message = {"role": "assistant", "content": "", "tool_calls": [{"function": {"name": name, "arguments": arguments}}]}
    return [chunk(message, False), chunk({"role": "assistant", "content": ""}, True)]


def chunk(message: dict[str, Any], done: bool) -> dict[str, Any]:
    out: dict[str, Any] = {"model": "test", "created_at": "2026-12-04T10:00:00Z", "message": message, "done": done}
    if done:
        out.update(done_reason="stop", eval_count=3, prompt_eval_count=5, total_duration=1_000_000)
    return out


@pytest.fixture
def ollama():
    turns: list[list[dict[str, Any]]] = []
    requests: list[dict[str, Any]] = []

    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
            if self.path != "/api/chat":
                self.send_response(404)
                self.end_headers()
                return
            requests.append(body)
            lines = turns[min(len(requests) - 1, len(turns) - 1)]
            self.send_response(200)
            self.send_header("Content-Type", "application/x-ndjson")
            self.end_headers()
            for line in lines:
                self.wfile.write((json.dumps(line) + "\n").encode())

        def log_message(self, *args):
            pass

    server = serve(Handler)
    yield f"http://127.0.0.1:{server.server_port}", turns, requests
    server.shutdown()


@pytest.fixture
def backend():
    calls: list[tuple[str, dict[str, Any], str]] = []
    files = {"src/todo.ts": "export class Todo {}\n"}
    specs = [
        {"name": n, "description": f"{n} tool", "inputSchema": {"type": "object", "properties": {
            "path": {"type": "string"}, "content": {"type": "string"}, "name": {"type": "string"},
            "query": {"type": "string"}}}}
        for n in ["read_file", "list_directory", "search", "write_file", "use_skill", "read_skill_file"]
    ]

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self):
            self.reply(200 if self.headers.get("X-Chycode-Team-Token") == "secret" else 403, specs)

        def do_POST(self):
            name = self.path.rsplit("/", 1)[1]
            args = json.loads(self.rfile.read(int(self.headers["Content-Length"])) or b"{}")
            calls.append((name, args, self.headers.get("X-Chycode-Team-Token")))
            if name == "read_file":
                events = [{"type": "tool_call", "id": "j-s1", "tool": "read_file", "summary": f"Read {args['path']}"},
                          {"type": "tool_result", "id": "j-s1", "ok": True, "output": "1 line"}]
                self.reply(200, {"result": files[args["path"]], "events": events})
            elif name == "write_file":
                change = {"id": "j-c1", "path": args["path"], "before": files.get(args["path"], ""),
                          "after": args["content"], "status": "pending"}
                self.reply(200, {"result": "Proposed, not applied yet", "events": [{"type": "change", "change": change}]})
            else:
                self.reply(200, {"result": "ok", "events": []})

        def reply(self, status: int, body: Any) -> None:
            data = json.dumps(body).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def log_message(self, *args):
            pass

    server = serve(Handler)
    yield f"http://127.0.0.1:{server.server_port}/api/projects/demo/agent/tools", calls
    server.shutdown()


async def collect(request: RunRequest) -> list[dict[str, Any]]:
    return [json.loads(line) async for line in service.stream(request)]


def request(ollama_url: str, tools_url: str, message: str) -> RunRequest:
    return RunRequest(projectId="demo", message=message, context="PROJECT CONTEXT", toolsUrl=tools_url,
                      token="secret", model={"provider": "ollama", "model": "test", "baseUrl": ollama_url})


async def test_planner_coder_reviewer_with_backend_tools(ollama, backend):
    ollama_url, turns, requests = ollama
    tools_url, calls = backend
    turns += [
        tool_call("read_file", {"path": "src/todo.ts"}),                                  # planner
        tool_call("handoff_to_agent", {"agent_name": "coder", "message": "1. add done flag"}),
        text("Plan sent."),                     # an agent's turn goes on after its handoff until it stops
        tool_call("write_file", {"path": "src/todo.ts", "content": "export class Todo { done = false; }\n"}),  # coder
        tool_call("handoff_to_agent", {"agent_name": "reviewer", "message": "changed src/todo.ts"}),
        text("Sent for review."),
        tool_call("proposed_changes", {}),                                                # reviewer
        text("Looks good. Accept the change to src/todo.ts."),
    ]

    events = await collect(request(ollama_url, tools_url, "add a done flag"))
    kinds = [e["type"] for e in events]

    assert kinds[-1] == "done" and "error" not in kinds
    summaries = [e["summary"] for e in events if e["type"] == "tool_call"]
    assert summaries == [
        "Planner is working", "Read src/todo.ts", "Planner hands off to Coder",
        "Coder is working", "Coder hands off to Reviewer", "Reviewer is working",
    ]
    change = next(e for e in events if e["type"] == "change")["change"]
    assert change["after"] == "export class Todo { done = false; }\n"
    assert "".join(e["text"] for e in events if e["type"] == "token") == (
        "Planner: Plan sent.\n\nCoder: Sent for review.\n\nReviewer: Looks good. Accept the change to src/todo.ts.")

    assert [c[0] for c in calls] == ["read_file", "write_file"] and all(c[2] == "secret" for c in calls)
    assert "PROJECT CONTEXT" in json.dumps(requests[0]) and "You are the planner" in json.dumps(requests[0])
    assert "1. add done flag" in json.dumps(requests[3])           # the coder gets the plan
    assert "done = false" in json.dumps(requests[7])               # the reviewer saw the proposed content


async def test_a_question_is_answered_by_the_planner_and_remembered(ollama, backend):
    ollama_url, turns, requests = ollama
    tools_url, _ = backend
    turns += [text("It is a Todo class.")]

    events = await collect(request(ollama_url, tools_url, "what is todo.ts?"))
    assert [e["summary"] for e in events if e["type"] == "tool_call"] == ["Planner is working"]

    await collect(request(ollama_url, tools_url, "and main.ts?"))
    assert "what is todo.ts?" in json.dumps(requests[-1]) and "It is a Todo class." in json.dumps(requests[-1])


async def test_unreachable_model_reports_an_error_then_done(backend):
    tools_url, _ = backend
    events = await collect(request("http://127.0.0.1:9", tools_url, "hi"))
    assert events[-1] == {"type": "done"}
    assert any(e["type"] == "error" for e in events)


def test_tools_url_must_be_local():
    service.check_tools_url("http://127.0.0.1:8080/api/projects/demo/agent/tools")
    with pytest.raises(Exception):
        service.check_tools_url("http://example.com/api/projects/demo/agent/tools")
