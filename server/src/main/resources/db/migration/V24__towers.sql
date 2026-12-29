-- «Собери башенки» (docs/game-generation-contract.md, section 6.6): as many bricks on a plate as its digit says.
ALTER TABLE content_exercises DROP CONSTRAINT IF EXISTS chk_content_exercises_type;
ALTER TABLE content_exercises ADD CONSTRAINT chk_content_exercises_type
    CHECK (activity_type IN (
        'SINGLE_CHOICE', 'WHITEBOARD', 'ODD_ONE', 'REMEMBER', 'MEMORY', 'SORT', 'WORD_BUILD', 'MAZE',
        'POP', 'SYLLABLES', 'SHADOW', 'COUNT', 'MATH', 'PAIRS', 'PARTS', 'TYPE_WORD',
        'PHONETICS', 'LABEL_SCENE', 'BASKET', 'CATEGORY_HOUSE', 'MISSING', 'PARKING', 'ARROWS', 'HEIGHTS',
        'CLOCK', 'SEQUENCE', 'DIRECTIONS', 'GRID_MATH', 'FIRST_SOUND', 'INSERT_LETTER', 'SPLIT_CHOICE', 'SPLIT_WORD',
        'FIND_WORDS', 'SORT_LETTERS', 'SAY_WORD', 'TOWERS'
    ));

INSERT INTO content_exercises (id, legacy_key, center_id, ownership, activity_type, title, instruction_text, local_audio_asset_key, status, created_at, updated_at, game_config) VALUES
 ('00000000-0000-0000-0000-000000001401',NULL,NULL,'SYSTEM','TOWERS','Собери башенки: от 1 до 3','Поставь столько кубиков, сколько показывает цифра',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001402',NULL,NULL,'SYSTEM','TOWERS','Собери башенки: от 1 до 5','Поставь столько кубиков, сколько показывает цифра',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001403',NULL,NULL,'SYSTEM','TOWERS','Собери башенки: до 10','Поставь столько кубиков, сколько показывает цифра',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb)
ON CONFLICT (id) DO NOTHING;

-- The end of the SYSTEM template «Математика» (V14 filled positions 1..7).
INSERT INTO lesson_template_items (id, template_id, exercise_id, position) VALUES
 ('00000000-0000-0000-0000-000000000968','00000000-0000-0000-0000-000000000906','00000000-0000-0000-0000-000000001401',8),
 ('00000000-0000-0000-0000-000000000969','00000000-0000-0000-0000-000000000906','00000000-0000-0000-0000-000000001402',9),
 ('00000000-0000-0000-0000-000000000970','00000000-0000-0000-0000-000000000906','00000000-0000-0000-0000-000000001403',10)
ON CONFLICT DO NOTHING;

-- Default skills of the new game (activityTypes in resources/skills/ablls_catalog.json; SkillCatalogTest keeps them in step).
INSERT INTO content_exercise_skills (exercise_id, skill_id)
SELECT e.id, s.id
FROM content_exercises e
JOIN (VALUES
    ('TOWERS', 861),
    ('TOWERS', 406)
) AS m(activity_type, external_id) ON m.activity_type = e.activity_type
JOIN skills s ON s.external_id = m.external_id
WHERE e.ownership = 'SYSTEM'
ON CONFLICT DO NOTHING;
