package kz.oyla.server

import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.SkillCategory
import kz.oyla.server.model.SystemSkillCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The in-memory catalogue must say exactly what the V17 migration seeds. */
class SkillCatalogTest {
    private val migration = requireNotNull(javaClass.classLoader.getResource("db/migration/V17__ablls_skill_map.sql")).readText()

    @Test fun `every catalogue skill is seeded with the same id, code and title`() {
        SystemSkillCatalog.skills.forEach { skill ->
            val row = "('${skill.id}', '${skill.category.name}', '${skill.code}', '${skill.title.replace("'", "''")}', ${skill.sortOrder})"
            assertTrue("missing $row", migration.contains(row))
        }
        assertEquals(SystemSkillCatalog.skills.size, Regex("""\('[0-9a-f-]{36}', '[A-Z_]+', '""").findAll(migration).count())
    }

    @Test fun `codes are unique, numbered per category and prefixed with the category letter`() {
        assertEquals(SystemSkillCatalog.skills.size, SystemSkillCatalog.skills.map { it.code }.toSet().size)
        SkillCategory.entries.forEach { category ->
            val skills = SystemSkillCatalog.skills.filter { it.category == category }
            assertEquals(skills.indices.map { "${category.letter}${it + 1}" }, skills.map { it.code })
            assertTrue(migration.contains("'${category.name}', '${category.letter}', '${category.title}'"))
        }
    }

    @Test fun `every game type has default skills that the migration seeds`() {
        // Types added after V17 seed their skill rows in their own migration.
        val v18 = requireNotNull(javaClass.classLoader.getResource("db/migration/V18__time_order_direction_games.sql")).readText()
        val laterTypes = setOf(ActivityType.HEIGHTS, ActivityType.CLOCK, ActivityType.SEQUENCE, ActivityType.DIRECTIONS, ActivityType.GRID_MATH)
        assertEquals(ActivityType.entries.toSet(), SystemSkillCatalog.skillsByActivityType.keys)
        SystemSkillCatalog.skillsByActivityType.forEach { (type, skills) ->
            val source = if (type in laterTypes) v18 else migration
            skills.forEach { assertTrue("$type → ${it.code}", source.contains("('$type', '${it.id}'::uuid)")) }
            assertEquals("$type seeds exactly its catalogue skills", skills.size, Regex("""\('$type', '[0-9a-f-]{36}'::uuid\)""").findAll(source).count())
        }
    }
}
