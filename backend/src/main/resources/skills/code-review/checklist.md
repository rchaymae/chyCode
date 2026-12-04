# Review checklist

- Correctness: off-by-one, wrong conditions, null or undefined values, empty lists, wrong units or time zones.
- Errors: exceptions swallowed, promises not awaited, error paths that leave state half-changed.
- Security: user input reaching a shell, SQL, file paths or HTML without checks; secrets in code or logs.
- Concurrency: shared state changed from several threads or requests, races between check and use.
- Resources: files, streams, connections or subscriptions that are never closed.
- API contracts: callers that expect a different shape, a renamed field, a changed status code.
- Tests: behaviour that changed without a test, or tests that cannot fail.
