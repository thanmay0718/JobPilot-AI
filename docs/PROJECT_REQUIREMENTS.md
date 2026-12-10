# Project Requirements — PlacementPilot AI

## 1. Product Vision

PlacementPilot AI is an intelligent, human-in-the-loop career assistant built to eliminate the noise, manual tracking, and missed opportunities in technical job hunting. It continuously discovers relevant openings across target companies, evaluates fit against a candidate's profile using AI, delivers actionable alerts via Gmail and WhatsApp, and prepares tailored application materials—while always requiring explicit user approval before any application is submitted.

---

## 2. Target Audience & Market

- **Primary Users**:
  - College placement candidates (final-year students and recent graduates)
  - Early-career and mid-level software job seekers
- **Geographic & Market Focus**:
  - **Indian job market** (Bengaluru, Hyderabad, Pune, NCR, Chennai, Mumbai, and remote-India roles)
  - Campus/off-campus hiring drives, product startups, MNCs, and Global Capability Centers (GCCs)

---

## 3. Supported Roles

Initial role taxonomy and matching scope (exact five role categories):

1. **SDE / Software Engineer**
2. **Java Backend Developer**
3. **Full Stack Developer**
4. **Software Engineering Intern**
5. **Graduate Engineer Trainee**

---

## 4. Company Coverage Target

- **Initial Target**: **500 companies** actively hiring in India across:
  - High-growth startups and unicorns
  - Product-based tech companies
  - Enterprise software & GCCs
  - Tier-1 IT/consulting engineering divisions
- Company metadata will track career page URLs, ATS platforms (e.g., Greenhouse, Lever, Workday, Ashby, custom portals), and discovery cadence.

---

## 5. Core Functional Requirements

### 5.1 Candidate Profile & Resume Management
- Store candidate skills, education, projects, experience, preferred locations, CTC expectations, and target roles.
- Support structured profile editing and resume PDF upload/parsing.

### 5.2 Independent Job Discovery
- Periodically crawl/fetch openings from the 500 target companies.
- Normalize job postings (title, company, location, experience range, skills, apply URL, posted/discovered timestamps) and deduplicate entries.

### 5.3 Personalized Job Matching (AI Service)
- Score each discovered job against the candidate's profile (0–100 match score).
- Provide transparent match rationale: matched skills, missing skills/gaps, and role-level fit.
- Support optional AI-assisted resume tailoring suggestions or cover-note drafts.

### 5.4 Notifications (Gmail & WhatsApp)
- Send curated, high-relevance job alerts via **Gmail** and **WhatsApp**.
- Support user-configurable thresholds (e.g., notify only for match score >= 75) and quiet hours / digest modes.

### 5.5 User-Approved Application Workflow (Human-in-the-Loop)
- **Mandatory Rule**: No job application may be submitted automatically without explicit user approval.
- Candidates review matched jobs, inspect tailored materials, and explicitly click **Approve** (or **Skip**) before any submission action is recorded or triggered.
- Track application lifecycle states: `DISCOVERED` -> `MATCHED` -> `NOTIFIED` -> `PENDING_APPROVAL` -> `APPROVED` -> `SUBMITTED` -> `INTERVIEW` / `REJECTED` / `OFFER`.

---

## 6. Non-Functional Requirements

- **Security & Privacy**: Encrypt sensitive tokens/credentials at rest; strict per-user data isolation; no credential exposure in logs.
- **Reliability**: Idempotent job ingestion and notification delivery with retry/dead-letter handling.
- **Scalability**: Clean separation between core API, AI inference, and job discovery workers so each can scale independently.
- **Observability**: Structured logging, health endpoints, and audit trails for all user approvals and notifications.
