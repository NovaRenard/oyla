-- PHONETICS: only vowel (red) / consonant (blue) at every level; hard/soft (green) is gone.
UPDATE content_exercises
SET title = 'Раскрась звуки: слова подлиннее', instruction_text = 'Гласные раскрась красным, согласные — синим', updated_at = NOW()
WHERE id = '00000000-0000-0000-0000-000000000742' AND ownership = 'SYSTEM' AND activity_type = 'PHONETICS';

UPDATE content_exercises
SET instruction_text = 'Гласные раскрась красным, согласные — синим', updated_at = NOW()
WHERE id = '00000000-0000-0000-0000-000000000743' AND ownership = 'SYSTEM' AND activity_type = 'PHONETICS';

-- Centre copies that kept the old three-colour wording.
UPDATE content_exercises
SET instruction_text = 'Гласные раскрась красным, согласные — синим', updated_at = NOW()
WHERE activity_type = 'PHONETICS' AND instruction_text = 'Гласные — красным, твёрдые — синим, мягкие — зелёным';
