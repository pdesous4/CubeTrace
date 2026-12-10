package io.github.pdesous4.cubetrace.desktop

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.pdesous4.cubetrace.core.detect.Detection
import io.github.pdesous4.cubetrace.core.model.Categories
import io.github.pdesous4.cubetrace.core.model.Session
import io.github.pdesous4.cubetrace.core.parse.ImportPlan
import io.github.pdesous4.cubetrace.core.train.TrainerCaseState
import io.github.pdesous4.cubetrace.desktop.data.ImportTarget

/** One session found in an import file, with the user's choices for it. */
@Stable
class FoundSession(val session: Session, target: ImportTarget) {
    var selected by mutableStateOf(true)
    var target by mutableStateOf(target)
    var plan by mutableStateOf<ImportPlan?>(null)

    /** Auto-detect's suggestion, for 3x3 sessions going into a new session. */
    var detection by mutableStateOf<Detection?>(null)

    /** True once the user picks the category; auto-detect then leaves it alone. */
    var categoryPicked by mutableStateOf(false)

    /**
     * Auto-detect only judges 3x3 sessions going into a new session whose category the file
     * didn't give (csTimer training sessions already have theirs).
     */
    val detectable: Boolean
        get() = (target as? ImportTarget.New)?.event == "333" && session.category == Categories.FULL
}

/**
 * The import preview: kept in [AppState] rather than the Data screen, so it survives
 * leaving the screen (e.g. to calibrate auto-detect) and coming back.
 */
@Stable
class ImportDraft {
    var fileName by mutableStateOf<String?>(null)
    val found = mutableStateListOf<FoundSession>()
    var autoDetect by mutableStateOf(true)

    /** Trainer case states in a CubeTrace export, restored with the import (only for cases the user hasn't touched). */
    var trainerCases: List<TrainerCaseState> = emptyList()

    val isOpen: Boolean get() = found.isNotEmpty()

    fun clear() {
        found.clear()
        fileName = null
        trainerCases = emptyList()
    }
}
