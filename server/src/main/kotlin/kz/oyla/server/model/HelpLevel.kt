package kz.oyla.server.model

import kotlinx.serialization.Serializable

/**
 * How much the specialist helped the child with an answer, from least to most: on their own, after a
 * prompt (a hint on the tablet or in words), or hand over hand. Drives the marks proposed after a lesson.
 */
@Serializable
enum class HelpLevel { SELF, PROMPT, HAND }

/** A prompt the specialist sends to the child tablet: light up the answer, say the task again, take away a wrong card. */
@Serializable
enum class PromptKind { GLOW, REPEAT, REDUCE }
