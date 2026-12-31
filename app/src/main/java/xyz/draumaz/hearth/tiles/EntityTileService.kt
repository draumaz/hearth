package xyz.draumaz.hearth.tiles

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.HearthApp
import xyz.draumaz.hearth.MainActivity
import xyz.draumaz.hearth.R
import xyz.draumaz.hearth.TileDialogActivity
import xyz.draumaz.hearth.ha.ConnectionState
import xyz.draumaz.hearth.ha.EntityKind
import xyz.draumaz.hearth.ha.EntityState
import xyz.draumaz.hearth.ha.KeepAlive
import xyz.draumaz.hearth.ha.isTransportFailure
import xyz.draumaz.hearth.ui.components.stateLabel
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A Quick Settings tile that switches one entity or opens a camera. Android only offers tiles an app
 * declares up front, so Hearth declares [SlotCount] of them ("Hearth 1" to "Hearth 6") and the
 * user binds each to an entity: from Settings, or by tapping a tile that has none yet.
 *
 * While the shade shows the tile it holds the session open and mirrors the entity's live state;
 * a tap takes the app's optimistic path, so the tile flips at once. A lock's tile locks straight
 * away, even from the lock screen (locking only ever secures the door), but asks for the phone
 * to be unlocked before it unlocks, as its device control does. A long press reaches
 * [TileDialogActivity] through `QS_TILE_PREFERENCES`, which shows the entity's controls in a
 * dialog over whatever app is currently on screen.
 */
abstract class EntityTileService(private val slot: Int) : TileService() {
    private val app get() = application as HearthApp
    private var listening: CoroutineScope? = null
    /** The entity this tile is bound to, as last seen while listening; main thread only. */
    private var boundId: String? = null
    /** The custom icon glyph for [boundId], if any; main thread only. */
    private var boundGlyph: String? = null

    private var lastFace: TileFace? = null
    private var settle: Job? = null

