package y1.advanced.app.ui.session

import y1.advanced.app.data.BasicShot
import y1.advanced.app.data.Drill
import y1.advanced.app.data.Preset
import y1.advanced.app.data.SessionProgress
import y1.advanced.app.data.SessionVisit
import y1.advanced.app.data.Step
import y1.advanced.app.machine.ControlState
import y1.advanced.app.machine.FeedState
import y1.advanced.app.machine.LinkState
import y1.advanced.app.machine.ProgramLevels
import y1.advanced.app.machine.Y1Program
import android.os.Bundle
import android.os.SystemClock
import androidx.core.os.bundleOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class PendingLeave { Back, Next, Previous, Finish }

internal fun TrainingPlan.sessionModel(handle: SavedStateHandle, preset: Preset?, recovered: SessionProgress? = null,
    machineTime: (() -> Long)? = null): TrainingSessionViewModel {
    val original = when {
        drill?.shot != null -> listOf(SessionVisit(drill.shot.feed.coerceIn(ProgramLevels.feed)))
        drill != null -> drill.steps.mapIndexed { i, step ->
            SessionVisit(step.feed.coerceIn(ProgramLevels.feed), step.count.coerceIn(ProgramLevels.count), extraSeconds.getOrElse(i) { 0 })
        }
        else -> preset?.visits.orEmpty().ifEmpty { listOf(SessionVisit(BasicShot().feed)) }
    }
    val dynamicNodes = nodes.takeIf { it.isNotEmpty() && visitNodes.size == original.size }
    val startId = graph?.start?.members?.firstOrNull()?.id
    val first = dynamicNodes?.indexOfFirst { it.id == startId }?.coerceAtLeast(0) ?: 0
    return TrainingSessionViewModel(handle, sessionFingerprint(drill, preset, original, dynamicNodes, visitNodes),
        original, dynamicNodes, first, visitNodes, machineTime, recovered)
}

