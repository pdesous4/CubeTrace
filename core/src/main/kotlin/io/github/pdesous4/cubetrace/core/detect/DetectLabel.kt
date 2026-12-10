package io.github.pdesous4.cubetrace.core.detect

import io.github.pdesous4.cubetrace.core.model.newId

/**
 * What auto-detect suggested for an imported session and the category the user kept (plan §5.14,
 * "Later"). Stored locally, one per imported session, so a real classifier can be trained on them
 * once there are enough. The session's solves stay in the session, so features can be recomputed.
 *
 * [suggested] is the detected category, both categories of a tie ("oll|ll"), or null when unsure.
 * [candidates] are the ranked probabilities as "cat=0.62;cat=0.30".
 */
data class DetectLabel(
    val id: String = newId(),
    val sessionId: String,
    val kind: Kind,
    val suggested: String?,
    val confidence: Double?,
    val candidates: String,
    val reason: String,
    val chosen: String,
    val detectorVersion: Int = CategoryDetector.VERSION,
    val createdAt: Long,
) {
    enum class Kind { DETECTED, TIE, UNSURE }

    /** The user kept the suggestion (or one side of a tie). Unsure never agrees: the user decided alone. */
    val agreed: Boolean get() = suggested != null && chosen in suggested.split('|')

    companion object {
        fun of(sessionId: String, detection: Detection, chosen: String, now: Long) = DetectLabel(
            sessionId = sessionId,
            kind = when (detection) {
                is Detection.Detected -> Kind.DETECTED
                is Detection.Tie -> Kind.TIE
                is Detection.Unsure -> Kind.UNSURE
            },
            suggested = when (detection) {
                is Detection.Detected -> detection.category
                is Detection.Tie -> "${detection.first}|${detection.second}"
                is Detection.Unsure -> null
            },
            confidence = (detection as? Detection.Detected)?.confidence,
            candidates = detection.candidates.joinToString(";") { "${it.category}=${"%.3f".format(java.util.Locale.ROOT, it.probability)}" },
            reason = detection.reason,
            chosen = chosen,
            createdAt = now,
        )
    }
}
