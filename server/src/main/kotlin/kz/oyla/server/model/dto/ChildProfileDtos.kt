package kz.oyla.server.model.dto

import kotlinx.serialization.Serializable
import kz.oyla.server.model.ActivityType
import kz.oyla.server.model.HelpLevel

/**
 * What the specialist changed in the child's profile on the tablet. Goals come as differences, so a goal set on
 * the web meanwhile is not lost.
 */
@Serializable data class SaveChildSkillsRequest(
    val specialistId: String,
    val marks: List<LessonMarkInput> = emptyList(),
    val addGoals: List<String> = emptyList(),
    val removeGoals: List<String> = emptyList()
)

/** The profile as it is after saving, and whether the marks reached the centre's CRM. */
@Serializable data class ChildSkillsSavedDto(val profile: ChildSkillProfileDto, val crm: CrmPushStatus, val crmMessage: String? = null)

/** One game of a past lesson. */
@Serializable data class ChildLessonGameDto(
    val title: String,
    val activityType: ActivityType,
    /** SOLVED, PLAYED (the whiteboard has no right answer), SKIPPED or NOT_REACHED. */
    val result: String,
    /** The most help any answer needed; says something only for SOLVED. */
    val helpLevel: HelpLevel = HelpLevel.SELF
)

/** A past lesson of the child: how each game went, which skills grew, and the items to run it again. */
@Serializable data class ChildLessonDto(
    val id: String,
    val name: String? = null,
    val specialistName: String? = null,
    val startedAt: String,
    val durationMs: Long = 0,
    val games: List<ChildLessonGameDto>,
    val grown: List<GrownSkillDto> = emptyList(),
    val items: List<LessonPlanItemInput> = emptyList()
)
