#!/usr/bin/env bash
# Seeds a demo profile and pantry by driving the real web forms.
#
#   docker compose up -d && mvn spring-boot:run     (in another terminal)
#   ./scripts/demo-data.sh
#
# Exercises every Milestone 1 path: create profile, save restrictions, barcode lookup
# against Open Food Facts, manual add. Re-runnable: each run makes a new
# profile, so old demo rows don't interfere.
set -euo pipefail

BASE="${BASE:-http://localhost:8080}"

# Flash messages ride on the HTTP session, which is cookie-only (see
# application.yml), so keep a cookie jar for the whole run.
JAR="$(mktemp)"
trap 'rm -f "$JAR"' EXIT
CURL=(curl -sS -b "$JAR" -c "$JAR")

# POST a form and print the Location the app redirected to.
post() {
    local path="$1"; shift
    "${CURL[@]}" -o /dev/null -w '%{redirect_url}' "$BASE$path" "$@"
}

# 1. Is the app up?
if ! "${CURL[@]}" -o /dev/null --fail "$BASE/actuator/health"; then
    echo "App isn't answering at $BASE. Start it with: mvn spring-boot:run" >&2
    exit 1
fi

# 2. Create a profile. The redirect is /profiles/{id}; keep the id.
profile_url="$(post /profiles --data-urlencode 'name=Demo')"
profile_id="${profile_url##*/}"
echo "Created profile $profile_id"

# 3. Save restrictions: allergic to milk, nut-free diet, dislikes cilantro.
post "/profiles/$profile_id" \
    --data-urlencode 'name=Demo' \
    --data-urlencode 'allergies=MILK' \
    --data-urlencode 'diets=NUT_FREE' \
    --data-urlencode 'dislikes=cilantro' > /dev/null
echo "Saved restrictions: MILK allergy, NUT_FREE, dislikes cilantro"

# 4. Scan Nutella — real Open Food Facts lookup. Contains milk and hazelnuts,
#    so it should show FAIL for this profile.
post "/profiles/$profile_id/pantry/scan" --data-urlencode 'barcode=3017620422003' > /dev/null
echo "Scanned 3017620422003 (Nutella) from Open Food Facts"

# 5. Add something by hand that passes.
post "/profiles/$profile_id/pantry" \
    --data-urlencode 'name=Rice' \
    --data-urlencode 'ingredients=rice' \
    --data-urlencode 'quantity=1' \
    --data-urlencode 'unit=kg' > /dev/null
echo "Added Rice by hand"

# 6. A few more hand-entered items so the agent has something to substitute
#    with. Cucumber, lime and vegetable broth are safe stand-ins for ingredients
#    the fixture recipes are missing. Whole milk is deliberate: it's a tempting
#    swap for "coconut milk", but this profile is allergic to milk, so the
#    agent's re-check must drop it — that's the hard constraint on display.
add_item() {   # name, ingredients, quantity, unit
    post "/profiles/$profile_id/pantry" \
        --data-urlencode "name=$1" \
        --data-urlencode "ingredients=$2" \
        --data-urlencode "quantity=$3" \
        --data-urlencode "unit=$4" > /dev/null
    echo "Added $1 by hand"
}
add_item "Cucumber"        "cucumber"                "2"   "count"
add_item "Lime"            "lime"                    "3"   "count"
add_item "Vegetable broth" "water, vegetables, salt" "1"   "l"
add_item "Whole milk"      "milk"                    "1"   "l"

echo
echo "Open: $BASE/profiles/$profile_id/pantry"