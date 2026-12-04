# chyCode

An AI vibe-coding workspace: chat with an agent that reads and edits your project, review every change as a diff, and drive bigger work through specs (requirements → design → tasks).

```
chycode/
├── backend/    Spring Boot (Java 21) + Spring AI — pom.xml + empty skeleton files
├── frontend/   Angular — complete UI, runs on sample data until the backend exists
├── sandbox/    Dockerfile for the container that runs agent commands
└── docker-compose.yml   PostgreSQL + Ollama for local development
```

## Run the frontend

```bash
cd frontend
npm install
npm start          # http://localhost:4200
```

The UI starts in **sample mode** (`src/app/core/config.ts` → `mock: true`): a fake agent streams steps, proposes a diff, and you can accept or reject it. Set `mock: false` to use the real backend through the `/api` proxy (`proxy.conf.json` → `localhost:8080`).

## Run the backend (once you fill it in)

```bash
docker compose up -d      # PostgreSQL + Ollama
docker compose exec ollama ollama pull qwen2.5-coder:7b   # any model that supports tool calling
cd backend
mvn spring-boot:run
```

Settings (environment variables, defaults in `backend/src/main/resources/application.yml`):

| Variable | Default | Purpose |
|---|---|---|
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama server |
| `OLLAMA_MODEL` | `qwen2.5-coder:7b` | Chat model; it must support tool calling |
| `CHYCODE_WORKSPACE` | `./workspace` | Each project's files live in `<workspace>/<projectId>` |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | the docker-compose Postgres | Database; Flyway creates the schema on start |
| `CHYCODE_ENCRYPTION_KEY` | generated into `.chycode-secret.key` | Base64 of 32 bytes; encrypts saved API keys |
| `CHYCODE_ALLOWED_ORIGINS` | `http://localhost:4200` | Origins allowed for CORS and the terminal WebSocket |
| `CHYCODE_SANDBOX` | `local` | Terminal: `local` (shell on this machine, in the project folder), `docker` (in a `chycode-sandbox` container: `docker build -t chycode-sandbox sandbox`), or `disabled` |
| `SERVER_ADDRESS` | `127.0.0.1` | The API only listens locally by default, since the terminal runs commands |
| `CHYCODE_AUTH_ENABLED` | `false` | Require a JWT on every API call (turn on once the UI has a login page) |
| `CHYCODE_JWT_SECRET` | random per start | HS256 secret for tokens, at least 32 characters |
| `CHYCODE_AWS_PROFILE` | empty | `~/.aws` profile used for Amazon Bedrock; empty means the AWS default chain (which also reads `AWS_PROFILE`) |

To try the real backend from the UI, set `mock: false` in `frontend/src/app/core/config.ts`. A `demo` project with the same sample files as sample mode is created on first start.

The model in `application.yml` is only the default: saving the Settings page (`PUT /api/llm-settings`) switches the agent to Ollama, OpenAI, Anthropic or Amazon Bedrock right away. The API key is stored encrypted and never sent back to the browser.

### Amazon Bedrock without putting credentials in the repo

chyCode never stores AWS credentials and never asks for them in the UI. The backend uses the AWS SDK for Java's
**default credential chain**, so the keys stay on your machine, outside this repository:

1. In the AWS console, enable access to the Anthropic models in Bedrock for your region, and give your IAM user or role
   `bedrock:InvokeModel` and `bedrock:InvokeModelWithResponseStream`.
2. Give the backend credentials in one of these ways (the chain tries them in this order):
   - Environment variables in the shell that starts the backend: `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY` (and `AWS_SESSION_TOKEN` for temporary keys).
   - A profile in `~/.aws/credentials` from `aws configure`, or an IAM Identity Center profile from `aws configure sso` then `aws sso login`.
     Pick the profile with `AWS_PROFILE=<name>` or `CHYCODE_AWS_PROFILE=<name>`.
   - On AWS (EC2, ECS, EKS), the instance or task role. Nothing to configure.
3. In chyCode's Settings page, choose **Amazon Bedrock**, enter the AWS region (for example `us-east-1`) and an inference
   profile ID as the model, for example `global.anthropic.claude-opus-5-5` (`us.`, `eu.` and so on keep traffic in one geography).
   `aws bedrock list-inference-profiles --region us-east-1` lists the IDs you can call.

