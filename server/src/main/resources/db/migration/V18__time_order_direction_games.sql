-- Five generated-only games (docs/game-generation-contract.md, section 5): HEIGHTS «Кто выше?», CLOCK «Который час?»,
-- SEQUENCE «Распорядок дня», DIRECTIONS «Куда едет машина?» and GRID_MATH «Сложи узоры». Every lesson draws a fresh
-- variant; game_config holds only the level (and the GRID_MATH operator). Mirrored in InMemoryContentRepository.
ALTER TABLE content_exercises DROP CONSTRAINT IF EXISTS chk_content_exercises_type;
ALTER TABLE content_exercises ADD CONSTRAINT chk_content_exercises_type
    CHECK (activity_type IN ('SINGLE_CHOICE', 'WHITEBOARD', 'ODD_ONE', 'REMEMBER', 'MEMORY', 'SORT', 'WORD_BUILD', 'MAZE', 'POP', 'SYLLABLES', 'SHADOW', 'COUNT', 'MATH', 'PAIRS', 'PARTS', 'TYPE_WORD', 'PHONETICS', 'LABEL_SCENE', 'BASKET', 'CATEGORY_HOUSE', 'MISSING', 'PARKING', 'ARROWS', 'HEIGHTS', 'CLOCK', 'SEQUENCE', 'DIRECTIONS', 'GRID_MATH'));

INSERT INTO content_exercises (id, legacy_key, center_id, ownership, activity_type, title, instruction_text, local_audio_asset_key, status, created_at, updated_at, game_config)
VALUES
 ('00000000-0000-0000-0000-000000001001',NULL,NULL,'SYSTEM','HEIGHTS','Кто выше? (1)','Найди самого низкого, а потом самого высокого',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001002',NULL,NULL,'SYSTEM','HEIGHTS','Кто выше? (2)','Найди самого низкого, а потом самого высокого',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001003',NULL,NULL,'SYSTEM','HEIGHTS','Кто выше? (3)','Найди самого низкого, а потом самого высокого',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001011',NULL,NULL,'SYSTEM','CLOCK','Который час? Целые часы','Посмотри на часы и выбери, который час',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001012',NULL,NULL,'SYSTEM','CLOCK','Который час? Четверти часа','Посмотри на часы и выбери, который час',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001013',NULL,NULL,'SYSTEM','CLOCK','Который час? Каждые 5 минут','Посмотри на часы и выбери, который час',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001021',NULL,NULL,'SYSTEM','SEQUENCE','Распорядок дня','Расставь карточки по порядку: от утра до ночи',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001022',NULL,NULL,'SYSTEM','SEQUENCE','Распорядок дня: четыре дела','Расставь карточки по порядку: от утра до ночи',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001023',NULL,NULL,'SYSTEM','SEQUENCE','Распорядок дня: пять дел','Расставь карточки по порядку: посмотри на время',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001031',NULL,NULL,'SYSTEM','DIRECTIONS','Куда едет машина?','Соедини каждую стрелку с машиной, которая едет туда же',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001032',NULL,NULL,'SYSTEM','DIRECTIONS','Куда едет машина: шесть машин','Соедини каждую стрелку с машиной, которая едет туда же',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001033',NULL,NULL,'SYSTEM','DIRECTIONS','Куда едет машина: все стороны','Соедини каждую стрелку с машиной, которая едет туда же',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001041',NULL,NULL,'SYSTEM','GRID_MATH','Сложи узоры','Сложи два узора и закрась клетки ответа',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1,"mathOp":"+"}'::jsonb),
 ('00000000-0000-0000-0000-000000001042',NULL,NULL,'SYSTEM','GRID_MATH','Сложи и вычти узоры','Сложи или вычти узоры и закрась клетки ответа',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2,"mathOp":"±"}'::jsonb),
 ('00000000-0000-0000-0000-000000001043',NULL,NULL,'SYSTEM','GRID_MATH','Узоры 4×4: сложи и вычти','Сложи или вычти узоры и закрась клетки ответа',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3,"mathOp":"±"}'::jsonb)
ON CONFLICT (id) DO NOTHING;

INSERT INTO lesson_templates (id, center_id, ownership, name, description, status, created_at, updated_at)
VALUES
 ('00000000-0000-0000-0000-000000000910',NULL,'SYSTEM','Время, порядок, направления','Кто выше, часы, распорядок дня, машины со стрелками и узоры','ACTIVE',NOW(),NOW())
ON CONFLICT (id) DO NOTHING;

-- Level 1 of every game first, then level 2, then level 3.
INSERT INTO lesson_template_items (id, template_id, exercise_id, position)
VALUES
 ('00000000-0000-0000-0000-000000001101','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001001',1),
 ('00000000-0000-0000-0000-000000001102','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001011',2),
 ('00000000-0000-0000-0000-000000001103','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001021',3),
 ('00000000-0000-0000-0000-000000001104','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001031',4),
 ('00000000-0000-0000-0000-000000001105','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001041',5),
 ('00000000-0000-0000-0000-000000001106','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001002',6),
 ('00000000-0000-0000-0000-000000001107','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001012',7),
 ('00000000-0000-0000-0000-000000001108','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001022',8),
 ('00000000-0000-0000-0000-000000001109','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001032',9),
 ('00000000-0000-0000-0000-000000001110','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001042',10),
 ('00000000-0000-0000-0000-000000001111','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001003',11),
 ('00000000-0000-0000-0000-000000001112','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001013',12),
 ('00000000-0000-0000-0000-000000001113','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001023',13),
 ('00000000-0000-0000-0000-000000001114','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001033',14),
 ('00000000-0000-0000-0000-000000001115','00000000-0000-0000-0000-000000000910','00000000-0000-0000-0000-000000001043',15)
ON CONFLICT DO NOTHING;

-- Default skills of the new game types (SystemSkillCatalog.skillsByActivityType).
INSERT INTO content_exercise_skills (exercise_id, skill_id)
SELECT e.id, m.skill_id FROM content_exercises e
JOIN (VALUES
    ('HEIGHTS', '0ea5e904-8b0a-594a-a7c7-34efcc92408a'::uuid),
    ('HEIGHTS', '695d9c2e-1653-5fd1-82ba-9aa2102bb4b1'::uuid),
    ('CLOCK', '667c4321-c4f4-5463-ba23-af6bbbc18223'::uuid),
    ('CLOCK', 'c234ca7c-566a-5b83-a168-34b88bd3121b'::uuid),
    ('SEQUENCE', '487d25a2-0deb-5a0d-874a-a82e9ea5a93c'::uuid),
    ('SEQUENCE', '4a2474fc-63bd-5c5c-9e21-bb4bdc48031d'::uuid),
    ('DIRECTIONS', '01b2b0f2-6edd-526f-a587-3ab3fbce5c42'::uuid),
    ('DIRECTIONS', 'e5ff2519-3ca1-5dfc-bac1-45cf333453ee'::uuid),
    ('GRID_MATH', 'b0454e5c-d33c-514e-969c-9fa5f9a5df1f'::uuid),
    ('GRID_MATH', '01b2b0f2-6edd-526f-a587-3ab3fbce5c42'::uuid)
) AS m(activity_type, skill_id) ON m.activity_type = e.activity_type
WHERE e.ownership = 'SYSTEM'
ON CONFLICT DO NOTHING;
