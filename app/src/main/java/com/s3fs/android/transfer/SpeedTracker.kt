package com.s3fs.android.transfer

import android.os.SystemClock

class SpeedTracker(
    private val initialTransferred: Long = 0L,
    private val initialActiveMs: Long = 0L
) {
    private val lock = Any()
    private var totalBytes: Long = initialTransferred
    private var accumulatedActiveMs: Long = initialActiveMs
    private var activeSegmentStartMs: Long? = null

    private var windowBytes: Long = 0L
    private var windowStartMs: Long = SystemClock.elapsedRealtime()
    private var emaSpeedBps: Double = 0.0

    fun markRunning() = synchronized(lock) {
        val now = SystemClock.elapsedRealtime()
        if (activeSegmentStartMs == null) {
            activeSegmentStartMs = now
            windowStartMs = now
            windowBytes = 0L
        }
    }

    fun markPausedOrWaiting() = synchronized(lock) {
        val start = activeSegmentStartMs
        if (start != null) {
            accumulatedActiveMs += (SystemClock.elapsedRealtime() - start).coerceAtLeast(0L)
            activeSegmentStartMs = null
        }
        emaSpeedBps = 0.0
        windowBytes = 0L
    }

    fun recordBytes(delta: Long) = synchronized(lock) {
        if (delta <= 0L) return
        val now = SystemClock.elapsedRealtime()
        if (activeSegmentStartMs == null) {
            activeSegmentStartMs = now
            windowStartMs = now
        }
        totalBytes += delta
        windowBytes += delta

        val windowElapsed = now - windowStartMs
        if (windowElapsed >= 400L) {
            val instantBps = (windowBytes * 1000.0) / windowElapsed.toDouble()
            emaSpeedBps = if (emaSpeedBps <= 1.0) instantBps else (0.35 * instantBps + 0.65 * emaSpeedBps)
            windowBytes = 0L
            windowStartMs = now
        }
    }

    fun snapshot(totalTargetBytes: Long): SpeedSnapshot = synchronized(lock) {
        val now = SystemClock.elapsedRealtime()
        val runningSegment = activeSegmentStartMs?.let { (now - it).coerceAtLeast(0L) } ?: 0L
        val activeMs = (accumulatedActiveMs + runningSegment).coerceAtLeast(1L)

        // Decay realtime speed if no bytes arrived for > 2s
        val sinceWindow = now - windowStartMs
        val realtime = if (activeSegmentStartMs == null) {
            0L
        } else if (sinceWindow > 2500L && windowBytes == 0L) {
            0L
        } else if (emaSpeedBps > 0.0) {
            emaSpeedBps.toLong()
        } else if (sinceWindow > 100L && windowBytes > 0L) {
            ((windowBytes * 1000.0) / sinceWindow).toLong()
        } else {
            0L
        }

        val average = if (totalBytes > 0L) {
            (totalBytes * 1000L) / activeMs
        } else {
            0L
        }

        val remaining = (totalTargetBytes - totalBytes).coerceAtLeast(0L)
        val effectiveRate = if (realtime > 0L) realtime else average
        val etaMs = if (effectiveRate > 0L && remaining > 0L) {
            (remaining * 1000L) / effectiveRate
        } else {
            0L
        }

        SpeedSnapshot(
            bytesTransferred = totalBytes,
            realtimeBps = realtime,
            averageBps = average,
            elapsedMs = activeMs,
            etaMs = etaMs
        )
    }
}

data class SpeedSnapshot(
    val bytesTransferred: Long,
    val realtimeBps: Long,
    val averageBps: Long,
    val elapsedMs: Long,
    val etaMs: Long
)
