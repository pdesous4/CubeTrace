package io.github.pdesous4.cubetrace.core.stats

import kotlin.math.ceil

/*
 * All values are effective times in ms (Double). A DNF is +Infinity.
 * A series entry of null means "not enough solves yet".
 */

/** How many results are trimmed from EACH end of an average of [n]: 5% rounded up, as csTimer does. */
fun trimCount(n: Int): Int = ceil(n * 0.05).toInt()

/**
 * WCA-style trimmed average. If DNFs outnumber the trim count the average is a DNF (+Infinity).
 * Returns NaN for fewer than 3 values.
 */
fun averageOf(values: List<Double>): Double {
    val n = values.size
    if (n < 3) return Double.NaN
    val t = trimCount(n)
    val sorted = values.sorted()
    if (sorted[n - 1 - t] == Double.POSITIVE_INFINITY) return Double.POSITIVE_INFINITY
    var sum = 0.0
    for (i in t until n - t) sum += sorted[i]
    return sum / (n - 2 * t)
}

/** Plain mean; any DNF makes it a DNF. Used for mo3. NaN when empty. */
fun meanOf(values: List<Double>): Double {
    if (values.isEmpty()) return Double.NaN
    var sum = 0.0
    for (v in values) sum += v
    return sum / values.size
}

/**
 * Rolling trimmed average of size [n] at every index (null until [n] results exist).
 *
 * Keeps the window sorted (binary-search insert and remove), so each step costs
 * O(n) array shifting instead of a full O(n log n) sort. ao1000 over 50k solves stays fast.
 */
fun rollingAverage(values: List<Double>, n: Int): List<Double?> {
    val out = arrayOfNulls<Double>(values.size)
    if (n < 3 || values.size < n) return out.asList()
    val t = trimCount(n)
    val window = DoubleArray(n)
    var size = 0
    for (i in values.indices) {
        if (i >= n) {
            val idx = lowerBound(window, size, values[i - n])
            System.arraycopy(window, idx + 1, window, idx, size - idx - 1)
            size--
        }
        val v = values[i]
        val idx = lowerBound(window, size, v)
        System.arraycopy(window, idx, window, idx + 1, size - idx)
        window[idx] = v
        size++
        if (i >= n - 1) {
            out[i] = if (window[n - 1 - t] == Double.POSITIVE_INFINITY) {
                Double.POSITIVE_INFINITY
            } else {
                var sum = 0.0
                for (k in t until n - t) sum += window[k]
                sum / (n - 2 * t)
            }
        }
    }
    return out.asList()
}

/** Rolling plain mean of size [n]; any DNF in the window makes it a DNF. */
fun rollingMean(values: List<Double>, n: Int): List<Double?> {
    val out = arrayOfNulls<Double>(values.size)
    var sum = 0.0
    var dnfs = 0
    for (i in values.indices) {
        if (values[i] == Double.POSITIVE_INFINITY) dnfs++ else sum += values[i]
        if (i >= n) {
            if (values[i - n] == Double.POSITIVE_INFINITY) dnfs-- else sum -= values[i - n]
        }
        if (i >= n - 1) out[i] = if (dnfs > 0) Double.POSITIVE_INFINITY else sum / n
    }
    return out.asList()
}

/** First index in sorted [arr] (first [size] elements) whose value is >= [v]. */
private fun lowerBound(arr: DoubleArray, size: Int, v: Double): Int {
    var lo = 0
    var hi = size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (arr[mid] < v) lo = mid + 1 else hi = mid
    }
    return lo
}

/** A value in a series and the index where it occurs. */
data class IndexedValue(val index: Int, val value: Double)

/** Lowest value in a series (first occurrence), or null if the series has no values. */
fun bestOf(series: List<Double?>): IndexedValue? {
    var best: IndexedValue? = null
    series.forEachIndexed { i, v ->
        val current = best
        if (v != null && (current == null || v < current.value)) best = IndexedValue(i, v)
    }
    return best
}

/** Every point where the series set a new personal best. DNFs never count as a PB. */
fun pbProgression(series: List<Double?>): List<IndexedValue> {
    val out = mutableListOf<IndexedValue>()
    var best = Double.POSITIVE_INFINITY
    series.forEachIndexed { i, v ->
        if (v != null && v < best) {
            best = v
            out += IndexedValue(i, v)
        }
    }
    return out
}
