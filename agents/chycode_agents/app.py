"""HTTP service the chyCode backend calls in Team mode.

POST /runs streams one JSON chat event per line (application/x-ndjson), the same events as the
backend's single agent: token, tool_call, tool_result, change, error, done.
"""

from __future__ import annotations

import asyncio
import json
import logging
import os
from collections.abc import AsyncIterator
from typing import Any
from urllib.parse import urlparse

import httpx
import uvicorn
from fastapi import FastAPI, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

from .java_tools import JavaTools
from .models import build_model
from .run import Run
from .team import Memory, build_swarm, run_team

log = logging.getLogger("chycode_agents")

app = FastAPI(title="chyCode agents")
memory = Memory()


class RunRequest(BaseModel):
    projectId: str
    message: str
    context: str = ""
    toolsUrl: str
    token: str
    model: dict[str, Any] = Field(default_factory=dict)


@app.get("/health")
async def health() -> dict[str, str]:
    return {"status": "ok"}


@app.post("/runs")
async def runs(request: RunRequest) -> StreamingResponse:
    check_tools_url(request.toolsUrl)
    return StreamingResponse(stream(request), media_type="application/x-ndjson")


def check_tools_url(url: str) -> None:
    """Only call back to the chyCode backend, never to a host a request names."""
    allowed = os.environ.get("CHYCODE_BACKEND_URL", "").rstrip("/")
    if allowed:
        if not url.startswith(allowed + "/"):
            raise HTTPException(400, "toolsUrl is not on CHYCODE_BACKEND_URL")
        return
    host = urlparse(url).hostname
    if host not in ("127.0.0.1", "localhost", "::1"):
        raise HTTPException(400, "toolsUrl must be on this machine; set CHYCODE_BACKEND_URL to allow another host")


async def stream(request: RunRequest) -> AsyncIterator[bytes]:
    run = Run()
    task = asyncio.create_task(work(request, run))
    try:
        while True:
            event = await run.events.get()
            if event is None:
                break
            yield (json.dumps(event) + "\n").encode()
    finally:
        task.cancel()


async def work(request: RunRequest, run: Run) -> None:
    try:
        model = build_model(request.model)
        async with httpx.AsyncClient(timeout=httpx.Timeout(120.0)) as client:
            tools = JavaTools(run, request.toolsUrl, request.token, client)
            await tools.load()
            swarm = build_swarm(model, request.context, tools, run)
            answer = await run_team(swarm, memory.task(request.projectId, request.message), run)
            memory.remember(request.projectId, request.message, answer)
    except asyncio.CancelledError:
        raise
    except Exception as error:
        log.warning("Team run failed", exc_info=True)
        run.error(describe(error))
    finally:
        run.finish()


def describe(error: Exception) -> str:
    text = str(error) or type(error).__name__
    lower = text.lower()
    if "connect" in lower and ("11434" in lower or "ollama" in lower):
        return f"Could not reach Ollama. Is it running, and is the base URL in Settings right? ({text})"
    if "credential" in lower or "nocredentials" in type(error).__name__.lower():
        return ("No AWS credentials found for Bedrock. Sign in with `aws sso login` or `aws configure` "
                f"on this machine, or set AWS_PROFILE. ({text})")
    return f"The agent team stopped: {text}"


def main() -> None:
    logging.basicConfig(level=os.environ.get("CHYCODE_AGENTS_LOG", "INFO"))
    uvicorn.run(
        app,
        host=os.environ.get("CHYCODE_AGENTS_HOST", "127.0.0.1"),
        port=int(os.environ.get("CHYCODE_AGENTS_PORT", "8090")),
    )


if __name__ == "__main__":
    main()
