# Backend Core (`backend/`)

Java 21 + Spring Boot core API and orchestration service for PlacementPilot AI.

---

## 1. Local Environment Setup (`.env`)

Spring Boot does **not** automatically read `.env` files. Local secrets and database credentials are stored in `backend/.env` (ignored by Git) and loaded into the process environment before startup.

1. Copy the template if `backend/.env` does not exist:
   ```powershell
   Copy-Item backend\.env.example backend\.env
   ```
2. Edit `backend/.env` and replace placeholder values (`DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`) with your local settings.
   - Generate a secure random `JWT_SECRET` (at least 32 characters).
   - Never commit `.env` or paste real credentials into `application*.properties`.

---

## 2. Create the PostgreSQL Database

Ensure PostgreSQL is running on `localhost:5432`, then create the database (using `psql` or pgAdmin):

```sql
CREATE DATABASE placementpilot;
```

Verify PostgreSQL is accepting connections:

```powershell
& "C:\Program Files\PostgreSQL\18\bin\pg_isready.exe" -h localhost -p 5432
```

---

## 3. Running with IntelliJ IDEA

1. Open the `backend/` Maven project in IntelliJ IDEA.
2. Open **Run -> Edit Configurations...** and select `PlacementPilotBackendApplication`.
3. Under **Environment variables** (or **Modify options -> Environment variables**):
   - Point to `backend/.env` using IntelliJ's built-in `.env` file selector (or the EnvFile plugin), **or** paste the key-value pairs into the Run Configuration environment variables field.
4. Set active profile to `dev` (or rely on `spring.profiles.default=dev`).
5. Run `PlacementPilotBackendApplication`.

---

## 4. Running from PowerShell (CLI)

Load `backend/.env` into the current PowerShell process and start Spring Boot:

```powershell
Get-Content backend\.env | Where-Object { $_ -and $_ -notmatch '^\s*#' } | ForEach-Object {
    $name, $value = $_ -split '=', 2
    [Environment]::SetEnvironmentVariable($name.Trim(), $value.Trim(), 'Process')
}
mvn -f backend/pom.xml spring-boot:run
```

---

## 5. Verifying Connectivity & Health

Once started, verify:
- **Custom Health**: `GET http://localhost:8080/api/v1/health`
- **Spring Actuator**: `GET http://localhost:8080/actuator/health`
- **Swagger UI**: `http://localhost:8080/swagger-ui.html`
- **Flyway & HikariCP**: Check startup logs for `PlacementPilotHikariPool - Start completed` and Flyway `Successfully applied` messages.

---

## 6. Setup on Another Developer's Machine

1. Clone the repository and ensure Java 21, Maven 3.9+, and PostgreSQL are installed.
2. Copy `backend/.env.example` to `backend/.env` and set local credentials.
3. Create the `placementpilot` database in PostgreSQL.
4. Run `mvn -f backend/pom.xml clean test` (uses isolated H2 `test` profile; no `.env` required).
5. Load `backend/.env` via IntelliJ or PowerShell and start the application.
