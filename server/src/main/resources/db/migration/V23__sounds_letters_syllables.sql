-- Sounds, letters and syllables (docs/game-generation-contract.md, section 6): seven generated-only games from the
-- specialists' sheets, and hard (blue) / soft (green) consonants are back in PHONETICS at levels 2 and 3.
ALTER TABLE content_exercises DROP CONSTRAINT IF EXISTS chk_content_exercises_type;
ALTER TABLE content_exercises ADD CONSTRAINT chk_content_exercises_type
    CHECK (activity_type IN (
        'SINGLE_CHOICE', 'WHITEBOARD', 'ODD_ONE', 'REMEMBER', 'MEMORY', 'SORT', 'WORD_BUILD', 'MAZE',
        'POP', 'SYLLABLES', 'SHADOW', 'COUNT', 'MATH', 'PAIRS', 'PARTS', 'TYPE_WORD',
        'PHONETICS', 'LABEL_SCENE', 'BASKET', 'CATEGORY_HOUSE', 'MISSING', 'PARKING', 'ARROWS', 'HEIGHTS',
        'CLOCK', 'SEQUENCE', 'DIRECTIONS', 'GRID_MATH', 'FIRST_SOUND', 'INSERT_LETTER', 'SPLIT_CHOICE', 'SPLIT_WORD',
        'FIND_WORDS', 'SORT_LETTERS', 'SAY_WORD'
    ));

UPDATE content_exercises
SET title = 'Раскрась звуки: твёрдые и мягкие', instruction_text = 'Гласные — красным, твёрдые — синим, мягкие — зелёным', updated_at = NOW()
WHERE id = '00000000-0000-0000-0000-000000000742' AND ownership = 'SYSTEM' AND activity_type = 'PHONETICS';

UPDATE content_exercises
SET instruction_text = 'Гласные — красным, твёрдые — синим, мягкие — зелёным', updated_at = NOW()
WHERE id = '00000000-0000-0000-0000-000000000743' AND ownership = 'SYSTEM' AND activity_type = 'PHONETICS';

-- Centre copies that kept the standard two-colour wording; a text the centre wrote itself stays as it is.
UPDATE content_exercises
SET instruction_text = 'Гласные — красным, твёрдые — синим, мягкие — зелёным', updated_at = NOW()
WHERE ownership = 'CENTER' AND activity_type = 'PHONETICS' AND instruction_text = 'Гласные раскрась красным, согласные — синим'
  AND game_config ->> 'level' IN ('2', '3');

