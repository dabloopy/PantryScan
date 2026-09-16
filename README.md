# PantryScan

Ingredient-aware recipe recommendation agent. Scan or enter pantry items, get recipes filtered for allergies and dietary restrictions, with nutritional scoring and missing-ingredient analysis.

## Stack

Java 21 · Maven · Spring Boot 3.5 (Web, Data JPA, Actuator, Validation) · PostgreSQL 16 via Docker Compose · Flyway (migrations) · JUnit 5 + Testcontainers · GitHub Actions

## Prerequisites

- JDK 21 or newer — `java -version`. Any vendor. Homebrew: `brew install --cask temurin@21`
- Maven 3.9+ — `mvn -v`. Homebrew: `brew install maven`. IntelliJ's bundled Maven also works.
- Docker Desktop — for the database and the integration test.

## Quick start

```bash
git clone https://github.com/dabloopy/PantryScan.git
cd PantryScan
cp .env.example .env          # local settings; the defaults work as-is
docker compose up -d          # start PostgreSQL
mvn spring-boot:run
```

Then in another terminal: `curl localhost:8080/actuator/health` → `{"status":"UP", ... "db":{"status":"UP"} ...}`. That means the server is up *and* it reached the database.

Open http://localhost:8080/ for the web UI.

### If port 5432 is already in use

A locally installed Postgres (Homebrew, Postgres.app) will be on 5432 and the app will connect to it instead of the container, failing with `role "pantryscan" does not exist`. Either stop the local one (`brew services stop postgresql@16`) or set `POSTGRES_PORT=5433` in `.env` and run `docker compose down && docker compose up -d`.

## Configuration

Every setting is read in this order: shell environment variable → `.env` file → built-in default in `application.yml`. See `.env.example` for the full list. `.env` is gitignored; never commit it. Spring loads it via `spring.config.import`; Docker Compose reads the same file, so the database and the app always agree.

## Project layout

```
src/main/java/com/pantryscan/       application code
  PantryScanApplication.java        entry point (@SpringBootApplication)
src/main/resources/application.yml  datasource, JPA, Flyway, actuator settings
src/main/resources/static/          static web UI (HTML/CSS/JS)
src/main/resources/db/migration/    Flyway SQL migrations
src/test/java/com/pantryscan/       JUnit 5 tests
docker-compose.yml                  PostgreSQL service
.github/workflows/ci.yml            CI: runs `mvn verify` on every PR
```

## Database

Flyway owns the schema. To change it, add a file to `src/main/resources/db/migration/` named `V<n>__<description>.sql` (two underscores), e.g. `V1__create_pantry_item.sql`. It runs automatically on the next app start and is recorded in the `flyway_schema_history` table. Never edit a migration that has already been applied; add a new one.

Hibernate runs with `ddl-auto: validate`: it checks entities against the tables at startup and never modifies the schema.

Useful commands:

```bash
docker compose exec db psql -U pantryscan -d pantryscan   # SQL shell
docker compose down                                       # stop, keep data
docker compose down -v                                    # stop, wipe data
```

## Tests

```bash
mvn test      # runs everything, including the context-loads test (needs Docker)
mvn verify    # tests + build the runnable jar (what CI runs)
```

The context-loads test starts a throwaway PostgreSQL in Docker via Testcontainers, so it never touches your `docker compose` database.

## Workflow

1. Branch from `staging`: `git checkout -b feat/<issue#>-short-name staging`
2. Commit, push, open a PR into `staging`. CI must pass; the other teammate reviews.
3. `staging` merges to `main` at milestone checkpoints.