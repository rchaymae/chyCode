# Image for the terminal's docker mode (chycode.sandbox.mode=docker).
# Build it once from the repo root:  docker build -t chycode-sandbox sandbox
# The backend mounts only the project's folder at /workspace.
FROM node:22-bookworm-slim

RUN apt-get update \
 && apt-get install -y --no-install-recommends bash git python3 python3-pip ca-certificates curl \
 && rm -rf /var/lib/apt/lists/*

# Commands run as an unprivileged user.
RUN useradd --create-home --uid 10001 sandbox
USER sandbox
WORKDIR /workspace

CMD ["sleep", "infinity"]
