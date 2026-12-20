# AI Collaboration Log

One entry per work session, newest at the bottom. This feeds the README "AI Collaboration Narrative" and the video.

## Entry template

```
## YYYY-MM-DD: <session title>
**Tool / model:** <tool, model, settings>
**Delegated:** <what the tech lead asked the AI to do>
**AI produced:** <files, code, proposals>
**AI's own verification:** <what was checked and how; evidence>
**Issues / surprises:** <anything that went wrong or needed a decision>
**What I changed/rejected:** <filled by the tech lead>
**Decisions made:** <OQ IDs decided, or "none">
```

---

## 2026-12-20: Read the brief, write context docs
**Tool / model:** Claude Code, Claude Opus 5.5, effort `high`.

**Delegated:** Read the challenge PDF fully. Write context documents for future sessions: verbatim brief, requirements with acceptance criteria, domain glossary, open questions, CLAUDE.md, this log. Explicitly **no application code and no design decisions**.

**AI produced:**
- `docs/challenge/brief.md`: verbatim Markdown transcription of all four pages, including all scenarios.
- `docs/requirements.md`: REQ-1 to REQ-4 as Given/When/Then, each labelled *Stated* or *Derived*. NFR table, deliverables checklist, evaluation-to-evidence map.
- `docs/domain.md`: glossary of 10 terms, each split into "stated in the brief" and "general domain knowledge".
- `docs/open-questions.md`: OQ-1 to OQ-25, each with why it matters, options and trade-offs, and a recommendation. All `OPEN`.
- `CLAUDE.md`: summary, roles, collaboration rules, current repo state, empty "Agreed decisions".

**AI's own verification:**
- Read all 4 PDF pages. Transcribed text section by section against the page images.
- Kept requirements to what the brief states or directly implies; anything needing a choice went to open questions.
- Checked the existing scaffold (`pom.xml`, `compose.yaml`) so CLAUDE.md states real versions (Spring Boot 4.2.1, Java 21).

**Issues / surprises:**
- The PDF was not at `docs/challenge/Keyloop_Coding_Challenge.pdf`. Found it at `Downloads/Keyloop Coding Challange.pdf` and copied it there under the expected name.
- PDF hyperlink targets (the AI tool list) are not reproduced in `brief.md`, only the link text.

**What I changed/rejected:** _(tech lead to fill)_

**Decisions made:** none