/** Session state that survives recreation: the clock, the visit playing, the feeds and the ball limit. */
internal class TrainingSessionViewModel(
    private val handle: SavedStateHandle,
    fingerprint: String,
    private val original: List<SessionVisit>,
    val nodes: List<SessionNode>?,
    initialSelected: Int,
    val visitNodes: List<Int>,
    private val machineTime: (() -> Long)?,
    recovered: SessionProgress? = null
) : ViewModel() {
    private val playback = MutableStateFlow(handle.remove<Bundle>("session")?.getSerializable("state", SessionState::class.java)?.let {
        restoreSessionState(it, fingerprint, original, nodes, initialSelected, machineTime?.invoke())
    } ?: defaultSessionState(fingerprint, original, nodes, initialSelected, machineTime?.invoke()).let { fresh ->
        // A replacement upload starts its own counter. Carry the credited balls without reporting them twice.
        if (recovered == null || machineTime == null) fresh else fresh.copy(
            carried = recovered.balls, toldBalls = recovered.balls, toldMs = recovered.ms,
            clock = fresh.clock.copy(runMs = recovered.ms), pausedAtLimit = recovered.pausedAtLimit,
            played = recovered.balls > 0)
    })
    val state = playback.asStateFlow()
    val pendingLeave = handle.getStateFlow<PendingLeave?>("leave", null)
    private var current: SessionState
        get() = playback.value
        set(value) { playback.value = value }

    init {
        handle.setSavedStateProvider("session") {
            val now = machineTime?.invoke() ?: SystemClock.elapsedRealtime()
            bundleOf("state" to prepareSessionStateForSave(current, original, now))
        }
    }

    private val waitingToPlay = MutableStateFlow(false)
    val playWhenLoaded = waitingToPlay.asStateFlow()

    fun requestLeave(action: PendingLeave, control: ControlState, connected: Boolean, feed: FeedState): Boolean {
        waitingToPlay.value = false
        val waitForIdle = connected && (control.mustStop(feed) || control.leaving)
        handle["leave"] = action.takeIf { waitForIdle }
        return waitForIdle
    }

    fun leaveAfterReport(active: Boolean, control: ControlState, connected: Boolean, feed: FeedState): PendingLeave? {
        val action = pendingLeave.value
        if (!active || !connected || !control.leaving) {
            if (action != null) handle["leave"] = null
            return null
        }
        if (feed != FeedState.Idle || control.mustStop(feed)) return null
        handle["leave"] = null
        return action ?: PendingLeave.Back
    }

    // A Play tap can wait for Apply. Link loss, an alert or leaving cancels it.
    fun playAfterReport(active: Boolean, program: Y1Program?, link: LinkState?, control: ControlState, ready: Boolean): Boolean {
        if (!waitingToPlay.value) return false
        val allowed = active && program != null && link?.connected != null && !link.noBall &&
            !control.leaving && pendingLeave.value == null
        if (allowed && control.pending != null) return false
        val loaded = allowed && control.configured && control.program == program
        if (loaded && !ready) return false
        waitingToPlay.value = false
        return loaded
    }

    fun markPlayed() { if (!current.played) current = current.copy(played = true) }
    fun countReported(count: Long?) {
        if (count != null && current.lastCount != count) current = current.copy(lastCount = count)
    }
    fun reloaded(count: Long) {
        current = current.copy(carried = current.carried + count, lastCount = null)
        waitingToPlay.value = true
    }

    // Preview and live playback have separate clocks, but share the edited sequence.
    fun syncSequence(steps: List<Step>, now: Long) {
        if (steps.isEmpty() || steps.size != original.size || nodes != null) return
        val before = visits(current)
        val after = steps.map { SessionVisit(it.feed.coerceIn(ProgramLevels.feed), it.count.coerceIn(ProgramLevels.count)) }
        if (before == after) return
        val settled = current.clock.at(now, before)
        val i = settled.visit
        val clock = if (settled.ballsAtVisit >= after[i].count)
            settled.copy(visit = (i + 1) % after.size, ballsAtVisit = 0, partialMs = 0)
        else settled.changePace(before[i], after[i])
        current = current.copy(feeds = IntArray(after.size) { after[it].feed }, counts = after.map { it.count }, clock = clock)
    }

    private var cachedFeeds: IntArray? = null
    private var cachedCounts: List<Int>? = null
    private var cachedVisits = original
    fun visits(state: SessionState): List<SessionVisit> {
        if (state.feeds !== cachedFeeds || state.counts !== cachedCounts) {
            cachedVisits = state.visitsOf(original)
            cachedFeeds = state.feeds
            cachedCounts = state.counts
        }
        return cachedVisits
    }

    fun changeFeed(slot: Int, feed: Int, now: Long) {
        val (feeds, clock) = changeSessionFeed(visits(current), current.feeds, current.clock, now, slot, feed,
            if (nodes != null) visitNodes else emptyList())
        val nodeFeeds = if (nodes != null && slot in current.nodeFeeds.indices)
            current.nodeFeeds.copyOf().also { it[slot] = feed } else current.nodeFeeds
        current = current.copy(feeds = feeds, nodeFeeds = nodeFeeds, clock = clock)
    }

    fun togglePreview(now: Long) {
        val clock = current.clock
        current = current.copy(clock = if (clock.sinceMs == null) clock.copy(sinceMs = now)
            else clock.at(now, visits(current)).copy(sinceMs = null))
    }

    fun pauseClock(now: Long) {
        waitingToPlay.value = false
        if (current.clock.sinceMs != null)
            current = current.copy(clock = current.clock.at(now, visits(current)).copy(sinceMs = null))
    }

    fun resumeMachineClock() {
        if (machineTime != null && current.clock.sinceMs == null)
            current = current.copy(clock = current.clock.copy(sinceMs = machineTime()))
    }

    suspend fun advanceClock(running: Boolean, time: () -> Long) {
        val clock = current.clock
        val since = clock.sinceMs ?: return
        if (original.isEmpty()) return
        val visits = visits(current)
        val now = time()
        if (now < since) {
            current = current.copy(clock = clock.copy(sinceMs = now))
            return
        }
        if (running) delay((since + clock.remainingMs(visits) - now).coerceAtLeast(0))
        if (current.clock == clock) current = current.copy(clock = clock.at(time(), visits))
    }

    fun rearmLimit() { if (current.pausedAtLimit) current = current.copy(pausedAtLimit = false) }

    fun reachLimit(now: Long, preview: Boolean): Boolean {
        if (current.pausedAtLimit) return false
        val clock = if (preview) current.clock.at(now, visits(current)).copy(sinceMs = null) else current.clock
        current = current.copy(pausedAtLimit = true, clock = clock)
        return true
    }

    fun reportProgress(count: Long?, now: Long, tell: (Int, Long) -> Unit) {
        val balls = current.machineCount(count) ?: 0
        val ms = current.clock.elapsedAt(now)
        val newBalls = (balls - current.toldBalls).coerceAtLeast(0)
        val newMs = (ms - current.toldMs).coerceAtLeast(0)
        if (balls != current.toldBalls || ms != current.toldMs)
            current = current.copy(toldBalls = balls, toldMs = ms)
        if (newBalls > 0 || newMs > 0) tell(newBalls.toInt(), newMs)
    }
}

