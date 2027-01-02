package dev.paperlab.noatnative

/**
 * One page-space segment of the live stroke, from [start] to [end] (page units),
 * with the F1 speed-width byte at each end ([startWidth], [endWidth]).
 * Pure Kotlin: no Android types, fully unit-testable on a plain JVM.
 */
data class PageSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    /** Speed-width byte (0..255) at the start point; defaults to base width. */
    val startWidth: Int = SpeedWidth.BASE_BYTE,
    /** Speed-width byte (0..255) at the end point; defaults to base width. */
    val endWidth: Int = SpeedWidth.BASE_BYTE
)

/**
 * Thread-safe single-producer/single-consumer queue of [PageSegment]s.
 *
 * The UI thread [offer]s segments as the finger moves; the render thread [poll]s
 * and drains them in order. Pre-allocates a fixed ring buffer so there is no
 * per-segment allocation after warm-up. All operations are non-blocking:
 * [offer] returns false when full (caller drops the oldest segment), [poll]
 * returns null when empty.
 *
 * Not safe for multiple producers or multiple consumers; exactly one thread
 * must call [offer] and exactly one thread must call [poll].
 */
class LiveSegmentQueue(private val capacity: Int) {
    init {
        require(capacity > 0) { "capacity must be > 0, was $capacity" }
    }

    private val buffer: Array<PageSegment?> = arrayOfNulls(capacity)
    // Head (write) and tail (read) indices, monotonically increasing; only the
    // producer touches head, only the consumer touches tail, so no atomic ops
    // or locks are needed for the single-producer/single-consumer case.
    private var head = 0
    private var tail = 0

    /** Number of segments currently in the queue. */
    val size: Int
        get() = head - tail

    /** True when the queue is empty. */
    val isEmpty: Boolean
        get() = head == tail

    /** True when the queue is full. */
    val isFull: Boolean
        get() = head - tail == capacity

    /**
     * Adds [segment] to the queue (producer thread only). Returns false when the
     * queue is full; the caller may drop the oldest segment to make room.
     */
    fun offer(segment: PageSegment): Boolean {
        if (isFull) return false
        buffer[head % capacity] = segment
        head++
        return true
    }

    /**
     * Removes and returns the oldest segment (consumer thread only), or null
     * when the queue is empty.
     */
    fun poll(): PageSegment? {
        if (isEmpty) return null
        val index = tail % capacity
        val segment = buffer[index]!!
        buffer[index] = null // help GC
        tail++
        return segment
    }

    /** Removes all segments without reading them. */
    fun clear() {
        for (i in buffer.indices) buffer[i] = null
        head = 0
        tail = 0
    }
}
