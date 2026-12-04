"""The agent team: a Strands Swarm of a planner, a coder and a reviewer.

The planner starts every request. It answers questions itself, or makes a short plan and hands off
to the coder. The coder proposes file changes (the user reviews them as diffs) and hands off to the
reviewer, who checks them, can send them back to the coder, and gives the user the final summary.
"""

from __future__ import annotations

from collections import deque
from dataclasses import dataclass
from typing import Any

from strands import Agent
from strands.models import Model
from strands.multiagent import Swarm

from .java_tools import JavaTools, proposed_changes_tool
from .run import Run

READ_TOOLS = ["list_directory", "read_file", "search", "use_skill", "read_skill_file"]


@dataclass(frozen=True)
class Role:
    name: str
    label: str
    description: str
    prompt: str
    tools: list[str]
    sees_changes: bool = False


ROLES = [
    Role(
        name="planner",
        label="Planner",
        description="Understands the request, looks at the project and plans the work. Starts every request.",
        tools=READ_TOOLS,
        prompt=(
            "You are the planner in chyCode's agent team (planner, coder, reviewer).\n"
            "- If the user only asks a question, look at the project and answer it yourself, then stop. Do not hand off.\n"
            "- If the request needs file changes, read the relevant files, then hand off to the coder with a short, "
            "numbered plan in the handoff message: which files to change and how. "
            "After handing off, end your turn with one short sentence.\n"
            "- If a skill matches the request, load it with use_skill and pass on what matters in your plan.\n"
            "- If the request is unclear, ask the user one short question and stop.\n"
            "You cannot change files yourself."
        ),
    ),
    Role(
        name="coder",
        label="Coder",
        description="Makes the file changes from the plan by proposing them with write_file.",
        tools=READ_TOOLS + ["write_file"],
        sees_changes=True,
        prompt=(
            "You are the coder in chyCode's agent team (planner, coder, reviewer).\n"
            "- Follow the plan in the handoff message. Read each file before you change it.\n"
            "- Propose every change with write_file, passing the complete new content of the file.\n"
            "- write_file does not save anything: the user reviews each change as a diff.\n"
            "- When you are done, hand off to the reviewer with a list of the files you changed and why, "
            "then end your turn with one short sentence."
        ),
    ),
    Role(
        name="reviewer",
        label="Reviewer",
        description="Reviews the proposed changes and gives the user the final summary.",
        tools=READ_TOOLS,
        sees_changes=True,
        prompt=(
            "You are the reviewer in chyCode's agent team (planner, coder, reviewer).\n"
            "- Look at the proposed changes with proposed_changes, and compare them with the files on disk "
            "(read_file shows the old content) and with the request.\n"
            "- If there is a real bug or something missing, hand off to the coder once with exactly what to fix.\n"
            "- Otherwise, do not hand off: write the final answer to the user, a few plain sentences on what "
            "changed and anything they should check before accepting."
        ),
    ),
]
LABELS = {role.name: role.label for role in ROLES}


class Memory:
    """The last few exchanges per project, so follow-up messages have context."""

    def __init__(self, size: int = 6) -> None:
        self.size = size
        self._turns: dict[str, deque[tuple[str, str]]] = {}

    def task(self, project_id: str, message: str) -> str:
        turns = self._turns.get(project_id)
        if not turns:
            return message
        earlier = "\n".join(f"User: {u}\nTeam: {a}" for u, a in turns)
        return f"Earlier in this conversation:\n{earlier}\n\nNew message from the user:\n{message}"

    def remember(self, project_id: str, message: str, answer: str) -> None:
        self._turns.setdefault(project_id, deque(maxlen=self.size)).append((message, answer[:2000]))


def build_swarm(model: Model, context: str, tools: JavaTools, run: Run) -> Swarm:
    agents = []
    for role in ROLES:
        role_tools: list[Any] = tools.tools(role.tools)
        if role.sees_changes:
            role_tools.append(proposed_changes_tool(run))
        agents.append(
            Agent(
                name=role.name,
                description=role.description,
                model=model,
                system_prompt=role.prompt + "\n\n# Project context from chyCode\n" + context,
                tools=role_tools,
                callback_handler=None,
            )
        )
    return Swarm(
        agents,
        entry_point=agents[0],
        max_handoffs=8,
        max_iterations=10,
        execution_timeout=1800.0,
        node_timeout=900.0,
    )


async def run_team(swarm: Swarm, task: str, run: Run) -> str:
    """Streams the swarm's work into the run as chat events; returns the last agent's text."""
    node_step: dict[str, str] = {}
    texts: dict[str, str] = {}
    last_node = ""
    async for event in swarm.stream_async(task):
        kind = event.get("type")
        if kind == "multiagent_node_start":
            node = event["node_id"]
            last_node = node
            texts[node] = ""
            node_step[node] = run.step("agent", f"{LABELS.get(node, node)} is working")
        elif kind == "multiagent_node_stream":
            node = event.get("node_id", "")
            inner = event.get("event") or {}
            text = inner.get("data")
            if isinstance(text, str) and text:
                if not texts.get(node):
                    run.token(("\n\n" if any(texts.values()) else "") + f"{LABELS.get(node, node)}: ")
                texts[node] = texts.get(node, "") + text
                run.token(text)
        elif kind == "multiagent_handoff":
            frm = ", ".join(LABELS.get(n, n) for n in event.get("from_node_ids", []))
            to = ", ".join(LABELS.get(n, n) for n in event.get("to_node_ids", []))
            step = run.step("handoff", f"{frm} hands off to {to}")
            run.step_done(step, True, (event.get("message") or "")[:300])
        elif kind == "multiagent_node_stop":
            node = event["node_id"]
            result = event.get("node_result")
            status = str(getattr(getattr(result, "status", None), "value", "completed"))
            if node in node_step:
                run.step_done(node_step.pop(node), status == "completed", "Done" if status == "completed" else status)
        elif kind == "multiagent_result":
            result = event.get("result")
            status = str(getattr(getattr(result, "status", None), "value", "completed"))
            if status not in ("completed",):
                run.error(f"The team stopped before finishing ({status}).")
    return texts.get(last_node, "")
