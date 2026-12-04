-- ABLLS-based skill map: five categories, a system skill catalogue, links from exercises
-- to the skills they train, per-child assessments (0 not acquired, 1 with a prompt, 2 acquired) and goals.
CREATE TABLE skill_categories (
    code VARCHAR(32) PRIMARY KEY,
    letter VARCHAR(4) NOT NULL UNIQUE,
    name VARCHAR(160) NOT NULL,
    sort_order INTEGER NOT NULL
);

CREATE TABLE skills (
    id UUID PRIMARY KEY,
    category_code VARCHAR(32) NOT NULL REFERENCES skill_categories(code) ON DELETE RESTRICT,
    code VARCHAR(16) NOT NULL UNIQUE,
    title VARCHAR(200) NOT NULL,
    sort_order INTEGER NOT NULL,
    CONSTRAINT uq_skills_category_order UNIQUE (category_code, sort_order)
);

CREATE TABLE content_exercise_skills (
    exercise_id UUID NOT NULL REFERENCES content_exercises(id) ON DELETE CASCADE,
    skill_id UUID NOT NULL REFERENCES skills(id) ON DELETE RESTRICT,
    PRIMARY KEY (exercise_id, skill_id)
);
CREATE INDEX idx_content_exercise_skills_skill ON content_exercise_skills(skill_id);

