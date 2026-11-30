package com.omnipad

/** Choices offered for the automatic stop, in minutes (0 = off). */
val AUTO_STOP_CHOICES = listOf(0, 2, 5, 10)

/**
 * True when OmniPad should stop by itself: the option is on ([minutes] > 0) and no controller has been
 * connected for at least [minutes] since [lastPlayerSeenMs] (same clock as [nowMs]).
 */
fun shouldAutoStop(minutes: Int, lastPlayerSeenMs: Long, nowMs: Long): Boolean =
    minutes > 0 && nowMs - lastPlayerSeenMs >= minutes * 60_000L
