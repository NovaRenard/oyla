-- The specialist can now insert exercises into a running lesson and build a lesson of repeated games,
-- so a plan may grow past the 30 template items. Positions are shifted through a +1000 offset while
-- inserting, which keeps (session_id, position) unique at every step.
ALTER TABLE session_exercises DROP CONSTRAINT IF EXISTS chk_session_exercises_position;
ALTER TABLE session_exercises ADD CONSTRAINT chk_session_exercises_position CHECK (position BETWEEN 1 AND 2000);
