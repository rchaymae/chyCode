"""State of one team run: the queue of chat events going back to the backend."""

from __future__ import annotations

import asyncio
import uuid
from typing import Any


class Run:
    def __init__(self) -> None:
        self.events: asyncio.Queue[dict[str, Any] | None] = asyncio.Queue()
        self.changes: dict[str, str] = {}  # path -> proposed content
        self._prefix = "team-" + uuid.uuid4().hex[:8]
        self._steps = 0

    def emit(self, event: dict[str, Any]) -> None:
        self.events.put_nowait(event)

    def next_step_id(self) -> str:
        self._steps += 1
        return f"{self._prefix}-s{self._steps}"

    def step(self, tool: str, summary: str) -> str:
        step_id = self.next_step_id()
        self.emit({"type": "tool_call", "id": step_id, "tool": tool, "summary": summary})
        return step_id

    def step_done(self, step_id: str, ok: bool, output: str) -> None:
        self.emit({"type": "tool_result", "id": step_id, "ok": ok, "output": output})

    def token(self, text: str) -> None:
        if text:
            self.emit({"type": "token", "text": text})

    def error(self, message: str) -> None:
        self.emit({"type": "error", "message": message})

    def finish(self) -> None:
        self.emit({"type": "done"})
        self.events.put_nowait(None)
