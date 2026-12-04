# chyCode agent team (Strands Agents)

A small Python service that runs chyCode's **Team** mode with [Strands Agents](https://strandsagents.com/): a `Swarm` of three agents that hand work to each other.

| Agent | Does | Tools |
|---|---|---|
| Planner | Starts every request. Answers questions itself, or reads the code and hands a short plan to the coder. | list_directory, read_file, search, use_skill, read_skill_file |
| Coder | Proposes the file changes with `write_file`, then hands off to the reviewer. | the planner's tools + write_file, proposed_changes |
| Reviewer | Checks the proposed changes, sends them back to the coder once if needed, and writes the final answer. | the planner's tools + proposed_changes |

Strands has no Java SDK, so this runs next to the Spring Boot backend. The backend stays in charge:

- The chat sends `{"message", "mode": "team"}` to `POST /api/projects/{id}/chat/stream`. The backend calls `POST /runs` here with the project context (system prompt, steering files, specs, skills), the model from the Settings page and a one-time token.
- Every file and skill tool runs in the backend (`/api/projects/{id}/agent/tools`, token required), so path checks and "propose, never write" are the same as for the single agent. Changes still only reach disk when you accept them in the UI.
- This service streams the same chat events back (one JSON object per line), and the backend passes them to the browser.

## Run it

Python 3.11 or newer.

```bash
cd agents
python -m venv .venv
source .venv/bin/activate          # Windows: .venv\Scripts\activate
pip install -e .
chycode-agents                     # http://127.0.0.1:8090
```

Then start the backend and frontend as usual, and pick **Team** under the chat box.

## Models and credentials

The team uses the provider and model saved on chyCode's Settings page:

- **Ollama**: no key. Use a model that supports tool calling.
- **Amazon Bedrock**: the "base URL" field is the AWS region. Credentials come from the AWS default chain on this machine (`aws sso login`, `aws configure`, `AWS_PROFILE`, or an IAM role), never from the repo. Set `CHYCODE_AWS_PROFILE` to pick a profile.
- **OpenAI / Anthropic**: the key saved in Settings, sent by the local backend for each run only.

## Settings

| Variable | Default | Purpose |
|---|---|---|
| `CHYCODE_AGENTS_HOST` | `127.0.0.1` | Address to listen on |
| `CHYCODE_AGENTS_PORT` | `8090` | Port (the backend's `CHYCODE_TEAM_URL` must match) |
| `CHYCODE_BACKEND_URL` | unset | Only needed if the backend is not on this machine: tool calls may only go to this URL |
| `CHYCODE_AWS_PROFILE` | unset | AWS profile for Bedrock |

## Tests

```bash
pip install -e ".[dev]"
pytest
```

The tests run the real Strands Swarm and Ollama client against a scripted fake Ollama and a fake backend.
