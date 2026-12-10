# Development Environment — PlacementPilot AI

> [!NOTE]
> This document records the local development environment inspection from **Task 0.2** and distinguishes between tools currently available on the workstation and setup actions required before starting specific implementation phases.

---

## 1. Environment Readiness Summary

| Component | Target Requirement | Detected Version / State | Status |
| --- | --- | --- | --- |
| **Java** | Java 21 LTS | `21.0.10` LTS (`C:\Program Files\Java\jdk-21.0.10`) | **PASS** |
| **`JAVA_HOME`** | Set to JDK 21 path | Not set in user/system environment | **WARNING** |
| **Maven** | Maven 3.9+ | `3.9.11` (`C:\apache-maven-3.9.11\bin\mvn.cmd`) | **PASS** |
| **Node.js** | Node.js 20+ LTS | `v22.13.1` (`C:\nvm4w\nodejs\node.exe`) | **PASS** |
| **npm** | npm 10+ | `10.9.2` (`C:\Program Files\nodejs\npm.ps1`) | **WARNING** |
| **Python** | Python 3.12+ GA | `3.10.11` on `PATH`; `3.13.0rc3` via `py -3.13` | **WARNING** |
| **pip** | pip (Python 3.12+) | `23.0.1` (`3.10`) on `PATH`; `24.2` (`3.13.0rc3`) | **WARNING** |
| **PostgreSQL** | PostgreSQL 15+ | `18.3` (`postgresql-x64-18` service **Running**) | **WARNING** |
| **Docker** | Docker Desktop / Engine | CLI `29.8.1` installed; `com.docker.service` **Stopped** | **WARNING** |
| **Git** | Git 2.x | `2.47.1.windows.1` | **PASS** |

---

## 2. Currently Available vs. Future Setup Requirements

### Currently Available (Ready Now)
- **Git `2.47.1.windows.1`** — Ready for version control.
- **Java `21.0.10` LTS & Maven `3.9.11`** — Ready for Phase 1 Spring Boot initialization (Maven already resolves JDK `21.0.10`).
- **Node.js `v22.13.1` & npm `10.9.2`** — Ready for Phase 10 React + Vite initialization.
- **PostgreSQL `18.3`** — Database server (`postgresql-x64-18`) is installed and running (`Automatic`).

### Future Setup Requirements & Configuration Warnings
1. **Python 3.12 GA Required Before AI-Service Development**:
   - The default `python` on `PATH` is `3.10.11` (below the 3.12+ requirement), and `py -3.13` points to pre-release `3.13.0rc3`.
   - **Action before Phase 7 (`ai-service/`)**: Install a stable **Python 3.12 GA** release and create service virtual environments explicitly with `py -3.12 -m venv .venv`.
2. **Docker Usage Policy**:
   - Docker CLI `29.8.1` is installed, with `com.docker.service` set to `Manual` (currently stopped).
   - **Policy**: Start Docker Desktop **only when container-based development or Testcontainers testing is needed** to avoid unnecessary background resource usage.
3. **`JAVA_HOME` Environment Variable**:
   - `JAVA_HOME` is currently unset. Set `JAVA_HOME` to `C:\Program Files\Java\jdk-21.0.10` before running IDE/Maven wrapper tooling in Phase 1.
4. **PostgreSQL CLI (`psql`) on `PATH`**:
   - `psql.exe` exists at `C:\Program Files\PostgreSQL\18\bin\psql.exe` but is not on `PATH`. Add it to `PATH` when CLI database access is needed.
5. **Node.js / npm Path Alignment**:
   - `node.exe` resolves from `C:\nvm4w\nodejs` while `npm.ps1` resolves from `C:\Program Files\nodejs`. Align via `nvm` if global npm packages or version switching are used.

---

## 3. Verification Commands

Run these read-only commands to verify environment readiness before starting implementation phases:

```powershell
java -version
mvn -v
node -v
npm -v
py -3.12 --version   # Required GA target before ai-service development
git --version
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" --version
docker --version
```
