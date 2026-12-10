# AGENTS.md — Universal Coding Agent Instructions

This file defines mandatory operating rules for all AI coding agents (Antigravity, OpenCode, Cursor, Claude Code, Copilot, and others) working in the **PlacementPilot AI** (`JobPilot-AI`) repository.

---

## 1. Core Principles

1. **Read Project Documentation First**
   - Before writing any code or proposing architectural changes, read:
     - `README.md`
     - `docs/PROJECT_REQUIREMENTS.md`
     - `docs/SYSTEM_ARCHITECTURE.md`
     - `docs/DECISION_LOG.md`
     - `docs/TASK_TRACKER.md`
   - For domain-specific work, also read `docs/DATABASE_DESIGN.md`, `docs/API_DOCUMENTATION.md`, and `docs/TESTING_STRATEGY.md`.

2. **Respect Existing Architecture**
   - Follow the service boundaries defined in `docs/SYSTEM_ARCHITECTURE.md`:
     - `frontend/` — React UI
     - `backend/` — Java 21 + Spring Boot core API & orchestration
     - `ai-service/` — Python FastAPI AI matching & tailoring service
     - `job-discovery/` — Independent job discovery & scraping engine
   - Do not bypass service boundaries (e.g., do not query PostgreSQL directly from `frontend/` or `ai-service/` unless explicitly approved in `docs/DECISION_LOG.md`).

3. **Work Only on Assigned Tasks**
   - Execute only the specific phase and task requested by the user.
   - Check `docs/TASK_TRACKER.md` to confirm the active task.
   - **Never automatically start the next phase or task.** Stop and wait for explicit user approval after completing the assigned task.

4. **No Unapproved Scope Expansion**
   - Do not add unrequested features, speculative abstractions, or extra endpoints.
   - If a requirement is ambiguous or missing, ask the user before implementing.

5. **No Unnecessary Dependencies**
   - Do not add new libraries, frameworks, or external services without explicit user approval and an entry in `docs/DECISION_LOG.md`.
   - Prefer standard library and already-approved stack primitives.

---

## 2. Security & Secrets Hygiene

1. **Never Expose Secrets**
   - Never commit API keys, OAuth tokens, database passwords, WhatsApp/Gmail credentials, or `.env` files.
   - Use `.env.example` / `application-example.yml` templates with placeholder values only.
   - Never log sensitive user data, tokens, or credentials.

2. **Human-in-the-Loop Safety**
   - Application submission must **always** require explicit user approval. Never implement autonomous/silent job application submission.

---

## 3. Code Quality & Testing Standards

1. **Write Tests for Implemented Functionality**
   - Every feature, bug fix, or endpoint must include appropriate unit and/or integration tests as defined in `docs/TESTING_STRATEGY.md`.

2. **Run Tests Before Reporting Completion**
   - Execute the relevant test suite after your final edit.
   - **Never claim success without evidence.** Report only observed command outputs, exact test counts, and real file paths/symbols.

3. **Keep Documentation Synchronized**
   - Update `docs/TASK_TRACKER.md`, `docs/API_DOCUMENTATION.md`, `docs/DATABASE_DESIGN.md`, or `docs/DECISION_LOG.md` whenever approved changes affect them.

---

## 4. Git & Workspace Discipline

- Do not overwrite existing files without inspecting them first.
- Do not push, force-push, tag, or publish changes to remote repositories without explicit user approval.
- Keep commits atomic and scoped to the assigned task.
