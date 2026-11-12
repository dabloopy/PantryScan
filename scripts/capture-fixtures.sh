#!/usr/bin/env bash
# Records live Spoonacular responses as the offline demo fixtures
# (spoonacular.mode=fixtures, served by FixtureSpoonacularClient).
#
#   ./scripts/capture-fixtures.sh
#
# Needs SPOONACULAR_API_KEY in .env. Costs 2 requests' worth of quota: one
# search, one informationBulk for every result.
#
# The search uses the same parameters SpoonacularClient sends for the demo
# profile in scripts/demo-data.sh (MILK allergy + NUT_FREE -> dairy, peanut,
# tree nut) and its pantry (Nutella, Rice; see INGREDIENTS). Override with
# INGREDIENTS=... or INTOLERANCES=... if the demo changes.
#
# Writes src/main/resources/spoonacular-fixtures/search.json and one
# recipe-{id}.json per result. Old recipe-*.json files are removed first so
# no stale recipe outlives a re-capture.
set -euo pipefail

cd "$(dirname "$0")/.."

# Read only the key from .env rather than sourcing it: Spring and Docker
# Compose accept lines like "KEY= value" that bash would try to execute.
# Surrounding spaces and quotes are trimmed. A key already in the shell wins.
if [[ -z "${SPOONACULAR_API_KEY:-}" && -f .env ]]; then
    SPOONACULAR_API_KEY="$(sed -n 's/^[[:space:]]*SPOONACULAR_API_KEY[[:space:]]*=[[:space:]]*//p' .env \
        | tail -n 1 | sed -e 's/[[:space:]]*$//' -e 's/^["'\'']//' -e 's/["'\'']$//')"
fi
if [[ -z "${SPOONACULAR_API_KEY:-}" ]]; then
    echo "SPOONACULAR_API_KEY is empty. Put it in .env first." >&2
    exit 1
fi

BASE="https://api.spoonacular.com"
OUT="src/main/resources/spoonacular-fixtures"
# Not "Nutella,Rice": RecipeSearchService drops pantry items that already
# break the profile (Nutella has milk) and lowercases the rest, so the app's
# real query for the demo pantry is just this.
INGREDIENTS="${INGREDIENTS:-rice}"
INTOLERANCES="${INTOLERANCES:-dairy,peanut,tree nut}"

mkdir -p "$OUT"
rm -f "$OUT"/recipe-*.json

# Key goes in a header, never the URL, same as SpoonacularClient.
get() {
    curl -sS --fail-with-body -G -H "x-api-key: $SPOONACULAR_API_KEY" "$@"
}

# 1. The search: same parameters as SpoonacularClient.searchByIngredients.
get "$BASE/recipes/complexSearch" \
    --data-urlencode "includeIngredients=$INGREDIENTS" \
    --data-urlencode "fillIngredients=true" \
    --data-urlencode "addRecipeInformation=true" \
    --data-urlencode "sort=min-missing-ingredients" \
    --data-urlencode "number=10" \
    --data-urlencode "intolerances=$INTOLERANCES" \
    > "$OUT/search.json"

ids="$(python3 -I -c 'import json,sys; print(",".join(str(r["id"]) for r in json.load(open(sys.argv[1]))["results"]))' "$OUT/search.json")"
if [[ -z "$ids" ]]; then
    echo "Search returned no recipes. Try different INGREDIENTS." >&2
    exit 1
fi
echo "Search: recipes $ids"

# 2. Every result's details in one request, split into recipe-{id}.json.
get "$BASE/recipes/informationBulk" \
    --data-urlencode "ids=$ids" \
    --data-urlencode "includeNutrition=false" \
    | python3 -I -c '
import json, sys
out = sys.argv[1]
for recipe in json.load(sys.stdin):
    rid, title = recipe["id"], recipe.get("title")
    with open(f"{out}/recipe-{rid}.json", "w") as f:
        json.dump(recipe, f, indent=2)
    print(f"  recipe-{rid}.json  {title}")
' "$OUT"

echo
echo "Saved to $OUT. Check that at least one recipe FAILs for the demo profile."
