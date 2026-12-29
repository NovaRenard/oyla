package kz.oyla.server

import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.SystemSkillCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The in-memory catalogue (skills/ablls_catalog.json) must say exactly what the V20 migration seeds. */
class SkillCatalogTest {
    private val migration = requireNotNull(javaClass.classLoader.getResource("db/migration/V20__crm_ablls_skill_map.sql")).readText()
    /** V20 links the games known then; the ones added in V23 and V24 bring their own links. */
    private val links = migration + listOf("V23__sounds_letters_syllables.sql", "V24__towers.sql").joinToString("") {
        requireNotNull(javaClass.classLoader.getResource("db/migration/$it")).readText()
    }

    @Test fun `the CRM map has 1451 skills in 14 domains, numbered by the CRM`() {
        assertEquals(14, SystemSkillCatalog.domains.size)
        assertEquals(1451, SystemSkillCatalog.skills.size)
        assertEquals((1..1451).toList(), SystemSkillCatalog.skills.map { it.externalId }.sorted())
        assertTrue(SystemSkillCatalog.skills.all { it.code == it.externalId.toString() && it.maxScore in 1..4 })
        assertEquals("Самообслуживание", SystemSkillCatalog.domains.first().name)
        assertEquals(SystemSkillCatalog.domains.indices.map { "${it + 1}" }, SystemSkillCatalog.domains.map { it.letter })
    }

    @Test fun `every catalogue skill and domain is seeded with the same id, number and title`() {
        SystemSkillCatalog.domains.forEach { domain ->
            assertTrue(domain.code, migration.contains("('${domain.code}', '${domain.letter}', '${domain.name}', ${domain.sortOrder}, TRUE)"))
        }
        SystemSkillCatalog.skills.forEach { skill ->
            val row = "('${skill.id}', '${skill.domain}', '${skill.code}', '${skill.title.replace("'", "''")}', ${skill.sortOrder}, ${skill.externalId}, " +
                "'${skill.subdomain.replace("'", "''")}', ${skill.subdomainOrder}, ${skill.maxScore}, '${skill.tablet}', TRUE)"
            assertTrue("missing $row", migration.contains(row))
        }
        assertEquals(SystemSkillCatalog.skills.size, Regex("""\('[0-9a-f-]{36}', 'ABLLS_\d\d', '""").findAll(migration).count())
    }

    @Test fun `every game type has default skills that the migration seeds`() {
        assertEquals(ActivityType.entries.toSet(), SystemSkillCatalog.skillsByActivityType.keys)
        SystemSkillCatalog.skillsByActivityType.forEach { (type, skills) ->
            assertTrue("$type has 1..8 skills", skills.size in 1..8)
            skills.forEach { assertTrue("$type → ${it.code}", links.contains("('$type', ${it.externalId})")) }
            assertEquals("$type seeds exactly its catalogue skills", skills.size, Regex("""\('$type', \d+\)""").findAll(links).count())
        }
    }
}
