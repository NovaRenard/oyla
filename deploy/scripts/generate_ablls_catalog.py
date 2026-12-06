"""Builds Oyla's system skill catalogue from the centre's ABLLS map in the CRM.

    python deploy/scripts/generate_ablls_catalog.py <crm ablls_skills.json> <coverage.json>

Inputs:
  * koshakan-crm app/data/ablls_skills.json: 1451 skills (external_id, domain, subdomain, skill, max_score);
  * coverage.json: Oyla's tablet markup, rows {id, tablet: да|частично|нет}.

Writes, keeping them in step (SkillCatalogTest checks it):
  * server/src/main/resources/skills/ablls_catalog.json: what SystemSkillCatalog loads;
  * server/src/main/resources/db/migration/V20__crm_ablls_skill_map.sql.

Skill ids are uuid5 of the CRM number, so regenerating never changes them.
"""
import json
import re
import sys
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NS = uuid.UUID("3b7f0c52-6a2e-4d1b-9c55-1f0a7e2d4b90")

# Default skills of system exercises by game type: general skills each game measures,
# not the picture nouns (those come per picture, later).
ACTIVITY_SKILLS = {
    "SINGLE_CHOICE": [392, 632, 386, 754],
    "WHITEBOARD": [232, 235, 237, 243],
    "ODD_ONE": [737, 880, 1272, 1373],
    "REMEMBER": [1292, 1293, 1294, 1296, 754],
    "MEMORY": [734, 735, 909, 1267, 1306],
    "SORT": [879, 1274, 1279, 1371],
    "WORD_BUILD": [1322, 1323],
    "MAZE": [1404, 1389, 235, 1193],
    "POP": [752, 1428],
    "SYLLABLES": [1323],
    "SHADOW": [732, 909, 1405],
    "COUNT": [406, 856],
    "MATH": [406, 1276],
    "PAIRS": [909, 1357, 406],
    "PARTS": [731, 741],
    "TYPE_WORD": [1321, 1317],
    "PHONETICS": [1378, 935],
    "LABEL_SCENE": [392, 632, 1324],
    "BASKET": [770, 1289, 554],
    "CATEGORY_HOUSE": [879, 874, 875, 876, 877, 1279, 1371],
    "MISSING": [870, 754],
    "PARKING": [605, 749, 603, 393],
    "ARROWS": [1383, 1382, 1378, 1399, 1388],
    "HEIGHTS": [746, 743],
    "CLOCK": [1378, 1276],
    "SEQUENCE": [908, 1390, 1199, 624],
    "DIRECTIONS": [1399, 1405, 1378, 603],
    "GRID_MATH": [1276, 1306, 1280],
}

# Oyla's first draft catalogue (V17) → the CRM skill it meant, so existing scores, goals and
# exercise links carry over. A draft skill without a counterpart is dropped from scores and links.
LEGACY = {
    "А1": 1284, "А2": 756, "А3": 1331, "А4": 386, "А5": 392, "А6": 604, "А7": 406, "А8": 1318, "А9": 1285,
    "А10": 1332, "А11": 364, "А12": 1287, "А13": 1323, "А14": 406,
    "И1": 306, "И3": 296, "И4": 207, "И5": 449, "И6": 445, "И7": 446, "И8": 450, "И9": 1218, "И10": 307,
    "Л1": 734, "Л2": 605, "Л3": 614, "Л4": 1272, "Л5": 909, "Л6": 1271, "Л7": 1279, "Л8": 743, "Л9": 1293,
    "Л10": 1277, "Л11": 741, "Л12": 1404,
    "С1": 751, "С2": 749, "С3": 748, "С4": 743, "С5": 761, "С6": 765, "С7": 757, "С8": 780, "С9": 782,
    "М1": 174, "М2": 205, "М3": 248, "М4": 199, "М5": 232, "М6": 238, "М7": 235, "М9": 223, "М10": 23,
}

TABLET = {"да": "FULL", "частично": "PARTIAL", "нет": "NONE"}


def domain_name(raw: str) -> tuple[int, str]:
    match = re.match(r"\s*(\d+)\.\s*(.+?)\s*$", raw)
    if not match:
        raise SystemExit(f"Unexpected domain: {raw!r}")
    name = match.group(2).lower()
    return int(match.group(1)), name[0].upper() + name[1:]