    override fun onStartListening() {
        super.onStartListening()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        listening?.cancel()
        listening = scope
        lastFace = null
        scope.launch {
            combine(app.settings.settings.map { it.qsTiles[slot] }, app.ha.credentials.map { it != null }) { id, signedIn -> id to signedIn }
                .distinctUntilChanged()
                .collectLatest { (id, signedIn) ->
                    boundId = id
                    when {
                        !signedIn -> show(Tile.STATE_UNAVAILABLE, "Hearth", "Sign in to Hearth")
                        id == null -> show(Tile.STATE_INACTIVE, "Hearth $slot", "Tap to choose")
                        else -> mirror(id)
                    }
                }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        settle = null
        super.onStopListening()
    }

    /** Follows [id]'s state onto the tile, holding the session open meanwhile. */
    private suspend fun mirror(id: String) {
        val release = app.ha.hold()
        try {
            combine(
                app.ha.entities.map { it[id] }.distinctUntilChanged { a, b -> a === b },
                app.ha.connection.map { it is ConnectionState.Connected }.distinctUntilChanged(),
                app.settings.settings.map { it.entityIcons[id] to it.cameraNames[id] }.distinctUntilChanged(),
            ) { entity, connected, appearance -> Triple(entity, connected, appearance) }
                .collect { (entity, connected, appearance) ->
                    val (glyph, nickname) = appearance
                    boundGlyph = glyph
                    // The previous session's missing/unavailable state isn't authoritative.
                    // Connected is published after each snapshot, unlike the process-wide loaded flag.
                    when {
                        !connected && (entity == null || entity.isUnavailable) -> showSyncing()
                        entity != null -> show(entity, glyph, nickname ?: entity.name)
                        id !in app.ha.entities.value -> show(Tile.STATE_UNAVAILABLE, id, "Not found")
                    }
                }
        } finally {
            release()
        }
    }

    private fun showSyncing() {
        // SystemUI drops clicks on an unavailable tile. Clear that stale flag on the
        // first bind, even when the server hasn't sent any states to this process yet.
        val tile = qsTile ?: return
        if (tile.state == Tile.STATE_UNAVAILABLE) tile.state = Tile.STATE_INACTIVE
        lastFace = null
        tile.subtitle = "Syncing…"
        tile.stateDescription = tile.subtitle
        tile.updateTile()
    }

    private fun show(e: EntityState, glyph: String? = boundGlyph, label: String = e.name) {
        val unit = app.ha.config.value?.temperatureUnit ?: "°C"
        val tile = qsTile ?: return
        val state = when {
            e.isUnavailable -> Tile.STATE_UNAVAILABLE
            e.isActive -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        val subtitle = if (e.kind == EntityKind.Camera && !e.isUnavailable) "View camera" else e.stateLabel(unit)
        // showGuess, the repository prediction and the confirmed update often look identical.
        // Reposting the drawable can restart its animation in SystemUI.
        val face = TileFace(e.entityId, glyph, TileMotion.of(e, glyph), state)
        val previous = lastFace
        val unchanged = face == previous
        if (unchanged && tile.label == label && tile.subtitle == subtitle) return
        tile.label = label
        tile.subtitle = subtitle
        tile.stateDescription = subtitle
        tile.state = state
        // An immediate brightness report or lock confirmation can change the subtitle
        // mid-swing. Publish it with the resting icon instead of cutting the motion short.
        if (unchanged && settle?.isActive == true) return
        settle?.cancel()
        lastFace = face
        val animate = listening != null && Build.VERSION.SDK_INT >= 37 &&
            face.transitionsFrom(previous) && ValueAnimator.areAnimatorsEnabled()
        tile.icon = TileIcons.of(this, e, glyph, animate)
        tile.updateTile()
        if (animate) {
            // SystemUI may recreate a cached animation at frame zero on the next expansion.
            settle = listening?.launch {
                // Allow for frame scheduling on a busy shade (the longest sequence is 552 ms).
                delay(750)
                tile.icon = TileIcons.of(this@EntityTileService, e, glyph)
                tile.updateTile()
            }
        }
    }

    private fun show(state: Int, label: String, subtitle: String) {
        val tile = qsTile ?: return
        settle?.cancel()
        lastFace = null
        tile.label = label
        tile.subtitle = subtitle
        tile.stateDescription = subtitle
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile)
        tile.state = state
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        // Capture the rendered face before suspending. The SystemUI copy can outlive both
        // the process and its binding, and a fresh tile defaults to inactive.
        val shown = when (qsTile?.state) {
            Tile.STATE_ACTIVE -> true
            Tile.STATE_INACTIVE -> false
            else -> null
        }
        // A lock doesn't unlock from the lock screen: the user unlocks the phone, then it runs.
        // Locking needs no such step. Decided here, while the click is current, when the binding
        // is already known.
        val known = boundId
        if (known != null && isLock(known) && isLocked && shown != true) {
            unlockThen { act(shown = null) }
            return
        }
        act(shown, lastFace?.entityId.takeIf { app.ha.connection.value is ConnectionState.Connected })
    }

    /**
     * Runs [block] once the user unlocks the phone. SystemUI hands [unlockAndRun]'s callback
     * only to a bound tile, and a tile is unbound soon after the shade closes, so on its own the
     * callback can wait until the shade is next opened: the tap seems to do nothing, then fires
     * minutes later. The unlock itself is broadcast at once ([UnlockWatch]), so whichever arrives
     * first runs it, and only once.
     */
    private fun unlockThen(block: () -> Unit) {
        val once = AtomicBoolean(false)
        var watch: Job? = null
        val run = {
            if (once.compareAndSet(false, true)) {
                watch?.cancel()
                block()
            }
        }
        watch = UnlockWatch.arm(app, run)
        unlockAndRun { run() }
    }

    /**
     * The app's scope, not the listening one: closing the shade mid-call shouldn't cancel it.
     * [KeepAlive] stops the process being frozen once the shade is gone and the call is still out.
     */
    private fun act(shown: Boolean?, liveId: String? = null) = app.appScope.launch {
        KeepAlive.during(app) {
            val id = app.settings.settings.first().qsTiles[slot]
            if (id == null || app.ha.credentials.value == null) {
                openApp(Intent(this@EntityTileService, MainActivity::class.java).putExtra(MainActivity.EXTRA_TILE_SLOT, slot))
                return@during
            }
            // Resolve the slot again in the dialog, exactly as SystemUI does on long press.
            // A camera must never fall through to the generic on/off service call.
            if (opensCamera(id)) {
                openApp(Intent(this@EntityTileService, TileDialogActivity::class.java)
                    .setAction(TileDialogActivity.TileServiceAction)
                    .putExtra(Intent.EXTRA_COMPONENT_NAME, component(this@EntityTileService, slot)))
                return@during
            }
            val target = tileTarget(id, liveId, shown)
            // Tapped before the tile learned its binding: still unlock first, unless it's locking.
            if (isLock(id) && target == null && keyguardLocked()) {
                unlockThen { app.appScope.launch { KeepAlive.during(app) { toggle(id, target = null) } } }
                return@during
            }
            if (target != null) showGuess(id, target)
            if (!toggle(id, target)) showFailure(id, target?.not())
        }
    }

    /** Switches [id] to [target] (or, with none, away from its live state); true if HA took it. */
    private suspend fun toggle(id: String, target: Boolean?): Boolean {
        val release = app.ha.hold()
        try {
            // Without a live face, let HA switch the actual device as soon as it accepts
            // commands. A lost acknowledgement must never cause a second toggle.
            if (target == null && canToggleDirectly(id)) {
                if (!app.ha.awaitReady(ActionTimeoutMs)) return false
                return app.ha.call("homeassistant", "toggle", listOf(id)).isSuccess
            }
            val deadline = SystemClock.elapsedRealtime() + ActionTimeoutMs
            repeat(2) { attempt ->
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0) return false
                val result = if (target != null) {
                    if (!app.ha.awaitReady(remaining)) return false
                    if (isLock(id)) app.ha.call("lock", "lock", listOf(id), predict = { it.copy(state = "locking") })
                    else switch(id.substringBefore('.'), id, target)
                } else {
                    if (!app.ha.awaitConnected(remaining)) return false
                    val e = app.ha.entities.value[id]?.takeIf { !it.isUnavailable } ?: return false
                    if (e.kind == EntityKind.Lock) {
                        // The last guard: whatever got here, a lock doesn't move while the phone is locked.
                        if (keyguardLocked()) return false
                        // Anything but locked (unlocked, open, jammed) locks; HA has no lock toggle.
                        val unlock = e.state == "locked"
                        app.ha.call("lock", if (unlock) "unlock" else "lock", listOf(id), predict = { it.copy(state = if (unlock) "unlocking" else "locking") })
                    } else if (e.domain == "valve") {
                        app.ha.call("valve", "toggle", listOf(id))
                    } else {
                        switch(e.domain, id, e.state != "on")
                    }
                }
                if (result.isSuccess) return true
                if (attempt > 0 || !result.isTransportFailure()) return false
            }
            return false
        } finally {
            release()
        }
    }

