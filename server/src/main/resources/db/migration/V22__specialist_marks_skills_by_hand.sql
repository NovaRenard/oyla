-- Marks the specialist sets by hand in the child's profile on the tablet: neither a web user nor a lesson stands
-- behind them, the specialist does.
ALTER TABLE child_skill_assessments DROP CONSTRAINT chk_child_skill_assessments_author;
ALTER TABLE child_skill_assessments ADD CONSTRAINT chk_child_skill_assessments_author
    CHECK (created_by_user_id IS NOT NULL OR session_id IS NOT NULL OR specialist_id IS NOT NULL);
