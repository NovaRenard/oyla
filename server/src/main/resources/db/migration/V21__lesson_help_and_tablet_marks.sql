-- How the child answered: on their own, after a prompt (on the tablet or in words), or with the specialist's hand.
ALTER TABLE attempts ADD COLUMN help_level VARCHAR(8) NOT NULL DEFAULT 'SELF';
ALTER TABLE attempts ADD CONSTRAINT chk_attempts_help_level CHECK (help_level IN ('SELF', 'PROMPT', 'HAND'));

-- Lessons saved on the specialist tablet keep the difficulty of their generated games.
ALTER TABLE lesson_template_items ADD COLUMN level SMALLINT NULL;
ALTER TABLE lesson_template_items ADD CONSTRAINT chk_lesson_template_items_level CHECK (level IS NULL OR level BETWEEN 1 AND 3);

-- Marks the specialist confirms on the tablet after a lesson: no web user stands behind them, the lesson does.
ALTER TABLE child_skill_assessments ALTER COLUMN created_by_user_id DROP NOT NULL;
ALTER TABLE child_skill_assessments ADD COLUMN session_id UUID NULL REFERENCES sessions(id);
ALTER TABLE child_skill_assessments ADD CONSTRAINT chk_child_skill_assessments_author CHECK (created_by_user_id IS NOT NULL OR session_id IS NOT NULL);
CREATE UNIQUE INDEX uq_child_skill_assessments_session ON child_skill_assessments(session_id) WHERE session_id IS NOT NULL;

-- Who put a lesson together on the tablet: the specialist may change or remove only their own.
ALTER TABLE lesson_templates ADD COLUMN author_specialist_id UUID NULL REFERENCES specialists(id);
