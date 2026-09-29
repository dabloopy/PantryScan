-- V1: the three core tables.
--
-- Flyway runs this once on an empty database and records it in
-- flyway_schema_history. Never edit this file after it has been applied
-- anywhere -- add a V2 instead.
--
-- Shape note: the domain model holds collections inside each object
-- (a PantryItem has a list of ingredients, a set of allergens, a map of
-- nutrients). Rather than a child table per collection, those live in
-- TEXT[] and JSONB columns here, so each domain class maps to exactly one
-- table and one row round-trips in a single statement. TEXT[] preserves
-- order, which matters for ingredients "as listed on the label" and for
-- recipe steps.

-- ---------------------------------------------------------------------------
-- pantry_item: one food in a user's pantry.
-- ---------------------------------------------------------------------------
CREATE TABLE pantry_item (
    -- The domain object has no id of its own; the database assigns one and
    -- the repository hands it back to the caller on save.
    id BIGSERIAL PRIMARY KEY,

    --owner: every pantry read filters on this, therefor index after the table.
    user_profile_id BIGINT NOT NULL REFERENCES user_profile(id) ON DELETE CASCADE,

    name               TEXT NOT NULL,

    -- Null when the item was entered by hand rather than scanned.
    barcode            TEXT,

    -- Ingredients in label order. PantryItem derives its lower-cased
    -- ingredientText from this on construction, so that is not stored.
    ingredients        TEXT[] NOT NULL DEFAULT '{}',

    -- Allergen enum names, e.g. {PEANUTS,MILK}. Stored as text rather than a
    -- Postgres ENUM type so adding a constant to the Java enum does not
    -- require a migration.
    declared_allergens TEXT[] NOT NULL DEFAULT '{}',

    -- Nutrient enum name -> value per 100 g, e.g. {"PROTEIN": 12.0}.
    -- An object with unknown nutrition stores '{}'.
    nutrition          JSONB NOT NULL DEFAULT '{}',

    -- Mirrors the check in PantryItem.setQuantity. The constructor already
    -- rejects negatives; this stops anything that bypasses the model.
    quantity           DOUBLE PRECISION NOT NULL CHECK (quantity >= 0),

    -- "g", "ml", "count"
    unit               TEXT NOT NULL
);

CREATE INDEX pantry_item_user_profile_id_idx ON pantry_item (user_profile_id);

-- ---------------------------------------------------------------------------
-- user_profile: a person and the food rules they have declared.
-- ---------------------------------------------------------------------------
CREATE TABLE user_profile (
    id           BIGSERIAL PRIMARY KEY,

    name         TEXT NOT NULL,

    -- The sealed Restriction hierarchy, flattened to a {kind, value} pair
    -- per rule:
    --   [{"kind":"ALLERGEN","value":"PEANUTS"},
    --    {"kind":"DIET","value":"VEGAN"},
    --    {"kind":"DISLIKE","value":"cilantro"}]
    -- kind is the subtype discriminator; value is an Allergen name, a
    -- DietType name, or the disliked ingredient text. No code reads or
    -- writes this column yet -- the mapping lands with the repositories.
    restrictions JSONB NOT NULL DEFAULT '[]'
);

-- ---------------------------------------------------------------------------
-- recipe: a candidate recipe and how it is labelled.
-- ---------------------------------------------------------------------------
CREATE TABLE recipe (
    id          BIGSERIAL PRIMARY KEY,

    name        TEXT NOT NULL,
    --Origin for the recipe: (Spootacular, '716429' etc)
    --UNIQUE so reimporting the same recipe updates the row instead of duplicating it
    source TEXT NOT NULL ,

    external_id TEXT NOT NULL ,

    UNIQUE (source,external_id),

    -- Recipe's constructor requires at least one ingredient, so no DEFAULT
    -- here: an empty array would be a row the model cannot represent.
    ingredients TEXT[] NOT NULL CHECK (cardinality(ingredients) > 0),

    -- Ordered. A recipe with no steps recorded yet is legal.
    steps       TEXT[] NOT NULL DEFAULT '{}',

    -- Unordered in the model (a Set); array order here is not meaningful.
    tags        TEXT[] NOT NULL DEFAULT '{}'
);