internal fun SessionState.machineCount(count: Long?) =
    (count ?: lastCount)?.let { carried + it } ?: carried.takeIf { it > 0 }

/**
 * Saved under a [fingerprint] of the drill's visits and nodes, so a restore that does not match resets instead of
 * using stale indices.
 */
internal data class SessionState(
    val fingerprint: String,
    val feeds: IntArray,
    val nodeFeeds: IntArray,
    val selected: Int,
    val clock: SessionClock,
    val carried: Long = 0L,
    val lastCount: Long? = null,
    val toldBalls: Long = 0L,
    val toldMs: Long = 0L,
    val pausedAtLimit: Boolean = false,
    val played: Boolean = false,
    val counts: List<Int> = emptyList()
) : java.io.Serializable {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SessionState) return false
        return fingerprint == other.fingerprint &&
            feeds.contentEquals(other.feeds) &&
            nodeFeeds.contentEquals(other.nodeFeeds) &&
            selected == other.selected &&
            clock == other.clock &&
            carried == other.carried &&
            lastCount == other.lastCount &&
            toldBalls == other.toldBalls &&
            toldMs == other.toldMs &&
            pausedAtLimit == other.pausedAtLimit &&
            played == other.played && counts == other.counts
    }

    override fun hashCode(): Int {
        var result = fingerprint.hashCode()
        result = 31 * result + feeds.contentHashCode()
        result = 31 * result + nodeFeeds.contentHashCode()
        result = 31 * result + selected
        result = 31 * result + clock.hashCode()
        result = 31 * result + carried.hashCode()
        result = 31 * result + (lastCount?.hashCode() ?: 0)
        result = 31 * result + toldBalls.hashCode()
        result = 31 * result + toldMs.hashCode()
        result = 31 * result + pausedAtLimit.hashCode()
        result = 31 * result + played.hashCode()
        return 31 * result + counts.hashCode()
    }
}

internal fun sessionFingerprint(
    drill: Drill?,
    preset: Preset?,
    original: List<SessionVisit>,
    dynamicNodes: List<SessionNode>?,
    visitNodes: List<Int>
): String = buildString {
    append(drill?.id.orEmpty()).append('|')
    append(preset?.id.orEmpty()).append('|')
    original.forEachIndexed { i, visit ->
        if (i > 0) append(',')
        append(visit.feed).append('x').append(visit.count)
        if (visit.extraSeconds > 0) append('+').append(visit.extraSeconds)
    }
    append('|')
    dynamicNodes?.forEachIndexed { i, node ->
        if (i > 0) append(',')
        append(node.id).append(':').append(node.feed)
    }
    append('|')
    visitNodes.forEachIndexed { i, idx ->
        if (i > 0) append(',')
        append(idx)
    }
}

