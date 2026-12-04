import uuid, sys
NS = uuid.UUID('6f1c2a4e-9b1d-4c3e-8a7f-0d5e2b9c1a01')
cats = [
 ("ACADEMIC_READINESS","А","Академическая готовность",[
  "Сидит за столом 5 минут","Реагирует на «смотри»","Ждёт своей очереди","Выполняет простую инструкцию","Работает с карточками","Называет цвета","Соотносит цифру и количество до 5","Узнаёт буквы","Удерживает внимание 10 минут","Доводит задание до конца","Просит помощь","Переключается между заданиями","Делит слова на слоги","Считает предметы до 10"]),
 ("PLAY_SKILLS","И","Игровые навыки",[
  "Играет с игрушкой по назначению","Подражает действиям","Строит из кубиков","Собирает пазл из 4 частей","Играет по очереди","Параллельная игра","Совместная игра","Простая игра с правилами","Ролевая игра","Сюжетная игра"]),
 ("COGNITIVE","Л","Логические и познавательные процессы",[
  "Соотносит одинаковые предметы","Сортирует по цвету","Сортирует по форме","Находит лишнее","Находит пару","Продолжает ряд","Классифицирует по категориям","Понимает больше/меньше","Запоминает 3 предмета","Причина и следствие","Собирает картинку из частей","Проходит лабиринт"]),
 ("SENSORY","С","Сенсорное развитие",[
  "Следит взглядом","Различает цвета","Различает формы","Различает размер","Различает громко/тихо","Узнаёт звуки животных","Находит источник звука","Различает текстуры","Узнаёт предмет на ощупь","Переносит новые текстуры","Различает звуки речи"]),
 ("FINE_MOTOR","М","Мелкая моторика",[
  "Щипковый захват","Вкладыши","Держит карандаш","Нанизывает бусины","Обводит линию","Рисует круг","Раскрашивает в контуре","Складывает бумагу","Режет ножницами","Застёгивает пуговицы"]),
]
by_activity = {
 "SINGLE_CHOICE":["А4","А5"], "WHITEBOARD":["М5","М7"], "ODD_ONE":["Л4","Л7"], "REMEMBER":["Л9"], "MEMORY":["Л5","Л9"],
 "SORT":["Л2","Л7"], "WORD_BUILD":["А8"], "MAZE":["Л12","М5"], "POP":["А4","С1"], "SYLLABLES":["А13"], "SHADOW":["Л1","С3"],
 "COUNT":["А7","А14"], "MATH":["А14"], "PAIRS":["Л5"], "PARTS":["Л11"], "TYPE_WORD":["А8"], "PHONETICS":["С11"],
 "LABEL_SCENE":["А5","Л7"], "BASKET":["Л7"], "CATEGORY_HOUSE":["Л7"], "MISSING":["Л9","А9"], "PARKING":["С2","Л1"], "ARROWS":["А4","Л12"],
}
skills=[]
for key,letter,name,titles in cats:
    for i,t in enumerate(titles,1):
        code=f"{letter}{i}"; skills.append((str(uuid.uuid5(NS,code)),key,code,t,i))
ids={s[2]:s[0] for s in skills}
q=lambda v: "'"+v.replace("'","''")+"'"
sql=["-- ABLLS-based skill map: five categories, a system skill catalogue, links from exercises",
"-- to the skills they train, per-child assessments (0 not acquired, 1 with a prompt, 2 acquired) and goals.",
"""CREATE TABLE skill_categories (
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
""",
"INSERT INTO skill_categories (code, letter, name, sort_order) VALUES"]
sql.append(",\n".join(f"    ({q(k)}, {q(l)}, {q(n)}, {i})" for i,(k,l,n,_) in enumerate(cats,1))+";\n")
sql.append("INSERT INTO skills (id, category_code, code, title, sort_order) VALUES")
sql.append(",\n".join(f"    ('{i}', {q(k)}, {q(c)}, {q(t)}, {o})" for i,k,c,t,o in skills)+";\n")
sql.append("-- System exercises are tagged by game type; a centre retags its own exercises in the editor.")
sql.append("INSERT INTO content_exercise_skills (exercise_id, skill_id)\nSELECT e.id, m.skill_id FROM content_exercises e\nJOIN (VALUES")
rows=[f"    ({q(a)}, '{ids[c]}'::uuid)" for a,cs in by_activity.items() for c in cs]
sql.append(",\n".join(rows)+"\n) AS m(activity_type, skill_id) ON m.activity_type = e.activity_type\nWHERE e.ownership = 'SYSTEM';\n")
open(sys.argv[1],'w').write("\n".join(sql))

kt=["package kz.oyla.server.model","","// Generated together with V17__ablls_skill_map.sql: keep the two in step (SkillCatalogTest checks it).","",
"object SystemSkillCatalog {",
"    val skills: List<SkillRecord> = listOf("]
kt.append(",\n".join(f'        SkillRecord(java.util.UUID.fromString("{i}"), SkillCategory.{k}, "{c}", "{t}", {o})' for i,k,c,t,o in skills))
kt.append("    )")
kt.append("    private val byCode = skills.associateBy { it.code }")
kt.append("    /** Default skills of system exercises by game type, mirrored by the migration. */")
kt.append("    val skillsByActivityType: Map<ActivityType, List<SkillRecord>> = mapOf(")
kt.append(",\n".join(f'        ActivityType.{a} to listOf({", ".join(chr(34)+c+chr(34) for c in cs)}).map {{ byCode.getValue(it) }}' for a,cs in by_activity.items()))
kt.append("    )")
kt.append("}")
open(sys.argv[2],'w').write("\n".join(kt)+"\n")