    /** Explicit turn_on/turn_off, so a retry after a mid-call network switch is idempotent. */
    private suspend fun switch(domain: String, id: String, on: Boolean) =
        app.ha.call(domain, if (on) "turn_on" else "turn_off", listOf(id), predict = { it.copy(state = if (on) "on" else "off") })

    /**
     * Flips the tile at once. With the entity known, the call's own prediction follows within a
     * frame; in a fresh process (no states yet) this is all the tile has until they load.
     */
    private fun showGuess(id: String, on: Boolean) {
        if (id != boundId) return
        val lock = isLock(id)
        val e = app.ha.entities.value[id]
        if (e != null) {
            show(e.copy(state = if (lock) "locking" else if (on) "on" else "off"))
            return
        }
        val tile = qsTile ?: return
        settle?.cancel()
        lastFace = null
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = if (lock) "Locking…" else if (on) "On" else "Off"
        tile.stateDescription = tile.subtitle
        tile.updateTile()
    }

    /** Puts the tile back after a call that never reached Home Assistant, saying so. */
    private fun showFailure(id: String, was: Boolean?) {
        if (id != boundId) return
        val tile = qsTile ?: return
        app.ha.entities.value[id]?.let(::show)
        if (was != null && app.ha.entities.value[id] == null) tile.state = if (was) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle = "Couldn't connect"
        tile.stateDescription = tile.subtitle
        tile.updateTile()
    }

    private fun isLock(id: String) = id.substringBefore('.') == "lock"

    /** The keyguard as the system has it now; unlike [isLocked], fine after the tile is unbound. */
    private fun keyguardLocked() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: true

    private fun openApp(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, slot, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            // Before 14 this is the only way; the PendingIntent one doesn't exist yet.
            @Suppress("DEPRECATION")
            @SuppressLint("StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        const val SlotCount = 6
        private const val ActionTimeoutMs = 10_000L

        private val services = listOf(
            EntityTile1::class.java, EntityTile2::class.java, EntityTile3::class.java,
            EntityTile4::class.java, EntityTile5::class.java, EntityTile6::class.java,
        )

        fun component(context: Context, slot: Int) = ComponentName(context, services[slot - 1])

        /** The slot of a tile's [component], as `QS_TILE_PREFERENCES` names it. */
        fun slotOf(component: ComponentName?): Int? =
            services.indexOfFirst { it.name == component?.className }.takeIf { it >= 0 }?.plus(1)

        /** Whether [e] has a Quick Settings action. */
        fun tileable(e: EntityState): Boolean =
            e.kind == EntityKind.Light || e.kind == EntityKind.Fan || e.kind == EntityKind.Toggle ||
                e.kind == EntityKind.Lock || e.kind == EntityKind.Camera

        /** Asks the system to re-bind [slot]'s tile, so a new choice shows without opening the shade twice. */
        fun refresh(context: Context, slot: Int) = requestListeningState(context, component(context, slot))
    }
}

internal fun opensCamera(id: String): Boolean = id.startsWith("camera.")

// A displayed unlocked door only ever means "lock", even if the display is stale.
// The opposite direction always requires the existing live-state and keyguard checks.
internal fun tileTarget(id: String, liveId: String?, shown: Boolean?): Boolean? = when {
    id.startsWith("lock.") -> false.takeIf { shown == true }
    opensCamera(id) || id.startsWith("valve.") || id != liveId -> null
    else -> shown?.not()
}

internal fun canToggleDirectly(id: String): Boolean = when (id.substringBefore('.')) {
    "light", "switch", "input_boolean", "fan" -> true
    else -> false
}

// The manifest needs one class per tile.
class EntityTile1 : EntityTileService(1)
class EntityTile2 : EntityTileService(2)
class EntityTile3 : EntityTileService(3)
class EntityTile4 : EntityTileService(4)
class EntityTile5 : EntityTileService(5)
class EntityTile6 : EntityTileService(6)
