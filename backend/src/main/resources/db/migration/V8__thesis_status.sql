-- Thesis lifecycle becomes a real column instead of a "status" key inside the points JSON.
ALTER TABLE investment_theses ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';

-- The frontend wrote drafts as {"status":"draft",...} (JSON.stringify, no spaces).
UPDATE investment_theses SET status = 'DRAFT' WHERE points LIKE '%"status":"draft"%';

-- A saved thesis whose latest review did not confirm it already needs review.
UPDATE investment_theses t
SET status = 'NEEDS_REVIEW'
WHERE t.status = 'ACTIVE'
  AND (
      SELECT r.verdict
      FROM thesis_reviews r
      WHERE r.thesis_id = t.id
      ORDER BY r.created_at DESC, r.id DESC
      LIMIT 1
  ) IN ('WATCHING', 'INVALIDATED');

ALTER TABLE investment_theses
    ADD CONSTRAINT ck_investment_theses_status CHECK (status IN ('DRAFT', 'ACTIVE', 'NEEDS_REVIEW', 'ARCHIVED'));

CREATE INDEX idx_investment_theses_user_symbol ON investment_theses (user_id, symbol);