internal fun defaultSessionState(
    fingerprint: String,
    original: List<SessionVisit>,
    dynamicNodes: List<SessionNode>?,
    initialSelected: Int,
    machineBaselineMs: Long?
): SessionState {
    val slotCount = dynamicNodes?.size ?: original.size
    return SessionState(
        fingerprint = fingerprint,
        feeds = IntArray(original.size) { original[it].feed },
        nodeFeeds = IntArray(dynamicNodes?.size ?: 0) { dynamicNodes!![it].feed },
        selected = initialSelected.coerceIn(0, (slotCount - 1).coerceAtLeast(0)),
        clock = SessionClock(sinceMs = machineBaselineMs)
    )
}

private fun SessionState.visitsOf(original: List<SessionVisit>) = original.mapIndexed { i, visit ->
    visit.copy(feed = feeds.getOrNull(i) ?: visit.feed, count = counts.getOrNull(i) ?: visit.count)
}

internal fun prepareSessionStateForSave(
    state: SessionState,
    original: List<SessionVisit>,
    now: Long
): SessionState {
    val visits = state.visitsOf(original)
    // Settle the elapsed time and pause before saving, so time away is never counted on restore.
    val settled = state.clock.at(now, visits).copy(sinceMs = null)
    return state.copy(clock = settled)
}

internal fun restoreSessionState(
    saved: SessionState,
    expectedFingerprint: String,
    original: List<SessionVisit>,
    dynamicNodes: List<SessionNode>?,
    initialSelected: Int,
    machineBaselineMs: Long?
): SessionState {
    val nodeCount = dynamicNodes?.size ?: 0
    if (saved.fingerprint != expectedFingerprint || saved.feeds.size != original.size || saved.nodeFeeds.size != nodeCount) {
        return defaultSessionState(expectedFingerprint, original, dynamicNodes, initialSelected, machineBaselineMs)
    }
    val visits = saved.visitsOf(original)
    val slotCount = dynamicNodes?.size ?: visits.size
    // Restored preview sessions come back paused. Y1 mode takes its clock from the live feed report again.
    val restoredClock = saved.clock.normalized(visits).copy(sinceMs = machineBaselineMs)
    return saved.copy(
        feeds = saved.feeds.copyOf(),
        nodeFeeds = saved.nodeFeeds.copyOf(),
        selected = saved.selected.coerceIn(0, (slotCount - 1).coerceAtLeast(0)),
        clock = restoredClock
    )
}

/** Settles [clock] first, so the current ball's remaining wait scales if its pace changed. */
internal fun changeSessionFeed(
    visits: List<SessionVisit>,
    feeds: IntArray,
    clock: SessionClock,
    now: Long,
    selected: Int,
    feed: Int,
    visitNodes: List<Int> = emptyList()
): Pair<IntArray, SessionClock> {
    val baseFeeds = if (feeds.size == visits.size) feeds else IntArray(visits.size) { visits[it].feed }
    if (visits.isEmpty()) return baseFeeds to clock
    val settled = clock.at(now, visits)
    val affected: (Int) -> Boolean = if (visitNodes.size == visits.size && visitNodes.isNotEmpty()) {
        { visitNodes[it] == selected }
    } else {
        { it == selected }
    }
    val nextClock = if (settled.visit in visits.indices && affected(settled.visit)) {
        val current = visits[settled.visit]
        settled.changePace(current, current.copy(feed = feed))
    } else {
        settled
    }
    val nextFeeds = baseFeeds.copyOf()
    for (i in nextFeeds.indices) {
        if (affected(i)) nextFeeds[i] = feed
    }
    return nextFeeds to nextClock
}
