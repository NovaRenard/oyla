package kz.oyla.server.model

import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The centre's ABLLS map as Oyla seeds it: resources/skills/ablls_catalog.json, generated together with
 * V20__crm_ablls_skill_map.sql by deploy/scripts/generate_ablls_catalog.py (SkillCatalogTest keeps them in step).
 * The database is the source at run time; this copy serves the in-memory repository and tests.
 */
object SystemSkillCatalog {
    @Serializable private data class Domain(val code: String, val letter: String, val name: String, val order: Int)
    @Serializable private data class Skill(
        val id: String, val externalId: Int, val domain: String, val subdomain: String, val subdomainOrder: Int,
        val title: String, val order: Int, val maxScore: Int, val tablet: SkillTablet
    )
    @Serializable private data class Catalog(val domains: List<Domain>, val skills: List<Skill>, val activityTypes: Map<String, List<Int>>)

    private val catalog: Catalog by lazy {
        val text = checkNotNull(SystemSkillCatalog::class.java.getResource("/skills/ablls_catalog.json")) { "skills/ablls_catalog.json is missing" }.readText()
        Json { ignoreUnknownKeys = true }.decodeFromString(Catalog.serializer(), text)
    }

    val domains: List<SkillDomainRecord> by lazy { catalog.domains.sortedBy { it.order }.map { SkillDomainRecord(it.code, it.letter, it.name, it.order) } }

    val skills: List<SkillRecord> by lazy {
        val domainOrder = catalog.domains.associate { it.code to it.order }
        catalog.skills.map { SkillRecord(UUID.fromString(it.id), it.domain, it.externalId.toString(), it.title, it.order, it.externalId, it.subdomain, it.subdomainOrder, it.maxScore, it.tablet) }
            .sortedWith(compareBy<SkillRecord> { domainOrder.getValue(it.domain) }.thenBy { it.sortOrder })
    }

    private val byExternalId: Map<Int, SkillRecord> by lazy { skills.associateBy { it.externalId } }
    fun byExternalId(externalId: Int): SkillRecord? = byExternalId[externalId]

    /** Default skills of system exercises by game type, mirrored by the migration. */
    val skillsByActivityType: Map<ActivityType, List<SkillRecord>> by lazy {
        catalog.activityTypes.entries.associate { (type, ids) -> ActivityType.valueOf(type) to ids.map { byExternalId.getValue(it) } }
    }
}
