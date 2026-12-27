package com.omaranwari.jellyshift.core

private const val TICKS_PER_MS = 10_000L

fun Long.msToTicks(): Long = this * TICKS_PER_MS

fun Long.ticksToMs(): Long = this / TICKS_PER_MS
