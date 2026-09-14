# PantryScan

Ingredient-aware recipe recommendation agent. Scan or enter pantry items, get recipes filtered for allergies and dietary restrictions, with nutritional scoring and missing-ingredient analysis.

## Stack

Java 21 · Maven · Javalin (HTTP) · PostgreSQL 16 via Docker Compose · Flyway (migrations) · HikariCP (connection pool) · Jackson (JSON) · JUnit 5 · GitHub Actions

No framework beyond Javalin. SQL is hand-written with JDBC.

## Prerequisites

- JDK 21 or newer — `java -version`. Any vendor. Homebrew: `brew install --cask temurin@21`
- Maven 3.9+ — `mvn -v`. Homebrew: `brew install maven`. IntelliJ's bundled Maven also works.
- Docker Desktop — for the database.

## Quick start

```bash
git clone https://github.com/dabloopy/PantryScan.git
cd PantryScan
cp .env.example .env          # local settings; the defaults work as-is
docker compose up -d          # start PostgreSQL
mvn -q compile exec:java -Dexec.mainClass=com.pantryscan.Main
```

Then in another terminal: `curl localhost:8080/health` → `{"status":"ok"}`. That response means the server is up *and* it reached the database.

Open http://localhost:8080/ for the web UI.

### If port 5432 is already in use

A locally installed Postgres (Homebrew, Postgres.app) will be on 5432 and the app will connect to it instead of the container, failing with `role "pantryscan" does not exist`. Either stop the local one (`brew services stop postgresql@16`) or set `POSTGRES_PORT=5433` in `.env` and run `docker compose down && docker compose up -d`.

## Configuration

Every setting is read in this order: shell environment variable → `.env` file → built-in default. See `.env.example` for the full list. `.env` is gitignored; never commit it. Docker Compose reads the same `.env`, so the database and the app always agree.

## Project layout

```
src/main/java/com/pantryscan/     application code
  Main.java                       entry point: config → DB → HTTP server
  Db.java                         connection pool + migrations
  Env.java                        config lookup (.env parser)
src/main/resources/public/        static web UI (HTML/CSS/JS)
src/main/resources/db/migration/  Flyway SQL migrations
src/test/java/com/pantryscan/     JUnit 5 tests
docker-compose.yml                PostgreSQL service
.github/workflows/ci.yml          CI: runs `mvn verify` on every PR
```

## Database

Flyway owns the schema. To change it, add a file to `src/main/resources/db/migration/` named `V<n>__<description>.sql` (two underscores), e.g. `V1__create_pantry_item.sql`. It runs automatically on the next app start and is recorded in the `flyway_schema_history` table. Never edit a migration that has already been applied; add a new one.

Useful commands:

```bash
docker compose exec db psql -U pantryscan -d pantryscan   # SQL shell
docker compose down                                       # stop, keep data
docker compose down -v                                    # stop, wipe data
```

## Tests

```bash
mvn test      # unit tests only
mvn verify    # tests + build the jar (what CI runs)
```

## Workflow

1. Branch from `staging`: `git checkout -b feat/<issue#>-short-name staging`
2. Commit, push, open a PR into `staging`. CI must pass; the other teammate reviews.
3. `staging` merges to `main` at milestone checkpoints.