INSERT INTO content_exercises (id, legacy_key, center_id, ownership, activity_type, title, instruction_text, local_audio_asset_key, status, created_at, updated_at, game_config) VALUES
 ('00000000-0000-0000-0000-000000001201',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: Б или П','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"groupLabels":["Б","П"],"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001202',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: В или Ф','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"groupLabels":["В","Ф"],"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001203',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: Г или К','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"groupLabels":["Г","К"],"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001204',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: Д или Т','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"groupLabels":["Д","Т"],"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001205',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: Ж или Ш','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"groupLabels":["Ж","Ш"],"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001206',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: З или Ц','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"groupLabels":["З","Ц"],"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001211',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: разные буквы','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001212',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: похожие буквы','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001213',NULL,NULL,'SYSTEM','FIRST_SOUND','Первый звук: четыре буквы','С какого звука начинается слово?',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001221',NULL,NULL,'SYSTEM','SPLIT_CHOICE','Где слоги? Два слога','Найди, где слово разделено на слоги правильно',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001222',NULL,NULL,'SYSTEM','SPLIT_CHOICE','Где слоги? Три слога','Найди, где слово разделено на слоги правильно',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001223',NULL,NULL,'SYSTEM','SPLIT_CHOICE','Где слоги? Разные слова','Найди, где слово разделено на слоги правильно',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001231',NULL,NULL,'SYSTEM','SPLIT_WORD','Раздели слово: два слога','Раздели слово на слоги: нажимай между буквами',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001232',NULL,NULL,'SYSTEM','SPLIT_WORD','Раздели слово: три слога','Раздели слово на слоги: нажимай между буквами',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001233',NULL,NULL,'SYSTEM','SPLIT_WORD','Раздели слово: длинные слова','Раздели слово на слоги: нажимай между буквами',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001241',NULL,NULL,'SYSTEM','SAY_WORD','Придумай слово: два слога','Придумай слово и скажи его вслух',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001242',NULL,NULL,'SYSTEM','SAY_WORD','Придумай слово: три слога','Придумай слово и скажи его вслух',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001243',NULL,NULL,'SYSTEM','SAY_WORD','Придумай слово с Ь или Ъ','Придумай слово и скажи его вслух',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001251',NULL,NULL,'SYSTEM','INSERT_LETTER','Вставь букву: Е или Ё','Какая буква пропущена?',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001252',NULL,NULL,'SYSTEM','INSERT_LETTER','Вставь букву: Ь или Ъ','Какая буква пропущена?',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001253',NULL,NULL,'SYSTEM','INSERT_LETTER','Вставь букву: Ь, Ъ, Е, Ё','Какая буква пропущена?',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001261',NULL,NULL,'SYSTEM','FIND_WORDS','Найди слова с Ь или Ъ','Найди все слова с этой буквой',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001262',NULL,NULL,'SYSTEM','FIND_WORDS','Найди слова с Ь или Ъ: восемь слов','Найди все слова с этой буквой',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001263',NULL,NULL,'SYSTEM','FIND_WORDS','Найди слова с Ь или Ъ: девять слов','Найди все слова с этой буквой',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb),
 ('00000000-0000-0000-0000-000000001271',NULL,NULL,'SYSTEM','SORT_LETTERS','Буквы по корзинам: Е и Ё','Разложи слова по корзинам: смотри на выделенную букву',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":1}'::jsonb),
 ('00000000-0000-0000-0000-000000001272',NULL,NULL,'SYSTEM','SORT_LETTERS','Буквы по корзинам: Ь и Ъ','Разложи слова по корзинам: смотри на выделенную букву',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":2}'::jsonb),
 ('00000000-0000-0000-0000-000000001273',NULL,NULL,'SYSTEM','SORT_LETTERS','Буквы по корзинам: Ь, Ъ, Е, Ё','Разложи слова по корзинам: смотри на выделенную букву',NULL,'ACTIVE',NOW(),NOW(),'{"generate":true,"level":3}'::jsonb)
ON CONFLICT (id) DO NOTHING;

INSERT INTO lesson_templates (id, center_id, ownership, name, description, status, created_at, updated_at) VALUES
 ('00000000-0000-0000-0000-000000000911',NULL,'SYSTEM','Первый звук','С какого звука начинается слово: шесть пар похожих букв','ACTIVE',NOW(),NOW()),
 ('00000000-0000-0000-0000-000000000912',NULL,'SYSTEM','Слоги','Находим слоги, делим слова и придумываем свои','ACTIVE',NOW(),NOW()),
 ('00000000-0000-0000-0000-000000000913',NULL,'SYSTEM','Правописание','Мягкий и твёрдый знаки, буквы Е и Ё','ACTIVE',NOW(),NOW())
ON CONFLICT (id) DO NOTHING;

INSERT INTO lesson_template_items (id, template_id, exercise_id, position) VALUES
 ('00000000-0000-0000-0000-000000001301','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001211',1),
 ('00000000-0000-0000-0000-000000001302','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001201',2),
 ('00000000-0000-0000-0000-000000001303','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001202',3),
 ('00000000-0000-0000-0000-000000001304','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001203',4),
 ('00000000-0000-0000-0000-000000001305','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001204',5),
 ('00000000-0000-0000-0000-000000001306','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001205',6),
 ('00000000-0000-0000-0000-000000001307','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001206',7),
 ('00000000-0000-0000-0000-000000001308','00000000-0000-0000-0000-000000000911','00000000-0000-0000-0000-000000001213',8),
 ('00000000-0000-0000-0000-000000001321','00000000-0000-0000-0000-000000000912','00000000-0000-0000-0000-000000001221',1),
 ('00000000-0000-0000-0000-000000001322','00000000-0000-0000-0000-000000000912','00000000-0000-0000-0000-000000001231',2),
 ('00000000-0000-0000-0000-000000001323','00000000-0000-0000-0000-000000000912','00000000-0000-0000-0000-000000001241',3),
 ('00000000-0000-0000-0000-000000001324','00000000-0000-0000-0000-000000000912','00000000-0000-0000-0000-000000001222',4),
 ('00000000-0000-0000-0000-000000001325','00000000-0000-0000-0000-000000000912','00000000-0000-0000-0000-000000001232',5),
 ('00000000-0000-0000-0000-000000001326','00000000-0000-0000-0000-000000000912','00000000-0000-0000-0000-000000001242',6),
 ('00000000-0000-0000-0000-000000001341','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001252',1),
 ('00000000-0000-0000-0000-000000001342','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001261',2),
 ('00000000-0000-0000-0000-000000001343','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001272',3),
 ('00000000-0000-0000-0000-000000001344','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001251',4),
 ('00000000-0000-0000-0000-000000001345','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001271',5),
 ('00000000-0000-0000-0000-000000001346','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001253',6),
 ('00000000-0000-0000-0000-000000001347','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001262',7),
 ('00000000-0000-0000-0000-000000001348','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001273',8),
 ('00000000-0000-0000-0000-000000001349','00000000-0000-0000-0000-000000000913','00000000-0000-0000-0000-000000001243',9)
ON CONFLICT DO NOTHING;

-- Default skills of the new games (activityTypes in resources/skills/ablls_catalog.json; SkillCatalogTest keeps them in step).
INSERT INTO content_exercise_skills (exercise_id, skill_id)
SELECT e.id, s.id
FROM content_exercises e
JOIN (VALUES
    ('FIRST_SOUND', 1317),
    ('FIRST_SOUND', 935),
    ('INSERT_LETTER', 1321),
    ('SPLIT_CHOICE', 1323),
    ('SPLIT_CHOICE', 1320),
    ('SPLIT_WORD', 1323),
    ('FIND_WORDS', 1317),
    ('FIND_WORDS', 1321),
    ('SORT_LETTERS', 1317),
    ('SORT_LETTERS', 935),
    ('SAY_WORD', 951)
) AS m(activity_type, external_id) ON m.activity_type = e.activity_type
JOIN skills s ON s.external_id = m.external_id
WHERE e.ownership = 'SYSTEM'
ON CONFLICT DO NOTHING;
