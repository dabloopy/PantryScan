# Architecture

PantryScan as of Sprint 4 (October 2026).
Describes the code as it is, not as planned.

## Layers

```
 ┌─────────────────────────────────────────────────────────────┐
 │  web           ProfileController, PantryController          │  HTTP in, HTML out
 │                Thymeleaf templates                          │  (Thymeleaf) or JSON out
 │                web.api: PantryApiController,                │  (/api). No rules
 │                ApiExceptionHandler, response records        │  live here. ├─────────────────────────────────────────────────────────────┤
 │  service       UserProfileService, PantryService            │  Use cases. Orchestrates
 │                SafetyChecker                                │  model + repository +
 │                NutritionalScorer (Nutri-Score)              │  external clients.
 │                OpenFoodFactsClient + Mapper                 │
 ├─────────────────────────────────────────────────────────────┤
 │  repository    UserProfileRepository, PantryItemRepository  │  Hand-written SQL via
 │                                                             │  JdbcClient. Owns row ↔
 │                                                             │  object mapping.
 ├─────────────────────────────────────────────────────────────┤
 │  model         PantryItem, UserProfile, Recipe, Allergen,   │  Plain Java. Every domain
 │                DietType, Restriction, FoodLabel, Violation, │  rule. Zero framework
 │                SafetyVerdict, NutritionFacts, IngredientText│  imports.
 └─────────────────────────────────────────────────────────────┘
                 PostgreSQL (schema owned by Flyway)        Open Food Facts (HTTPS)
```

Packages map one-to-one: `com.pantryscan.{web,service,repository,model}`.

## The dependency rule

Dependencies point **down** only. `web` may use `service`, `repository` and `model`; `service` may use `repository` and `model`; `repository` may use `model`; `model` uses nothing but the JDK.

What this buys us, concretely:

