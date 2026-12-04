# Spec — chyCode

**Repo:** rchaymae/chyCode · **Local path:** /home/user/chycode

## Purpose
AI "vibe-coding" workspace (IDE in the browser): chat with an agent that reads/searches a project and *proposes* file changes shown as diffs (accept/reject), spec-driven workflow (requirements → design → tasks, each approvable), steering rules, Monaco editor, file explorer, terminal over WebSocket, and an LLM settings page (Ollama / OpenAI / Anthropic, API key stored encrypted).

## Stack
- Backend: Java 21, Spring Boot 4.0.0, Spring AI, Spring Security (optional JWT auth), JPA + Flyway (PostgreSQL), WebSocket terminal. Package `com.chycode` (project, workspace, chat, agent + tools, spec, steering, llm, auth, execution, config, common). Has an extensive test suite under `backend/src/test`.
- Frontend: Angular 21 standalone; `src/app/core/config.ts` has `mock: true` (sample mode with fake agent) or `mock: false` (real backend via `/api` proxy).
- Sandbox: `sandbox/Dockerfile` for docker-mode terminal.

## Functional requirements (API contract — see README)
- Files: `GET /api/projects/{id}/files/tree`, `GET/PUT /api/projects/{id}/files?path=` (path traversal blocked by PathGuard).
- Chat: `POST /api/projects/{id}/chat/stream` → SSE of `AgentEvent` JSON (`token`, `tool_call`, `tool_result`, `change`, `error`, `done`); `GET/DELETE /chat/history`.
- Specs: `GET /api/projects/{id}/specs`, `GET/PUT /specs/{kind}`, `POST /specs/{kind}/approve`; stored as `.chycode/specs/*.md`; editing resets approval.
- Projects CRUD `/api/projects`; demo project seeded on first start.
- LLM settings `GET/PUT /api/llm-settings` (apiKey never returned, `hasApiKey` flag).
- Auth `/api/auth/register|login` (enforced only when `CHYCODE_AUTH_ENABLED=true`).
- Terminal WS `/api/ws/terminal/{id}` (`CHYCODE_SANDBOX=local|docker|disabled`).

## How to run here
- PostgreSQL on localhost:5432, database `chycode`, user/password `chycode/chycode`. No Ollama/LLM available → chat streaming to a real model can't be exercised; the stream must fail gracefully with an `error` event, not hang or 500.
- Backend: `SERVER_PORT=8102 mvn spring-boot:run` (env DB_URL/DB_USER/DB_PASSWORD per README).
- Frontend: `npm install && npx ng build`, and serve on 4202 in both mock mode and against the backend (proxy to 8102; don't commit port changes).

## Acceptance criteria
- `mvn test` passes (fix genuine bugs; never delete/skip tests).
- Backend starts, demo project seeded; curl: file tree, read/write file, path traversal rejected (4xx), specs get/put/approve, llm-settings get/put, projects CRUD all work.
- Chat stream without an LLM returns an `error` + `done` event cleanly.
- Frontend builds with no errors; in mock mode the IDE loads, chat produces a diff, accept/reject works (verify with Playwright, check console for errors).