CREATE TABLE child_skill_assessments (
    id UUID PRIMARY KEY,
    center_id UUID NOT NULL REFERENCES centers(id) ON DELETE RESTRICT,
    child_id UUID NOT NULL REFERENCES children(id) ON DELETE RESTRICT,
    assessed_on DATE NOT NULL,
    specialist_id UUID REFERENCES specialists(id) ON DELETE RESTRICT,
    created_by_user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    note VARCHAR(1000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
CREATE INDEX idx_child_skill_assessments_child ON child_skill_assessments(child_id, assessed_on DESC, created_at DESC);

CREATE TABLE child_skill_scores (
    assessment_id UUID NOT NULL REFERENCES child_skill_assessments(id) ON DELETE CASCADE,
    skill_id UUID NOT NULL REFERENCES skills(id) ON DELETE RESTRICT,
    level SMALLINT NOT NULL,
    PRIMARY KEY (assessment_id, skill_id),
    CONSTRAINT chk_child_skill_scores_level CHECK (level BETWEEN 0 AND 2)
);

CREATE TABLE child_skill_goals (
    id UUID PRIMARY KEY,
    center_id UUID NOT NULL REFERENCES centers(id) ON DELETE RESTRICT,
    child_id UUID NOT NULL REFERENCES children(id) ON DELETE RESTRICT,
    skill_id UUID NOT NULL REFERENCES skills(id) ON DELETE RESTRICT,
    status VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    closed_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT chk_child_skill_goals_status CHECK (status IN ('ACTIVE', 'ACHIEVED', 'REMOVED'))
);
CREATE UNIQUE INDEX uq_child_skill_goals_active ON child_skill_goals(child_id, skill_id) WHERE status = 'ACTIVE';

INSERT INTO skill_categories (code, letter, name, sort_order) VALUES
    ('ACADEMIC_READINESS', 'А', 'Академическая готовность', 1),
    ('PLAY_SKILLS', 'И', 'Игровые навыки', 2),
    ('COGNITIVE', 'Л', 'Логические и познавательные процессы', 3),
    ('SENSORY', 'С', 'Сенсорное развитие', 4),
    ('FINE_MOTOR', 'М', 'Мелкая моторика', 5);

INSERT INTO skills (id, category_code, code, title, sort_order) VALUES
    ('0025e4e4-85c5-5bbc-99a7-1922c787d214', 'ACADEMIC_READINESS', 'А1', 'Сидит за столом 5 минут', 1),
    ('be0e947f-1ffe-5a87-99a9-f6d5d275ad75', 'ACADEMIC_READINESS', 'А2', 'Реагирует на «смотри»', 2),
    ('fab348e4-ca00-5de6-874d-15e502d88ab2', 'ACADEMIC_READINESS', 'А3', 'Ждёт своей очереди', 3),
    ('cb70996d-a190-58d9-9a5f-d1d9ffc082f4', 'ACADEMIC_READINESS', 'А4', 'Выполняет простую инструкцию', 4),
    ('e8944910-cee4-5793-8b09-e1e0470bc800', 'ACADEMIC_READINESS', 'А5', 'Работает с карточками', 5),
    ('0524411e-58df-5ae9-9f4a-8e6186433d64', 'ACADEMIC_READINESS', 'А6', 'Называет цвета', 6),
    ('667c4321-c4f4-5463-ba23-af6bbbc18223', 'ACADEMIC_READINESS', 'А7', 'Соотносит цифру и количество до 5', 7),
    ('1e17c033-82c6-542f-8876-cb8cb87598e7', 'ACADEMIC_READINESS', 'А8', 'Узнаёт буквы', 8),
    ('73aadb28-149f-5e96-9679-e0b70095db7c', 'ACADEMIC_READINESS', 'А9', 'Удерживает внимание 10 минут', 9),
    ('27f20d31-e704-5b0c-a666-7eb1a75e88c0', 'ACADEMIC_READINESS', 'А10', 'Доводит задание до конца', 10),
    ('62a2d161-317e-5f90-9a34-cba700f1c9c4', 'ACADEMIC_READINESS', 'А11', 'Просит помощь', 11),
    ('81fef5e7-b5d2-5faf-9654-ee6c59980c0b', 'ACADEMIC_READINESS', 'А12', 'Переключается между заданиями', 12),
    ('b29ad3e3-da99-5c2a-9fa6-496ba838b834', 'ACADEMIC_READINESS', 'А13', 'Делит слова на слоги', 13),
    ('c234ca7c-566a-5b83-a168-34b88bd3121b', 'ACADEMIC_READINESS', 'А14', 'Считает предметы до 10', 14),
    ('4422b688-5084-54e7-bd8d-89d1ca9401d3', 'PLAY_SKILLS', 'И1', 'Играет с игрушкой по назначению', 1),
    ('441bdc66-d00b-5340-9c29-032df12708fb', 'PLAY_SKILLS', 'И2', 'Подражает действиям', 2),
    ('1dd2cf4c-0b23-55c3-99ad-14691a16acd3', 'PLAY_SKILLS', 'И3', 'Строит из кубиков', 3),
    ('b96eb973-2990-5d08-b491-9abd83c03ff4', 'PLAY_SKILLS', 'И4', 'Собирает пазл из 4 частей', 4),
    ('7eb51fe1-919d-50e7-a73e-690eea623063', 'PLAY_SKILLS', 'И5', 'Играет по очереди', 5),
    ('c428a87d-81fb-5fd4-a52b-da3a096ea44e', 'PLAY_SKILLS', 'И6', 'Параллельная игра', 6),
    ('4e18590b-f15f-5a4c-b570-177c28ab10f1', 'PLAY_SKILLS', 'И7', 'Совместная игра', 7),
    ('40e6e057-4078-5739-96d4-4b917e75b402', 'PLAY_SKILLS', 'И8', 'Простая игра с правилами', 8),
    ('1ac6908e-2a7f-5bff-a6c8-4d773dcba960', 'PLAY_SKILLS', 'И9', 'Ролевая игра', 9),
    ('b46c5d9b-4eda-5b03-96e4-949867fc6eea', 'PLAY_SKILLS', 'И10', 'Сюжетная игра', 10),
    ('01b2b0f2-6edd-526f-a587-3ab3fbce5c42', 'COGNITIVE', 'Л1', 'Соотносит одинаковые предметы', 1),
    ('8bebfb63-d52f-5b78-bec9-09cc05afd2d6', 'COGNITIVE', 'Л2', 'Сортирует по цвету', 2),
    ('218d41b3-a75e-52f5-9983-06b62e727bce', 'COGNITIVE', 'Л3', 'Сортирует по форме', 3),
    ('3eb5b91e-3f95-55a4-92fc-0f3606fbeb33', 'COGNITIVE', 'Л4', 'Находит лишнее', 4),
    ('8b54b23e-ed55-5799-b2f5-3d315358064e', 'COGNITIVE', 'Л5', 'Находит пару', 5),
    ('487d25a2-0deb-5a0d-874a-a82e9ea5a93c', 'COGNITIVE', 'Л6', 'Продолжает ряд', 6),
    ('c9e102d1-0663-5a4a-9d11-f17307f9209c', 'COGNITIVE', 'Л7', 'Классифицирует по категориям', 7),
    ('695d9c2e-1653-5fd1-82ba-9aa2102bb4b1', 'COGNITIVE', 'Л8', 'Понимает больше/меньше', 8),
    ('41bd18be-d3af-5d94-8854-ad88de4e2c03', 'COGNITIVE', 'Л9', 'Запоминает 3 предмета', 9),
    ('4a2474fc-63bd-5c5c-9e21-bb4bdc48031d', 'COGNITIVE', 'Л10', 'Причина и следствие', 10),
    ('b0454e5c-d33c-514e-969c-9fa5f9a5df1f', 'COGNITIVE', 'Л11', 'Собирает картинку из частей', 11),
    ('08a6d285-acc4-5c89-b4ba-2076becffc20', 'COGNITIVE', 'Л12', 'Проходит лабиринт', 12),
    ('e5ff2519-3ca1-5dfc-bac1-45cf333453ee', 'SENSORY', 'С1', 'Следит взглядом', 1),
    ('b9358d57-b312-50b3-a48f-4b0a00fd6202', 'SENSORY', 'С2', 'Различает цвета', 2),
    ('41d1b5de-a020-5c18-9040-b5ea51d5fe88', 'SENSORY', 'С3', 'Различает формы', 3),
    ('0ea5e904-8b0a-594a-a7c7-34efcc92408a', 'SENSORY', 'С4', 'Различает размер', 4),
    ('854718ed-eb46-598d-a069-13be490f003c', 'SENSORY', 'С5', 'Различает громко/тихо', 5),
    ('7482e3f6-55bc-53d3-b6e8-a7efe8ccfd4f', 'SENSORY', 'С6', 'Узнаёт звуки животных', 6),
    ('4511f808-68a7-56f6-a0de-4ee5537f535d', 'SENSORY', 'С7', 'Находит источник звука', 7),
    ('04570834-2c61-52cd-8c0b-ee87aa4265a2', 'SENSORY', 'С8', 'Различает текстуры', 8),
    ('7f2b797a-0dd8-58af-9c21-f72f5e4d41c4', 'SENSORY', 'С9', 'Узнаёт предмет на ощупь', 9),
    ('9fcee085-c125-5f3d-98e5-b9dc979f75f7', 'SENSORY', 'С10', 'Переносит новые текстуры', 10),
    ('4f97efa1-b5a6-5fd3-b1dc-4974fe854d47', 'SENSORY', 'С11', 'Различает звуки речи', 11),
    ('b07d394e-cec6-5098-9c8b-7a00c7feb6b7', 'FINE_MOTOR', 'М1', 'Щипковый захват', 1),
    ('eb1b7653-dd12-5c9e-98f9-b6625026db24', 'FINE_MOTOR', 'М2', 'Вкладыши', 2),
    ('720ddc71-659d-5a92-81cc-d645a46bd826', 'FINE_MOTOR', 'М3', 'Держит карандаш', 3),
    ('f833aab5-95e0-53e1-98b5-aab11313055b', 'FINE_MOTOR', 'М4', 'Нанизывает бусины', 4),
    ('6fb72cf6-6d5c-5bec-855b-b468a8b6850b', 'FINE_MOTOR', 'М5', 'Обводит линию', 5),
    ('76b62d51-72de-52dd-bb85-5e01fdd38d5f', 'FINE_MOTOR', 'М6', 'Рисует круг', 6),
    ('1337b171-6f66-545e-881e-1d27389d4845', 'FINE_MOTOR', 'М7', 'Раскрашивает в контуре', 7),
    ('9f3a7a9f-1047-5e28-9b1f-1308c8b94597', 'FINE_MOTOR', 'М8', 'Складывает бумагу', 8),
    ('86601ded-787b-55c4-ac30-869e13a4e742', 'FINE_MOTOR', 'М9', 'Режет ножницами', 9),
    ('78237d0f-ff1d-5f57-bc67-f35fe42cd4ca', 'FINE_MOTOR', 'М10', 'Застёгивает пуговицы', 10);

-- System exercises are tagged by game type; a centre retags its own exercises in the editor.
INSERT INTO content_exercise_skills (exercise_id, skill_id)
SELECT e.id, m.skill_id FROM content_exercises e
JOIN (VALUES
    ('SINGLE_CHOICE', 'cb70996d-a190-58d9-9a5f-d1d9ffc082f4'::uuid),
    ('SINGLE_CHOICE', 'e8944910-cee4-5793-8b09-e1e0470bc800'::uuid),
    ('WHITEBOARD', '6fb72cf6-6d5c-5bec-855b-b468a8b6850b'::uuid),
    ('WHITEBOARD', '1337b171-6f66-545e-881e-1d27389d4845'::uuid),
    ('ODD_ONE', '3eb5b91e-3f95-55a4-92fc-0f3606fbeb33'::uuid),
    ('ODD_ONE', 'c9e102d1-0663-5a4a-9d11-f17307f9209c'::uuid),
    ('REMEMBER', '41bd18be-d3af-5d94-8854-ad88de4e2c03'::uuid),
    ('MEMORY', '8b54b23e-ed55-5799-b2f5-3d315358064e'::uuid),
    ('MEMORY', '41bd18be-d3af-5d94-8854-ad88de4e2c03'::uuid),
    ('SORT', '8bebfb63-d52f-5b78-bec9-09cc05afd2d6'::uuid),
    ('SORT', 'c9e102d1-0663-5a4a-9d11-f17307f9209c'::uuid),
    ('WORD_BUILD', '1e17c033-82c6-542f-8876-cb8cb87598e7'::uuid),
    ('MAZE', '08a6d285-acc4-5c89-b4ba-2076becffc20'::uuid),
    ('MAZE', '6fb72cf6-6d5c-5bec-855b-b468a8b6850b'::uuid),
    ('POP', 'cb70996d-a190-58d9-9a5f-d1d9ffc082f4'::uuid),
    ('POP', 'e5ff2519-3ca1-5dfc-bac1-45cf333453ee'::uuid),
    ('SYLLABLES', 'b29ad3e3-da99-5c2a-9fa6-496ba838b834'::uuid),
    ('SHADOW', '01b2b0f2-6edd-526f-a587-3ab3fbce5c42'::uuid),
    ('SHADOW', '41d1b5de-a020-5c18-9040-b5ea51d5fe88'::uuid),
    ('COUNT', '667c4321-c4f4-5463-ba23-af6bbbc18223'::uuid),
    ('COUNT', 'c234ca7c-566a-5b83-a168-34b88bd3121b'::uuid),
    ('MATH', 'c234ca7c-566a-5b83-a168-34b88bd3121b'::uuid),
    ('PAIRS', '8b54b23e-ed55-5799-b2f5-3d315358064e'::uuid),
    ('PARTS', 'b0454e5c-d33c-514e-969c-9fa5f9a5df1f'::uuid),
    ('TYPE_WORD', '1e17c033-82c6-542f-8876-cb8cb87598e7'::uuid),
    ('PHONETICS', '4f97efa1-b5a6-5fd3-b1dc-4974fe854d47'::uuid),
    ('LABEL_SCENE', 'e8944910-cee4-5793-8b09-e1e0470bc800'::uuid),
    ('LABEL_SCENE', 'c9e102d1-0663-5a4a-9d11-f17307f9209c'::uuid),
    ('BASKET', 'c9e102d1-0663-5a4a-9d11-f17307f9209c'::uuid),
    ('CATEGORY_HOUSE', 'c9e102d1-0663-5a4a-9d11-f17307f9209c'::uuid),
    ('MISSING', '41bd18be-d3af-5d94-8854-ad88de4e2c03'::uuid),
    ('MISSING', '73aadb28-149f-5e96-9679-e0b70095db7c'::uuid),
    ('PARKING', 'b9358d57-b312-50b3-a48f-4b0a00fd6202'::uuid),
    ('PARKING', '01b2b0f2-6edd-526f-a587-3ab3fbce5c42'::uuid),
    ('ARROWS', 'cb70996d-a190-58d9-9a5f-d1d9ffc082f4'::uuid),
    ('ARROWS', '08a6d285-acc4-5c89-b4ba-2076becffc20'::uuid)
) AS m(activity_type, skill_id) ON m.activity_type = e.activity_type
WHERE e.ownership = 'SYSTEM';
