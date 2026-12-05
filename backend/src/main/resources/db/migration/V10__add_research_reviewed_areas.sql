-- Research checklist progress, previously browser-only. Comma-separated ResearchArea names.
ALTER TABLE company_visits ADD COLUMN reviewed_areas VARCHAR(120) NOT NULL DEFAULT '';