- The whole `model` package compiles and tests without Spring, a database, or the network. `SafetyCheckerTest` (33 cases) and `NutriScoreStandardTest` are plain JUnit and run in milliseconds.
- Swapping the UI (planned: Thymeleaf → REST + static JS) touches only `web`. Nothing below it knows HTML exists.
- Swapping persistence (we already did once: JPA → hand-written JDBC in #30) touches only `repository`. The model classes didn't change except to gain an `id` field.
- An external data source is just another `service` client. Open Food Facts is the first; Spoonacular (recipes) will be the second.

Both controllers go through a service: `ProfileController` → `UserProfileService`,
`PantryController` → `PantryService`. A controller only translates HTTP (form
fields in, redirect + flash out); the service loads, checks, saves, and throws
`ProfileNotFoundException` / `PantryItemNotFoundException`, which carry
`@ResponseStatus(NOT_FOUND)`. `PantryService.view()` returns one `PantryEntry`
(item, verdict, rating) per row, the shape the JSON API will serialise.

Two places where we bent the rule, both deliberate:

1. `NutritionalScorer` constructs its own `NutriScoreStandard` rather than having Spring inject a list. One standard today; the list exists so a second one is one new class.
2. `SafetyChecker` is a `@Component` in `service`, but all its logic is in `model` (`Restriction.check`, `FoodLabel`, `Allergen.findIn`). It's a thin orchestrator so it can be injected; the rules it applies are framework-free.

## Data

Three tables, created by `V1__create_core_tables.sql`:

| Table | Holds | Notes |
|---|---|---|
| `user_profile` | name, `restrictions JSONB` | restrictions are `[{"kind":"ALLERGEN","value":"MILK"}, ...]` — `Restriction.of(kind, value)` is the inverse |
| `pantry_item` | one row per item, `user_profile_id` FK | `ingredients TEXT[]` keeps label order; `declared_allergens TEXT[]` enum names; `nutrition JSONB` keyed by `Nutrient` name; `ON DELETE CASCADE` from the profile |
| `recipe` | external recipes (`source`, `external_id`) | unused in M1; Spoonacular lands here in M2 |

Ownership is a parameter, not a field: `PantryItemRepository.save(userProfileId, item)`. `PantryItem` doesn't know who owns it, and every call site has to say. `findByIdAndUser` scopes reads the same way so one user can't address another's row.

No ORM. `JdbcClient` + Jackson for the JSONB columns. Flyway is the only thing that ever changes the schema.

## Allergen checking, as it stands

**Input.** A `FoodLabel` — built from a `PantryItem` (name, ingredient text, declared allergens, declared traces) or from a bare recipe line (`ofRecipeIngredient`, name only). `IngredientText.normalise` lowercases, strips accents and unifies apostrophes before any comparison, so "Jalapeño" and "jalapeno" are the same word.

**Rules.** A `UserProfile` holds a set of `Restriction`s of three kinds:

- `ALLERGEN` (hard) — one of the 14 EU-declared allergens. `check()` tries, in order: the label's declared-allergen set; keyword search in the ingredient text via `Allergen.findIn`; a "may contain" phrase in the label; and finally, if the label has no ingredient list at all, `NO_INFO`.
- `DIET` (hard) — `VEGETARIAN`, `VEGAN`, `PESCATARIAN`, `GLUTEN_FREE`, `DAIRY_FREE`, `NUT_FREE`, `KOSHER`, `HALAL`. Meat/animal/gluten/dairy/nut matchers; `KOSHER` and `HALAL` are stored but can't be verified (no certification data) and never fail.
- `DISLIKE` (soft) — free text, normalised on save. Substring match against ingredient text.

**Keyword matching.** Each `Allergen` carries three word lists: `keywords` that reveal it ("parmesan" → milk, "worcestershire" → fish, "soy sauce" → gluten), `falseFriends` that contain a keyword but aren't it ("coconut milk", "eggplant", "buckwheat", "nutmeg"), and `freeFrom` phrases ("dairy-free") that negate a hit. `IngredientMatcher` applies all three. The lists lean towards catching too much: for an allergy, a false positive costs a shrug, a false negative costs a hospital visit.

**Verdict.** `SafetyChecker` runs every rule (sorted, so output is deterministic) and collects every violation, not just the first. Hard violations → `problems`; soft → `warnings`. `SafetyVerdict.status` is `FAIL` if any problem exists, else `PASS`; `summary()` lists each problem with its reason ("contains milk ('parmesan')", "no ingredient list, so peanuts can't be ruled out").

**Unknown ≠ safe.** A scanned product with no ingredient list fails every allergen rule via `NO_INFO`: Open Food Facts had no label text, so we can't vouch for it. Hand-entered items are different — if the user leaves the ingredients blank, `PantryService.addManually` uses the name as the ingredient list, so "Peanuts" still fails a nut-free profile and "Rice" passes. The rule applies to data we fetched, not to what the user typed and vouches for.

**Recipes.** `check(recipe, profile, pantry)` checks each recipe line as a bare `FoodLabel`, and additionally checks any pantry product whose name matches the line (`sameFood`), because the product's label knows more than the recipe text does — "chocolate spread" says nothing, the Nutella label says milk. `sameFood` is deliberately loose (substring either way); Sprint 4 tightens it to whole-word.

**Known gaps (all filed):** `declaredTraces` isn't persisted, so "may contain" is lost after reload; `sameFood` and dislikes match substrings ("butter" ~ "peanut butter", "rice" ~ "licorice").

## Nutrition scoring

`NutritionalScorer` runs every registered `ScoringStandard` over a `NutritionFacts` and returns one `NutritionRating(standard, points, grade)` per standard that could score it. The only standard today is `NutriScoreStandard` (2023 general-foods algorithm, Santé publique France). It returns empty — not zero — when any negative nutrient (energy, sugars, saturated fat, salt) is missing. Verified against Open Food Facts' published grade for Nutella (31 points, E).

## Web

Server-rendered Thymeleaf, three templates, post-redirect-get everywhere, flash attributes for one-shot messages. No login: the profile id in the URL is the user. Unknown ids are 404s: `ProfileNotFoundException` and `PantryItemNotFoundException` both carry `@ResponseStatus(NOT_FOUND)`, so no controller catches anything.

Two web styles coexist during Sprints 4–6. `web` holds the Thymeleaf pages from
Milestone 1. `web.api` holds `@RestController`s returning JSON: `/api/profiles/{id}/pantry`
is the first. Every `/api` error has one shape, `{"status": 404, "message": "..."}`,
produced by `ApiExceptionHandler`, a `@RestControllerAdvice` scoped with
`basePackageClasses` to `web.api` only, so the Thymeleaf controllers keep Boot's default
error page. Response bodies are records in `web.api.response` built from service results;
domain objects never go on the wire. `static/api.js` is the one fetch wrapper the pages use;
it throws an `Error` carrying the server's message on any non-2xx. New pages (recipes,
agent) are built on this API; the pantry and profile pages are converted last, after which the advice scope and the Thymeleaf dependency both go.

## Testing strategy

| Layer | How | Needs |
|---|---|---|
| model, safety, nutrition | plain JUnit | nothing |
| web | `@WebMvcTest`, services mocked, real Thymeleaf rendering | nothing |
| `web.api` | `@WebMvcTest` + `jsonPath`; the advice is picked up by the slice automatically | nothing |
| `PantryService` | plain Mockito: repositories and HTTP client mocked, `SafetyChecker` and `NutritionalScorer` real | nothing |
| repository, `UserProfileService` | `@JdbcTest` + Testcontainers, rolled-back transactions | Docker |
| Open Food Facts client | `@RestClientTest` + `MockRestServiceServer` with a captured real response | nothing |

`mvn verify` runs all of it; CI runs `mvn verify` on every PR. 165 tests after Sprint 4's `PantryService` and API groundwork PRs (150 at M1).

## What's next

- **Sprint 4** — `PantryService` ✓, hand-entered items ✓, API groundwork ✓; remaining: traces V2, atomic profile save, `sameFood` whole-word, `container_name`. REST + JS conversion of the existing pages.
- **Milestone 2** — recipes from Spoonacular into the `recipe` table; "what can I make from my pantry" with missing-ingredient analysis; `SafetyChecker.check(recipe, profile, pantry)` already exists for it.
- **Milestone 3** — an agent that plans meals under the same deterministic safety check. The agent proposes; `SafetyChecker` disposes.