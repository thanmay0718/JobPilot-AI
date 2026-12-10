# PlacementPilot AI (`JobPilot-AI`)

**PlacementPilot AI** is a production-grade, personalized job discovery, matching, and application-assistance platform tailored for job seekers and campus/off-campus placement candidates in the Indian tech job market.

> [!NOTE]
> This repository is currently in **Phase 0 (Foundation & Documentation)**. Application code and dependencies have not been initialized yet.

---

## Key Capabilities (Planned)

- **Targeted Role Matching**: Focused on SDE / Software Engineer, Java Backend Developer, Full Stack Developer, Software Engineering Intern, and Graduate Engineer Trainee roles.
- **Company Coverage**: Initial target of **500 companies** across Indian startups, product companies, and enterprise tech centers.
- **Personalized Job Matching**: AI-powered scoring and gap analysis comparing candidate profiles/resumes against discovered job descriptions.
- **Multi-Channel Notifications**: Timely alerts via **Gmail** and **WhatsApp**.
- **Human-in-the-Loop Submissions**: Explicit **user approval** is required before any application is submitted.

---

## Repository Structure

```text
JobPilot-AI/
├── AGENTS.md                   # Universal instructions for all coding agents
├── README.md                   # Project overview (this file)
├── .gitignore                  # Git exclusions for Java, Node.js, Python, IDEs, secrets
├── .editorconfig               # Consistent encoding and formatting rules
├── docs/                       # Architecture, requirements, design, and planning docs
│   ├── PROJECT_REQUIREMENTS.md
│   ├── SYSTEM_ARCHITECTURE.md
│   ├── DATABASE_DESIGN.md
│   ├── API_DOCUMENTATION.md
│   ├── DEVELOPMENT_ROADMAP.md
│   ├── TASK_TRACKER.md
│   ├── DECISION_LOG.md
│   └── TESTING_STRATEGY.md
├── backend/                    # Java 21 + Spring Boot core API (planned)
├── frontend/                   # React web application (planned)
├── ai-service/                 # Python FastAPI AI matching service (planned)
└── job-discovery/              # Independent job discovery engine (planned)
```

---

## Documentation Index

| Document | Purpose |
| --- | --- |
| [AGENTS.md](AGENTS.md) | Mandatory rules for AI coding agents |
| [PROJECT_REQUIREMENTS.md](docs/PROJECT_REQUIREMENTS.md) | Product vision, target market, roles, and functional requirements |
| [SYSTEM_ARCHITECTURE.md](docs/SYSTEM_ARCHITECTURE.md) | High-level architecture, service boundaries, and data flow |
| [DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md) | Planned PostgreSQL entities and relationships |
| [API_DOCUMENTATION.md](docs/API_DOCUMENTATION.md) | Planned API modules, conventions, and contracts |
| [DEVELOPMENT_ROADMAP.md](docs/DEVELOPMENT_ROADMAP.md) | Phased delivery plan from Phase 0 to production |
| [TASK_TRACKER.md](docs/TASK_TRACKER.md) | Current phase and task execution status |
| [DECISION_LOG.md](docs/DECISION_LOG.md) | Architecture Decision Records (ADRs) |
| [TESTING_STRATEGY.md](docs/TESTING_STRATEGY.md) | Unit, integration, API, E2E, and security testing standards |
