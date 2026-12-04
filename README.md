# PantryScan

Scan a product's barcode, see whether it's safe for you. PantryScan keeps a per-person pantry, pulls ingredient and allergen data from [Open Food Facts](https://world.openfoodfacts.org/), checks every item against that person's allergies, diet and dislikes, and scores it with Nutri-Score. Milestone 2 adds recipe recommendations from the pantry; Milestone 3 adds an AI agent on top.

**Milestone 1 (this release):** profiles, pantry, barcode lookup, safety verdicts, Nutri-Score. No AI involved yet — the safety check is deterministic and testable.

## Stack

Java 21 · Maven · Spring Boot 3.5 (Web, JDBC, Thymeleaf, Actuator, Validation) · PostgreSQL 16 via Docker Compose · Flyway · JUnit 5 + Testcontainers + MockMvc · GitHub Actions

No ORM. Repositories are hand-written SQL through `JdbcClient`; Flyway alone owns the schema.

## Prerequisites

- JDK 21+ — `java -version`. Homebrew: `brew install --cask temurin@21`
- Maven 3.9+ — `mvn -v`. Homebrew: `brew install maven`
- Docker Desktop — for the database, the demo, and the integration tests

## Quick start

```bash
git clone https://github.com/dabloopy/PantryScan.git
cd PantryScan
cp .env.example .env          # defaults work as-is
docker compose up -d          # PostgreSQL
mvn spring-boot:run           # creates the tables on first start, then listens on :8080
```

In a second terminal:

```bash
./scripts/demo-data.sh
```

That creates a profile that's allergic to milk and nut-free, scans a jar of Nutella (real Open Food Facts lookup), adds rice by hand, and prints the pantry URL. Open it: Nutella is **FAIL** (milk, tree nuts), rice is **PASS**.

Health check: `curl localhost:8080/actuator/health` → `{"status":"UP", ... "db":{"status":"UP"}}`.

### If port 5432 is already in use

A local Postgres (Homebrew, Postgres.app) will be on 5432 and the app will connect to it instead of the container, failing with `role "pantryscan" does not exist`. Stop the local one (`brew services stop postgresql@16`) or set `POSTGRES_PORT=5433` in `.env` and `docker compose down && docker compose up -d`.

## Using it

| Page | What it does |
|---|---|
| `/` | Pick a profile or create one |
| `/profiles/{id}` | Allergies (the 14 EU-declared allergens), diets, comma-separated dislikes. Saved as a whole: untick to remove |
| `/profiles/{id}/pantry` | Scan a barcode or add by hand; each item shows PASS/FAIL against that profile; change quantity/unit; remove |
| `/recipes.html?profile={id}` | Recipes that use the pantry, each with our own PASS/FAIL verdict and the exact ingredient that broke a rule. "Ask the agent" ranks the PASS recipes and proposes pantry-based substitutions for what's missing |

JSON behind the pages: `GET /api/profiles/{id}/pantry`, `/recipes`, `/suggestions`; `GET /api/recipes/search?ingredients=egg,rice&profileId=1`; `GET /api/recipes/{id}`. Errors are `{"status", "message"}` (400/404/502).

There is no login — the profile id in the URL is the user.

**The model never decides safety.** Recipes are filtered by `SafetyChecker` before the agent sees them, and every substitution the agent returns is re-checked against the same rules; anything rejected is listed under `dropped`. The agent only ranks and suggests swaps — it is not asked for, and is told not to give, nutrition or medical advice.

**Unknown ≠ safe.** A scanned product with no ingredient list fails every hard restriction rather than passing silently. Hand-entered items with no ingredients currently do the same; softening that for manual items is Sprint 4 work.

## Configuration

Every setting is read in this order: shell environment variable → `.env` → default in `application.yml`. See `.env.example`. `.env` is gitignored. Spring loads it via `spring.config.import`; Docker Compose reads the same file, so the database and the app always agree.

Open Food Facts needs no key, but requires a `User-Agent`; ours is set in `application.yml` under `openfoodfacts.user-agent`.

### Offline vs. live

Spoonacular and the agent each have an offline mode. Both are the default, so a fresh clone runs the whole demo with no API keys:

| Setting in `.env` | Offline (default) | Live |
|---|---|---|
| `SPOONACULAR_MODE` | `fixtures`: recipe searches return responses recorded in `src/main/resources/spoonacular-fixtures/`. Every search returns the same demo recipes, whatever the pantry. | `live`: needs `SPOONACULAR_API_KEY` |
| `AGENT_MODE` | `recorded`: returns `src/main/resources/agent-recordings/default.txt` | `live`: needs `ANTHROPIC_API_KEY` |

The startup log says which mode each one is in (`Spoonacular mode: ...`, `Agent mode: ...`).

Barcode scanning (Open Food Facts) has no offline mode, so `demo-data.sh` still needs network.

To re-record the Spoonacular fixtures (for example, after changing the demo profile or pantry), put your key in `.env` and run `./scripts/capture-fixtures.sh`. It uses about 2 requests of quota.

To re-record the agent reply, set `AGENT_MODE=live` with your key, run `scripts/demo-data.sh`, call `GET /api/profiles/{id}/suggestions`, and save the model's raw JSON (`recipeId`, `reason`, `substitutions` — no titles) as `agent-recordings/default.txt`. The recording is only valid for the fixture recipes and the demo profile's restrictions: the recipe ids it names must be PASS candidates, or `verify()` drops them.

## Project layout

```
src/main/java/com/pantryscan/
  model/                 PantryItem, UserProfile, Recipe, Allergen, Restriction, SafetyVerdict...
                         plain Java, no framework imports, all the domain rules
  repository/            UserProfileRepository, PantryItemRepository — hand-written SQL
  service/
    openfoodfacts/       OpenFoodFactsClient + mapper: barcode → PantryItem
    safety/              SafetyChecker: item or recipe × profile → verdict with reasons
    nutrition/           NutritionalScorer with Nutri-Score 2023 behind ScoringStandard
    profile/             UserProfileService: create/get/rename/updatePreferences/delete
  web/                   ProfileController, PantryController (Thymeleaf, post-redirect-get)
src/main/resources/
  application.yml        datasource, Flyway, Open Food Facts, actuator
  templates/             profiles.html, profile.html, pantry.html
  db/migration/          Flyway SQL — V1 creates user_profile, pantry_item, recipe
src/test/java/           mirrors main; see Tests
scripts/demo-data.sh     seeds a demo profile + pantry through the real forms
docs/architecture.md     layers, the dependency rule, how allergen checking works
docker-compose.yml       PostgreSQL
.github/workflows/       ci.yml (mvn verify on every PR), Trello sync
```

## Database

Flyway owns the schema. To change it, add `src/main/resources/db/migration/V<n>__<description>.sql` (two underscores). It runs on the next app start and is recorded in `flyway_schema_history`. Never edit an applied migration; add a new one.

```bash
docker compose exec db psql -U pantryscan -d pantryscan   # SQL shell
docker compose down                                       # stop, keep data
docker compose down -v                                    # stop, wipe data
```

## Tests

```bash
mvn test      # everything (needs Docker for the repository/service tests)
mvn verify    # tests + runnable jar — what CI runs
```

Three kinds: plain JUnit for the model, safety checker and Nutri-Score; `@WebMvcTest` for the controllers with services mocked; Testcontainers (throwaway Postgres, never your compose DB) for repositories and `UserProfileService`. `OpenFoodFactsClientTest` uses `MockRestServiceServer` with a real captured response, so the suite never hits the network.

## Workflow

1. Branch from `staging`: `git checkout -b feat/<issue#>-short-name staging`
2. PR into `staging`. CI must pass; the other teammate reviews. Squash-merge.
3. `staging` → `main` at milestone checkpoints, tagged.

Start every branch from `staging`, not from a merged feature branch — squash merges make git think the old commits are still unmerged.

## AI-assisted development

We used AI coding assistants (such as Claude Code) inside the repo. The assistant could suggest and write code, but we stayed in control: nothing was committed, pushed or deleted without our approval, major changes were proposed as a plan before any code was written, and we ran the tests ourselves.

**What we used it for**
- **Generating code** for one issue at a time, each on its own feature branch
- **Generating tests**, including follow-up tests for edge cases we found while reviewing
- **Refactoring**: reworking drafted code that didn't match our milestone requirements
- **Explaining code**: asking about specific lines and edge cases we weren't sure of

**Example of AI-assisted work:** the safety checker (PR #38), including the false-friend masks ("eggplant" isn't egg, "coconut milk" isn't milk).

**How we reviewed and tested it (safety checker example)**
1. **Read every diff** before committing.
2. **Ran it ourselves**: the app and the tests. We checked that the tests asserted the right things, not just that they were green.
3. **Questioned the results**: what if the ingredient list is empty? "Eggplant" vs. egg? Accented text? Could the same word formatted differently ("Jalapeño" vs. "jalapeno") be treated as two different ingredients?
4. **Closed the gaps**: when an edge case had no test, we added one or had the coding assistant draft one, then ran the suite again.
5. **Peer review and CI**: the other teammate reviewed every PR, and CI ran tests before anything merged.1

## Credits

Product data from [Open Food Facts](https://world.openfoodfacts.org/), © Open Food Facts contributors, [ODbL](https://opendatacommons.org/licenses/odbl/1-0/). Nutri-Score thresholds from the 2023 algorithm published by Santé publique France.

Recipe search by [Spoonacular](https://spoonacular.com/food-api). The ten recipes in `src/main/resources/spoonacular-fixtures/` are recorded API responses kept for the offline demo; each file carries its own `sourceName`, `sourceUrl` and `license` (Foodista CC BY 3.0, Afrolems CC BY 4.0, one under Spoonacular's terms). Recipe images are served from Spoonacular's CDN.

Fonts: Bebas Neue and Poppins, SIL Open Font License 1.1 — see `src/main/resources/static/fonts/LICENSE-OFL.txt`.

Brian Lopez and Justin Wong · University of San Francisco, 2026