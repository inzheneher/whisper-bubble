@AGENTS.md

## Claude Code additions

### Bug review with two models (step 4 of the mandatory loop)

Run two reviews **in parallel**, in one message, with the Agent tool:
- `subagent_type: "bug-reviewer"`, `model: "sonnet"`
- `subagent_type: "bug-reviewer"`, `model: "opus"`

Pass each the list of changed files and a one-paragraph summary of the intent of the change.
Then merge the findings: dedupe, verify each against the code, mark false positives.
Report confirmed bugs to the user **before** proposing any commit.