Check your setup with `aws sts get-caller-identity` before starting the backend. If you keep variables in a `.env` file,
it is already ignored by git (see `.gitignore`); never put keys in `application.yml`.

The agent can list folders, read files and search the project. When it wants to change a file it only **proposes** the change: the stream sends a `change` event with the before and after content, and nothing is written until you accept it in the UI (which saves it through `PUT /files`).

## API contract the frontend expects

| Method | Path | Purpose |
|---|---|---|
| GET | `/api/projects/{id}/files/tree` | File tree: `[{name, path, type, children?}]` |
| GET | `/api/projects/{id}/files?path=` | `{content}` |
| PUT | `/api/projects/{id}/files?path=` | Body `{content}` |
| POST | `/api/projects/{id}/chat/stream` | Body `{message}` → `text/event-stream`, each `data:` line is one JSON event |
| GET | `/api/projects/{id}/specs` | `[{kind, content, approved}]` |
| PUT | `/api/projects/{id}/specs/{kind}` | Body `{content}` |
| POST | `/api/projects/{id}/specs/{kind}/approve` | Approve a spec |
| PUT | `/api/llm-settings` | Body `{provider, baseUrl, model, apiKey}` |
| WS | `/api/ws/terminal/{id}` | Raw terminal data both ways |

Also available, not used by the UI yet:

| Method | Path | Purpose |
|---|---|---|
| GET / POST | `/api/projects` | List projects / create one from `{name, id?}` |
| GET / PATCH / DELETE | `/api/projects/{id}` | Read, rename (`{name}`) or remove a project (its folder stays on disk) |
| GET | `/api/projects/{id}/specs/{kind}` | One spec |
| GET / DELETE | `/api/projects/{id}/chat/history` | What the agent remembers of the conversation / start over |
| GET | `/api/llm-settings` | Current settings; `apiKey` is always empty, `hasApiKey` says if one is saved |
| POST | `/api/auth/register`, `/api/auth/login` | `{email, password}` → `{token, expiresAt}` (only enforced when auth is on) |

## Agent team (Strands)

Under the chat box, **Single agent** uses the Spring AI agent in the backend, and **Team** uses a planner, a coder and a reviewer built with [Strands Agents](https://strandsagents.com/) in `agents/`, a small Python service (Strands has no Java SDK). The team uses the same model settings, project context, skills and tools as the single agent, and its changes are proposed as diffs the same way. See [agents/README.md](agents/README.md) to run it; the backend finds it at `CHYCODE_TEAM_URL` (default `http://127.0.0.1:8090`).

## Skills

Skills are reusable instruction packages, in the same shape as Claude's Agent Skills: a folder with a `SKILL.md` (front matter with `name` and `description`, then the instructions) and any extra files the instructions point to.

- Built-in skills ship in `backend/src/main/resources/skills/` (`code-review`, `write-tests`, `create-skill`).
- Project skills live in the project, in `.chycode/skills/<name>/SKILL.md`, and replace a built-in of the same name.

Only each skill's name and description go into the system prompt. When a request matches one, the agent calls `use_skill` to load its instructions and `read_skill_file` for its extra files, and the UI shows that as a step. Typing `/name …` in the chat runs a skill directly. The Skills tab lists them (`GET /api/projects/{id}/skills`, `GET /api/projects/{id}/skills/{name}`).

Specs are plain files in the project, `.chycode/specs/{requirements,design,tasks}.md`, so the agent edits them like any other file. Approval is tied to the text: any later edit makes the spec a draft again. Markdown files in `.chycode/steering/` are project rules that the agent reads on every turn, along with the specs.

Chat stream events (`AgentEvent` in `frontend/src/app/core/models.ts`):

```json
{"type":"token","text":"Let me look at "}
{"type":"tool_call","id":"s1","tool":"read_file","summary":"Read src/todo.service.ts"}
{"type":"tool_result","id":"s1","ok":true,"output":"24 lines"}
{"type":"change","change":{"id":"c1","path":"src/todo.service.ts","before":"...","after":"...","status":"pending"}}
{"type":"error","message":"..."}
{"type":"done"}
```
