---
name: create-skill
description: Create a new chyCode skill for this project from what the user describes, saved in .chycode/skills/<name>/SKILL.md.
---

# Create a skill

A skill is a folder in `.chycode/skills/<name>/` with a `SKILL.md` and, if useful, more files.

1. Ask what the skill should do and when it should be used, unless the user already said.
2. Pick a short name: lowercase letters, digits and dashes, such as `release-notes`.
3. Propose `.chycode/skills/<name>/SKILL.md` with write_file, in this shape:

```markdown
---
name: <name>
description: <one sentence: what it does and when to use it>
---

# <Title>

<Numbered steps the agent should follow, written as instructions.>
```

4. The description decides when the skill gets used, so name the kinds of requests it is for.
5. Keep long reference material (checklists, templates, examples) in separate files next to SKILL.md, and say in the steps when to read them.
6. Once the user accepts the change, the skill is available on the next message, and the user can run it directly with `/<name>` in the chat.
