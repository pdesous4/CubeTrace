package io.github.pdesous4.cubetrace.desktop.timer

import io.github.pdesous4.cubetrace.core.scramble.Scrambler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async

/** A scramble with its 2D picture (SVG), ready to show. [trainingCase] tags the solve (plan §5.15). */
data class ScrambleWithImage(val text: String, val svg: String?, val trainingCase: String? = null)

/**
 * Keeps the next scramble for each event generated in the background, so a
 * new one is ready the moment a solve ends.
 */
class ScrambleQueue(private val scrambler: Scrambler, private val scope: CoroutineScope) {
    // One worker: TNoodle builds big tables on first use and doesn't need to race itself.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val worker = Dispatchers.Default.limitedParallelism(1)
    private val pending = mutableMapOf<String, Deferred<ScrambleWithImage>>()

    fun supports(event: String) = scrambler.supports(event)

    /** Returns the ready scramble for [event] (or waits for one) and starts generating the next. */
    suspend fun next(event: String): ScrambleWithImage {
        val ready = pending.remove(event) ?: generate(event)
        val result = ready.await()
        pending[event] = generate(event)
        return result
    }

    /** Starts generating [event]'s first scramble ahead of time. */
    fun warmUp(event: String) {
        if (scrambler.supports(event) && event !in pending) pending[event] = generate(event)
    }

    /** Picture for a known scramble, e.g. when retrying an old solve. */
    suspend fun withImage(event: String, scramble: String): ScrambleWithImage =
        scope.async(worker) { ScrambleWithImage(scramble, scrambler.drawSvg(event, scramble)) }.await()

    private fun generate(event: String): Deferred<ScrambleWithImage> = scope.async(worker) {
        val text = scrambler.generate(event)
        ScrambleWithImage(text, scrambler.drawSvg(event, text))
    }
}
