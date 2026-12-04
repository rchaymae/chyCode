"""The chyCode backend's tools (read_file, write_file, use_skill...), offered to Strands agents.

The backend publishes each tool's name, description and JSON schema, and runs every call itself,
so path checks and "propose, never write" stay in one place. Each call also returns the chat
events it produced (a step, a proposed change), which go straight to the user's stream.
"""

from __future__ import annotations

import json
from typing import Any

import httpx
from strands.tools.tools import PythonAgentTool

from .run import Run

TOKEN_HEADER = "X-Chycode-Team-Token"


class JavaTools:
    def __init__(self, run: Run, tools_url: str, token: str, client: httpx.AsyncClient) -> None:
        self.run = run
        self.tools_url = tools_url.rstrip("/")
        self.headers = {TOKEN_HEADER: token}
        self.client = client
        self.specs: dict[str, dict[str, Any]] = {}

    async def load(self) -> None:
        response = await self.client.get(self.tools_url, headers=self.headers)
        response.raise_for_status()
        self.specs = {spec["name"]: spec for spec in response.json()}

    def tools(self, names: list[str]) -> list[PythonAgentTool]:
        """Fresh tool objects for one agent; unknown names are skipped."""
        return [self._tool(self.specs[n]) for n in names if n in self.specs]

    def _tool(self, spec: dict[str, Any]) -> PythonAgentTool:
        name = spec["name"]

        async def call(tool_use: dict[str, Any], **_: Any) -> dict[str, Any]:
            try:
                response = await self.client.post(
                    f"{self.tools_url}/{name}",
                    headers={**self.headers, "Content-Type": "application/json"},
                    content=json.dumps(tool_use.get("input") or {}),
                )
                response.raise_for_status()
                body = response.json()
            except Exception as error:  # the model gets the error and can try something else
                return _result(tool_use, f"Error: {error}", ok=False)
            for event in body.get("events", []):
                self.run.emit(event)
                if event.get("type") == "change":
                    change = event["change"]
                    self.run.changes[change["path"]] = change["after"]
            return _result(tool_use, body.get("result") or "", ok=True)

        tool_spec = {
            "name": name,
            "description": spec.get("description") or name,
            "inputSchema": {"json": spec.get("inputSchema") or {"type": "object", "properties": {}}},
        }
        return PythonAgentTool(name, tool_spec, call)


def proposed_changes_tool(run: Run) -> PythonAgentTool:
    """Lets the reviewer see what the coder proposed: write_file does not change the files on disk."""

    def call(tool_use: dict[str, Any], **_: Any) -> dict[str, Any]:
        if not run.changes:
            return _result(tool_use, "No changes have been proposed in this run.", ok=True)
        parts = [f"## {path}\n```\n{after}\n```" for path, after in run.changes.items()]
        return _result(tool_use, "Proposed changes (full new content of each file):\n\n" + "\n\n".join(parts), ok=True)

    spec = {
        "name": "proposed_changes",
        "description": "Show the files changed so far in this run, with their full proposed content. "
        "write_file only proposes changes, so read_file still shows the old content.",
        "inputSchema": {"json": {"type": "object", "properties": {}}},
    }
    return PythonAgentTool("proposed_changes", spec, call)


def _result(tool_use: dict[str, Any], text: str, ok: bool) -> dict[str, Any]:
    return {
        "toolUseId": tool_use["toolUseId"],
        "status": "success" if ok else "error",
        "content": [{"text": text}],
    }