def main(crm_path: str, coverage_path: str) -> None:
    crm = json.loads(Path(crm_path).read_text(encoding="utf-8"))
    coverage = {row["id"]: row for row in json.loads(Path(coverage_path).read_text(encoding="utf-8"))["rows"]}

    domains: dict[int, dict] = {}
    skills = []
    subdomain_orders: dict[tuple[int, str], int] = {}
    for item in sorted(crm, key=lambda row: row["external_id"]):
        number, name = domain_name(item["domain"])
        domain = domains.setdefault(number, {"code": f"ABLLS_{number:02d}", "letter": str(number), "name": name, "order": number})
        key = (number, item["subdomain"].strip())
        subdomain_orders.setdefault(key, len([k for k in subdomain_orders if k[0] == number]) + 1)
        external_id = int(item["external_id"])
        tablet = TABLET[coverage[external_id]["tablet"]]
        skills.append({
            "id": str(uuid.uuid5(NS, f"ablls:{external_id}")),
            "externalId": external_id,
            "domain": domain["code"],
            "subdomain": key[1],
            "subdomainOrder": subdomain_orders[key],
            "title": item["skill"].strip(),
            "order": sum(1 for s in skills if s["domain"] == domain["code"]) + 1,
            "maxScore": int(item["max_score"]),
            "tablet": tablet,
        })
    by_external = {s["externalId"]: s for s in skills}
    for type_, ids in ACTIVITY_SKILLS.items():
        missing = [i for i in ids if i not in by_external]
        if missing or not 1 <= len(ids) <= 8 or len(set(ids)) != len(ids):
            raise SystemExit(f"{type_}: bad skills {ids} (missing {missing})")
    for code, external_id in LEGACY.items():
        if external_id not in by_external:
            raise SystemExit(f"{code}: unknown CRM skill {external_id}")

    catalog = {
        "source": "koshakan-crm app/data/ablls_skills.json",
        "domains": sorted(domains.values(), key=lambda d: d["order"]),
        "skills": skills,
        "activityTypes": ACTIVITY_SKILLS,
    }
    resource = ROOT / "server/src/main/resources/skills/ablls_catalog.json"
    resource.parent.mkdir(parents=True, exist_ok=True)
    resource.write_text(json.dumps(catalog, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")

    q = lambda value: "'" + str(value).replace("'", "''") + "'"
    sql = [
        "-- The centre's ABLLS map from the CRM (1451 skills in 14 domains, scored 0–4) replaces Oyla's first",
        "-- 60-skill draft. Generated by deploy/scripts/generate_ablls_catalog.py together with",
        "-- resources/skills/ablls_catalog.json; keep them in step (SkillCatalogTest checks it).",
        "-- Skill code = the CRM skill number. The draft skills stay as inactive rows for history;",
        "-- their scores (0/1/2 → 0/2/4), active goals and centre exercise links move to the CRM skill they meant.",
        "",
        "ALTER TABLE skill_categories ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;",
        "UPDATE skill_categories SET active = FALSE, sort_order = sort_order + 100;",
        "",
        "ALTER TABLE skills ADD COLUMN external_id INTEGER UNIQUE;",
        "ALTER TABLE skills ADD COLUMN subdomain VARCHAR(200);",
        "ALTER TABLE skills ADD COLUMN subdomain_order INTEGER NOT NULL DEFAULT 0;",
        "ALTER TABLE skills ADD COLUMN max_score SMALLINT NOT NULL DEFAULT 4;",
        "ALTER TABLE skills ADD COLUMN tablet VARCHAR(8) NOT NULL DEFAULT 'NONE';",
        "ALTER TABLE skills ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;",
        "ALTER TABLE skills ADD CONSTRAINT chk_skills_max_score CHECK (max_score BETWEEN 1 AND 4);",
        "ALTER TABLE skills ADD CONSTRAINT chk_skills_tablet CHECK (tablet IN ('FULL', 'PARTIAL', 'NONE'));",
        "UPDATE skills SET active = FALSE;",
        "",
        "-- Who put an assessment in Oyla: a specialist here, or a copy of the child's scores from the CRM.",
        "ALTER TABLE child_skill_assessments ADD COLUMN source VARCHAR(8) NOT NULL DEFAULT 'OYLA';",
        "ALTER TABLE child_skill_assessments ADD COLUMN external_ref VARCHAR(200);",
        "ALTER TABLE child_skill_assessments ADD CONSTRAINT chk_child_skill_assessments_source CHECK (source IN ('OYLA', 'CRM'));",
        "",
        "INSERT INTO skill_categories (code, letter, name, sort_order, active) VALUES",
        ",\n".join(f"    ({q(d['code'])}, {q(d['letter'])}, {q(d['name'])}, {d['order']}, TRUE)" for d in catalog["domains"]) + ";",
        "",
        "INSERT INTO skills (id, category_code, code, title, sort_order, external_id, subdomain, subdomain_order, max_score, tablet, active) VALUES",
        ",\n".join(
            f"    ({q(s['id'])}, {q(s['domain'])}, {q(s['externalId'])}, {q(s['title'])}, {s['order']}, {s['externalId']}, "
            f"{q(s['subdomain'])}, {s['subdomainOrder']}, {s['maxScore']}, {q(s['tablet'])}, TRUE)"
            for s in skills
        ) + ";",
        "",
        "CREATE TABLE skill_legacy_map (old_code VARCHAR(16) PRIMARY KEY, external_id INTEGER NOT NULL);",
        "INSERT INTO skill_legacy_map (old_code, external_id) VALUES",
        ",\n".join(f"    ({q(code)}, {external_id})" for code, external_id in LEGACY.items()) + ";",
        "",
        "-- Scores: CRM scale 0–4.",
        "ALTER TABLE child_skill_scores DROP CONSTRAINT chk_child_skill_scores_level;",
        "ALTER TABLE child_skill_scores RENAME COLUMN level TO score;",
        """INSERT INTO child_skill_scores (assessment_id, skill_id, score)
SELECT sc.assessment_id, n.id, MAX(sc.score) * 2
FROM child_skill_scores sc
JOIN skills o ON o.id = sc.skill_id
JOIN skill_legacy_map m ON m.old_code = o.code
JOIN skills n ON n.external_id = m.external_id
GROUP BY sc.assessment_id, n.id;""",
        "DELETE FROM child_skill_scores sc USING skills s WHERE s.id = sc.skill_id AND s.external_id IS NULL;",
        "ALTER TABLE child_skill_scores ADD CONSTRAINT chk_child_skill_scores_score CHECK (score BETWEEN 0 AND 4);",
        "",
        "-- Active goals move to the CRM skill; the draft goals close as removed.",
        """INSERT INTO child_skill_goals (id, center_id, child_id, skill_id, status, created_at)
SELECT md5('v20-goal:' || g.child_id::text || ':' || n.id::text)::uuid, g.center_id, g.child_id, n.id, 'ACTIVE', MIN(g.created_at)
FROM child_skill_goals g
JOIN skills o ON o.id = g.skill_id
JOIN skill_legacy_map m ON m.old_code = o.code
JOIN skills n ON n.external_id = m.external_id
WHERE g.status = 'ACTIVE'
GROUP BY g.center_id, g.child_id, n.id;""",
        """UPDATE child_skill_goals g SET status = 'REMOVED', closed_at = NOW()
FROM skills s WHERE s.id = g.skill_id AND s.external_id IS NULL AND g.status = 'ACTIVE';""",
        "",
        "-- A centre's own exercises keep what they trained; system exercises get the defaults of their game type.",
        """INSERT INTO content_exercise_skills (exercise_id, skill_id)
SELECT DISTINCT l.exercise_id, n.id
FROM content_exercise_skills l
JOIN content_exercises e ON e.id = l.exercise_id AND e.ownership = 'CENTER'
JOIN skills o ON o.id = l.skill_id
JOIN skill_legacy_map m ON m.old_code = o.code
JOIN skills n ON n.external_id = m.external_id
ON CONFLICT DO NOTHING;""",
        "DELETE FROM content_exercise_skills l USING skills s WHERE s.id = l.skill_id AND s.external_id IS NULL;",
        "DELETE FROM content_exercise_skills l USING content_exercises e WHERE e.id = l.exercise_id AND e.ownership = 'SYSTEM';",
        """INSERT INTO content_exercise_skills (exercise_id, skill_id)
SELECT e.id, s.id FROM content_exercises e
JOIN (VALUES""",
        ",\n".join(f"    ({q(type_)}, {external_id})" for type_, ids in ACTIVITY_SKILLS.items() for external_id in ids),
        """) AS m(activity_type, external_id) ON m.activity_type = e.activity_type
JOIN skills s ON s.external_id = m.external_id
WHERE e.ownership = 'SYSTEM';""",
        "",
        "DROP TABLE skill_legacy_map;",
        "",
    ]
    migration = ROOT / "server/src/main/resources/db/migration/V20__crm_ablls_skill_map.sql"
    migration.write_text("\n".join(sql), encoding="utf-8")
    print(f"{len(domains)} domains, {len(skills)} skills, {len(ACTIVITY_SKILLS)} game types")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    main(sys.argv[1], sys.argv[2])
