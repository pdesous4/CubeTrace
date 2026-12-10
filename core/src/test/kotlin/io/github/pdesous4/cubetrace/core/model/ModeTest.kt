package io.github.pdesous4.cubetrace.core.model

import io.github.pdesous4.cubetrace.core.stats.SolveFilter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModeTest {
    private val comp = Solve(10_000, mode = SolveMode.COMP, roundId = "r")
    private val practice = Solve(11_000)
    private val retry = Solve(9_000, retryOf = practice.id)

    @Test fun `mode rules`() {
        assertTrue(ModeRules.canRetry(SolveMode.PRACTICE))
        assertFalse(ModeRules.canRetry(SolveMode.COMP))
        assertTrue(ModeRules.canDelete(practice, emptyList()))
        assertTrue(ModeRules.inspectionEnabled(SolveMode.COMP, practiceInspection = false))
        assertFalse(ModeRules.inspectionEnabled(SolveMode.PRACTICE, practiceInspection = false))
    }

    @Test fun `comp solves can be deleted only in the session's newest round`() {
        val old = CompRound("old", "s", "333", startedAt = 1, completedAt = 2)
        val current = CompRound("r", "s", "333", startedAt = 3)
        val otherSession = CompRound("x", "s2", "333", startedAt = 4)
        val inOld = Solve(10_000, mode = SolveMode.COMP, roundId = "old")

        assertTrue(ModeRules.canDelete(comp, listOf(old, current, otherSession)), "open round")
        assertTrue(ModeRules.canDelete(comp, listOf(old, current.copy(completedAt = 5))), "just finished, next not started")
        assertFalse(ModeRules.canDelete(inOld, listOf(old, current)), "earlier rounds are locked")
        assertFalse(ModeRules.canDelete(comp, listOf(current.copy(abandonedAt = 5))), "abandoned")
        assertFalse(ModeRules.canDelete(comp, emptyList()), "unknown round")
    }

    @Test fun `invalid mode combinations are rejected`() {
        assertFailsWith<IllegalArgumentException> { Solve(1, mode = SolveMode.COMP, retryOf = "x") }
        assertFailsWith<IllegalArgumentException> { Solve(1, roundId = "r") }
    }

    @Test fun `stats filter keeps one mode and drops retries by default`() {
        val all = listOf(comp, practice, retry)
        assertEquals(listOf(practice), SolveFilter().apply(all))
        assertEquals(listOf(comp), SolveFilter(mode = SolveMode.COMP).apply(all))
        assertEquals(listOf(practice, retry), SolveFilter(includeRetries = true).apply(all))
    }

    @Test fun `round result needs a completed round of 5`() {
        val round = CompRound("r", "s", "333", startedAt = 0)
        val five = listOf(10_000L, 11_000, 9_000, 12_000, 10_500).map { Solve(it, mode = SolveMode.COMP, roundId = "r") }
        assertNull(CompRoundWithSolves(round, five).result)
        assertEquals(10_500.0, CompRoundWithSolves(round.copy(completedAt = 1), five).result)
        assertNull(CompRoundWithSolves(round.copy(abandonedAt = 1), five.take(3)).result)
    }

    @Test fun `settings json round trips and tolerates junk`() {
        val s = AppSettings(
            armDelayMs = 400, theme = ThemeMode.DARK, currentMode = SolveMode.COMP,
            collapsedGroups = setOf(sessionGroupKey("333", "f2l"), sessionGroupKey("222", "full")),
        )
        assertEquals(s, AppSettings.fromJson(s.toJson()))
        assertEquals(AppSettings(), AppSettings.fromJson(null))
        assertEquals(AppSettings(), AppSettings.fromJson("{bad"))
        assertEquals(AppSettings(), AppSettings.fromJson("""{"armDelayMs": 5}"""), "out-of-range values fall back")
        assertEquals(ThemeMode.LIGHT, AppSettings.fromJson("""{"theme":"LIGHT","futureField":1}""").theme)
        // One bad value only resets that setting.
        val partly = AppSettings.fromJson("""{"armDelayMs": 5, "theme": "LIGHT", "decimals": 3, "currentMode": "NOPE"}""")
        assertEquals(AppSettings(theme = ThemeMode.LIGHT, decimals = 3), partly)
    }
}
