---
name: write-tests
description: Write or extend automated tests for a file, function or feature, in the project's existing test framework and style.
---

# Write tests

1. Find how the project tests today: look for test folders and config (package.json scripts, jest/vitest/karma config, pom.xml or build.gradle, pytest.ini). Read one or two existing tests and copy their style, naming and helpers.
2. Read the code under test, and list the behaviours worth covering: the normal case, edge cases (empty, missing, very large, invalid input) and error paths.
3. Write focused tests, one behaviour each, with names that say what is expected. Prefer real objects over mocks unless the dependency is slow or external.
4. Put the tests where the project keeps them, and propose each test file with write_file.
5. Tell the user how to run them (the exact command), and point out any behaviour you found that looks like a bug instead of writing a test that hides it.

Do not change the code under test unless the user asks; a failing test that shows a bug is a useful result.
