---
name: code-review
description: Review code for bugs, risky changes and unclear parts. Use when the user asks for a review, a second look, or "what's wrong with" a file or change.
---

# Code review

1. Find what to review. If the user named files, read them. If not, ask which files or feature, unless the conversation already makes it clear.
2. Read the code before you judge it, and read the callers or the tests that go with it when a finding depends on them.
3. Go through `checklist.md` (read it with read_skill_file) and look for each kind of problem.
4. Report only real findings, most serious first. For each one give:
   - the file and line,
   - what goes wrong, with a concrete input or situation,
   - how to fix it, in one or two sentences.
5. Leave style preferences out unless the project's rules (.chycode/steering/) ask for them.
6. Do not change files during a review. If the user then asks you to fix something, propose the fix with write_file.

If you find nothing worth reporting, say so plainly instead of inventing small issues.
