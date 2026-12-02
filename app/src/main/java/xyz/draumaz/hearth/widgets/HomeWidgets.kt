package xyz.draumaz.hearth.widgets

import android.app.KeyguardManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import xyz.draumaz.hearth.HearthApp
import xyz.draumaz.hearth.MainActivity
import xyz.draumaz.hearth.R
import xyz.draumaz.hearth.data.Settings
import xyz.draumaz.hearth.ha.ConnectionState
import xyz.draumaz.hearth.ha.isTransportFailure
import xyz.draumaz.hearth.ha.quickAction
import xyz.draumaz.hearth.shared.EntityActionRequest
import xyz.draumaz.hearth.shared.EntityStatesSnapshot
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.HaEntityState
import xyz.draumaz.hearth.shared.HaServiceMapper
import xyz.draumaz.hearth.shared.WatchJson
import xyz.draumaz.hearth.ha.predictedState
import xyz.draumaz.hearth.ui.nicknamed
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Hearth's home screen widgets, the phone's versions of the watch's two tiles:
 *
 * - Controls ([ControlsWidget]): glyph-only scallop buttons, filled when on and outlined when
 *   off, one tap each through the same quick action as the watch. While the app's session is
 *   open (the app, a Quick Settings tile, the watch) every change to the widget's entities is
 *   redrawn as it happens; otherwise the widget keeps its last states (cached here, so a cold
 *   process redraws them rather than blanks), and a tap opens the session just long enough.
 * - Camera ([CameraWidget]): a still from one camera with its name, Live (the app's full-screen
 *   camera) and Refresh, and when the picture was taken. Stills come over plain HTTP, so a
 *   refresh needs no WebSocket session.
 *
 * RemoteViews can't run the tile's spring and gear-spin, so a tap shows its outcome at once
 * (an optimistic state, as the watch's tile does) without them.
 */
@OptIn(FlowPreview::class)
class HomeWidgets(private val app: HearthApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ha get() = app.ha
    private val manager by lazy { AppWidgetManager.getInstance(app) }
    private val prefs by lazy { app.getSharedPreferences("hearth_widgets", Context.MODE_PRIVATE) }
    private val frameFile get() = File(app.filesDir, "widget_camera.jpg")
    private val renderLock = Mutex()
    private val cameraLock = Mutex()

    /** Taps shown before the session could take them: entity id to (predicted state, when). */
    private val pending = ConcurrentHashMap<String, Pair<String, Long>>()
    @Volatile private var refreshing = false

    /** Follows the session and settings onto any widgets there are. Called once, at app start. */
    fun start() {
        scope.launch {
            combine(ha.credentials, app.settings.settings, ha.entities) { creds, settings, entities ->
                Triple(creds != null, settings.dynamicColor, widgetEntityIds(settings).map { id -> entities[id]?.let { it.state to it.name } })
            }
                .distinctUntilChanged()
                .debounce(100)
                .collect { if (controlsIds().isNotEmpty()) renderControls() }
        }
        scope.launch {
            combine(ha.credentials, app.settings.settings, ha.entities) { creds, settings, entities ->
                val id = widgetCameraId(settings, entities)
                CameraKey(creds != null, id, id?.let { entities[it]?.nicknamed(settings)?.name }, settings.dynamicColor)
            }
                .distinctUntilChanged()
                .debounce(300)
                .collect { key ->
                    if (cameraIds().isEmpty()) return@collect
                    val stored = prefs.getString(KeyCameraEntity, null)
                    val age = System.currentTimeMillis() - prefs.getLong(KeyCameraTime, 0L)
                    if (key.signedIn && key.cameraId != null && (stored != key.cameraId || age > StaleFrameMs)) refreshCamera()
                    else renderCamera()
                }
        }
        // Whenever the session (re)connects, a camera widget's old picture is brought up to date.
        scope.launch {
            ha.connection.drop(1).filter { it == ConnectionState.Connected }.collect {
                val age = System.currentTimeMillis() - prefs.getLong(KeyCameraTime, 0L)
                if (cameraIds().isNotEmpty() && age > StaleFrameMs) refreshCamera()
            }
        }
    }

    /** Runs [block] for a widget broadcast, keeping the receiver alive (within its limit) until it's done. */
    internal fun handle(pendingResult: android.content.BroadcastReceiver.PendingResult, block: suspend HomeWidgets.() -> Unit) {
        scope.launch {
            try {
                withTimeoutOrNull(BroadcastBudgetMs) { block() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "Widget update failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun controlsIds(): IntArray = manager.getAppWidgetIds(ComponentName(app, ControlsWidget::class.java))
    private fun cameraIds(): IntArray = manager.getAppWidgetIds(ComponentName(app, CameraWidget::class.java))

    // -------------------------------------------------------------------------------------------
    // Controls
    // -------------------------------------------------------------------------------------------

    /** A periodic update: the live states if the session can be had in time, else the cached ones. */
    suspend fun updateControls(ids: IntArray? = null) {
        if (ha.credentials.value == null) return renderControls(ids)
        val release = ha.hold()
        try {
            ha.awaitConnected(SessionWaitMs)
            renderControls(ids)
        } finally {
            release()
        }
    }

    suspend fun tap(entityId: String) {
        if (ha.credentials.value == null) {
            openApp(null)
            return
        }
        val domain = entityId.substringBefore('.')
        // As the Quick Settings tile does, a lock doesn't move while the phone is locked.
        if (domain == "lock" && app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        val known = ha.entities.value[entityId]?.state ?: readStates()[entityId]?.state
        val service = HaServiceMapper.resolveAction(EntityActionRequest(entityId, currentState = known)).service
        if (domain !in HaEntityConfig.MOMENTARY_DOMAINS) {
            predictedState(service)?.let { pending[entityId] = it to System.currentTimeMillis() }
            renderControls()
        }
        val release = ha.hold()
        try {
            val deadline = SystemClock.elapsedRealtime() + SessionWaitMs
            var ready = false
            var result: Result<Unit> = Result.failure(IllegalStateException())
            repeat(2) { attempt ->
                val remaining = deadline - SystemClock.elapsedRealtime()
                if (remaining <= 0 || !ha.awaitConnected(remaining)) return@repeat
                ready = true
                result = ha.quickAction(entityId, known)
                if (result.isSuccess || attempt > 0 || !result.isTransportFailure()) return@repeat
            }
            // From here the session's own optimistic state (or the rollback) is what shows.
            pending.remove(entityId)
            renderControls()
            if (result.isFailure) {
                val message = if (ready) result.exceptionOrNull()?.message ?: "Home Assistant refused that" else "Couldn't reach Home Assistant"
                withContext(Dispatchers.Main) { Toast.makeText(app, message, Toast.LENGTH_SHORT).show() }
            }
        } finally {
            pending.remove(entityId)
            release()
        }
    }

    suspend fun renderControls(only: IntArray? = null) = renderLock.withLock {
        val ids = only ?: controlsIds()
        if (ids.isEmpty()) return@withLock
        val settings = app.settings.settings.first()
        val signedIn = ha.credentials.value != null
        val entityIds = widgetEntityIds(settings)
        val live = ha.entities.value
        val cached = readStates()
        val now = System.currentTimeMillis()
        val states = entityIds.map { id ->
            val base = live[id]?.let { HaEntityState(it.entityId, it.state, it.name, it.domain) } ?: cached[id]
            val guess = pending[id]?.takeIf { now - it.second < PendingMs }?.first
            if (guess != null) (base ?: HaEntityState(id, guess)).copy(state = guess) else base
        }
        if (entityIds.isNotEmpty() && entityIds.all { it in live }) writeStates(states.filterNotNull())
        val palette = Palette(app, dynamic(settings))
        for (id in ids) {
            val (w, h) = sizeDp(id)
            manager.updateAppWidget(id, controlsViews(palette, signedIn, entityIds, states, w, h))
        }
    }

    private fun controlsViews(
        palette: Palette,
        signedIn: Boolean,
        entityIds: List<String>,
        states: List<HaEntityState?>,
        widthDp: Float,
        heightDp: Float,
    ): RemoteViews {
        val rv = RemoteViews(app.packageName, R.layout.widget_controls)
        rv.setInt(android.R.id.background, "setBackgroundResource", palette.background)
        rv.removeAllViews(R.id.widget_grid)
        if (!signedIn || entityIds.isEmpty()) {
            rv.setViewVisibility(R.id.widget_message, View.VISIBLE)
            rv.setTextViewText(R.id.widget_message, if (!signedIn) "Sign in to Hearth" else "Choose buttons in Hearth's settings")
            palette.onSurfaceVariant.applyTo(rv, R.id.widget_message, "setTextColor")
            rv.setOnClickPendingIntent(R.id.widget_message, openAppIntent(null))
            return rv
        }
        rv.setViewVisibility(R.id.widget_message, View.GONE)

        // The grid fits the space inside the widget's own 8dp padding.
        val w = widthDp - 16f
        val h = heightDp - 16f
        val grid = widgetGrid(entityIds.size, w, h)
        val density = app.resources.displayMetrics.density
        var slot = 0
        for (count in grid.rows) {
            val row = RemoteViews(app.packageName, R.layout.widget_controls_row)
            // Short rows are padded to the full row's width, so every button is the same size.
            repeat(grid.columns - count) { row.addView(R.id.widget_row, RemoteViews(app.packageName, R.layout.widget_controls_gap)) }
            repeat(count) {
                val button = button(palette, slot, entityIds[slot], states[slot])
                if (grid.stagger) {
                    // The watch's diagonal: the first sits low, the second high.
                    val size = min(w / 2f, h)
                    val offset = (min(h - size, size * 0.3f) * density).roundToInt()
                    val pad = (3 * density).roundToInt()
                    if (slot == 0) button.setViewPadding(R.id.widget_button, pad, pad + offset, pad, pad)
                    else button.setViewPadding(R.id.widget_button, pad, pad, pad, pad + offset)
                }
                row.addView(R.id.widget_row, button)
                slot++
            }
            repeat(grid.columns - count) { row.addView(R.id.widget_row, RemoteViews(app.packageName, R.layout.widget_controls_gap)) }
            rv.addView(R.id.widget_grid, row)
        }
        return rv
    }

    private fun button(palette: Palette, slot: Int, entityId: String, state: HaEntityState?): RemoteViews {
        val domain = entityId.substringBefore('.')
        val momentary = domain in HaEntityConfig.MOMENTARY_DOMAINS
        val on = state?.isOn == true
        val filled = !momentary && on
        val unavailable = state?.isUnavailable == true
        val (filledRes, outlinedRes) = WidgetScallops[slot % WidgetScallops.size]

        val rv = RemoteViews(app.packageName, R.layout.widget_controls_button)
        rv.setImageViewResource(R.id.widget_scallop, if (filled) filledRes else outlinedRes)
        rv.setImageViewResource(R.id.widget_glyph, widgetGlyph(domain, on))
        when {
            filled -> { palette.primary.applyTo(rv, R.id.widget_scallop); palette.onPrimary.applyTo(rv, R.id.widget_glyph) }
            unavailable -> { palette.disabled.applyTo(rv, R.id.widget_scallop); palette.disabled.applyTo(rv, R.id.widget_glyph) }
            else -> { palette.outline.applyTo(rv, R.id.widget_scallop); palette.onSurface.applyTo(rv, R.id.widget_glyph) }
        }
        val name = state?.friendlyName?.takeIf { it != entityId } ?: entityId
        rv.setContentDescription(
            R.id.widget_button,
            when {
                unavailable -> "$name, unavailable"
                momentary -> name
                else -> "$name, ${state?.state ?: "unknown"}"
            },
        )
        val tap = Intent(app, ControlsWidget::class.java)
            .setAction(ControlsWidget.ACTION_TAP)
            // Distinct data per entity, so each button keeps its own PendingIntent.
            .setData(Uri.fromParts("hearth-widget", "tap/$entityId", null))
            .putExtra(ControlsWidget.EXTRA_ENTITY, entityId)
        rv.setOnClickPendingIntent(
            R.id.widget_button,
            PendingIntent.getBroadcast(app, 0, tap, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        return rv
    }

    private fun readStates(): Map<String, HaEntityState> =
        prefs.getString(KeyStates, null)
            ?.let { runCatching { WatchJson.decodeFromString<EntityStatesSnapshot>(it) }.getOrNull() }
            ?.states?.associateBy { it.entityId }
            .orEmpty()

    private fun writeStates(states: List<HaEntityState>) {
        if (readStates().values.toList() == states) return
        prefs.edit { putString(KeyStates, WatchJson.encodeToString(EntityStatesSnapshot.serializer(), EntityStatesSnapshot(states, System.currentTimeMillis()))) }
    }

    // -------------------------------------------------------------------------------------------
    // Camera
    // -------------------------------------------------------------------------------------------

    /** Fetches a fresh still for the camera widgets, server-scaled to the widest of them. */
    suspend fun refreshCamera() = cameraLock.withLock {
        val ids = cameraIds()
        if (ids.isEmpty()) return@withLock
        val settings = app.settings.settings.first()
        val cameraId = widgetCameraId(settings, ha.entities.value)
        if (ha.credentials.value == null || cameraId == null) return@withLock renderCamera()
        refreshing = true
        renderCamera()
        val density = app.resources.displayMetrics.density
        val width = (ids.maxOf { sizeDp(it).first } * density).roundToInt().coerceIn(240, MaxFramePx)
        val result = ha.cameraBytes(cameraId, width)
        result.onSuccess { bytes ->
            withContext(Dispatchers.IO) { frameFile.writeBytes(bytes) }
            prefs.edit {
                putString(KeyCameraEntity, cameraId)
                putLong(KeyCameraTime, System.currentTimeMillis())
                remove(KeyCameraError)
            }
        }.onFailure { e ->
            prefs.edit { putString(KeyCameraError, e.message ?: "Camera unreachable") }
        }
        refreshing = false
        renderCamera()
    }

    suspend fun renderCamera(only: IntArray? = null) = renderLock.withLock {
        val ids = only ?: cameraIds()
        if (ids.isEmpty()) return@withLock
        val settings = app.settings.settings.first()
        val entities = ha.entities.value
        val signedIn = ha.credentials.value != null
        val cameraId = widgetCameraId(settings, entities)
        val liveName = cameraId?.let { entities[it]?.nicknamed(settings)?.name }
        if (liveName != null) prefs.edit { putString(KeyCameraName, liveName) }
        val name = liveName ?: settings.cameraNames[cameraId] ?: prefs.getString(KeyCameraName, null) ?: "Camera"
        val hasFrame = cameraId != null && prefs.getString(KeyCameraEntity, null) == cameraId && frameFile.exists()
        val palette = Palette(app, dynamic(settings))
        val density = app.resources.displayMetrics.density
        for (id in ids) {
            val (w, h) = sizeDp(id)
            val picture = if (hasFrame) withContext(Dispatchers.IO) { decodeFrame((w * density).roundToInt(), (h * density).roundToInt()) } else null
            manager.updateAppWidget(id, cameraViews(palette, signedIn, cameraId, name, picture))
        }
    }

    private fun cameraViews(palette: Palette, signedIn: Boolean, cameraId: String?, name: String, picture: Bitmap?): RemoteViews {
        val rv = RemoteViews(app.packageName, R.layout.widget_camera)
        rv.setInt(android.R.id.background, "setBackgroundResource", palette.background)
        palette.onSurfaceVariant.applyTo(rv, R.id.widget_message, "setTextColor")
        val error = prefs.getString(KeyCameraError, null)

        if (!signedIn || cameraId == null) {
            rv.setTextViewText(R.id.widget_message, if (!signedIn) "Sign in to Hearth" else "Pick a camera in Hearth's settings")
            rv.setViewVisibility(R.id.widget_message, View.VISIBLE)
            for (v in listOf(R.id.widget_picture, R.id.widget_title, R.id.widget_live, R.id.widget_refresh, R.id.widget_age)) {
                rv.setViewVisibility(v, View.GONE)
            }
            rv.setOnClickPendingIntent(android.R.id.background, openAppIntent(null))
            return rv
        }

        if (picture != null) {
            rv.setImageViewBitmap(R.id.widget_picture, picture)
            rv.setViewVisibility(R.id.widget_message, View.GONE)
        } else {
            rv.setViewVisibility(R.id.widget_picture, View.GONE)
            rv.setViewVisibility(R.id.widget_message, View.VISIBLE)
            rv.setTextViewText(R.id.widget_message, error ?: if (refreshing) "" else "Tap Refresh for a picture")
        }
        rv.setTextViewText(R.id.widget_title, name)
        rv.setContentDescription(android.R.id.background, "$name camera. Opens it live")
        rv.setInt(R.id.widget_live, "setBackgroundResource", palette.pill)
        palette.onPrimary.applyTo(rv, R.id.widget_live, "setTextColor")

        val time = prefs.getLong(KeyCameraTime, 0L)
        val (age, isError) = when {
            refreshing -> "Refreshing…" to false
            error != null -> error.take(28) to true
            picture != null && time > 0 -> "Updated ${DateFormat.getTimeFormat(app).format(time)}" to false
            else -> null to false
        }
        rv.setViewVisibility(R.id.widget_age, if (age == null) View.GONE else View.VISIBLE)
        rv.setTextViewText(R.id.widget_age, age.orEmpty())
        rv.setTextColor(R.id.widget_age, app.getColor(if (isError) R.color.widget_on_scrim_error else R.color.widget_on_scrim_muted))

        val live = openAppIntent(cameraId)
        rv.setOnClickPendingIntent(android.R.id.background, live)
        rv.setOnClickPendingIntent(R.id.widget_live, live)
        rv.setOnClickPendingIntent(
            R.id.widget_refresh,
            PendingIntent.getBroadcast(
                app, 0,
                Intent(app, CameraWidget::class.java).setAction(CameraWidget.ACTION_REFRESH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        return rv
    }

    /** The stored still, decoded no larger than needed to cover a [width] × [height] px widget. */
    private fun decodeFrame(width: Int, height: Int): Bitmap? = runCatching {
        val path = frameFile.path
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width && bounds.outHeight / (sample * 2) >= height) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.onFailure { Log.w(TAG, "Couldn't read the widget's camera still", it) }.getOrNull()

    // -------------------------------------------------------------------------------------------

    /** The widget's size in dp: portrait's width and height, as most launchers lay out. */
    private fun sizeDp(id: Int): Pair<Float, Float> {
        val o = manager.getAppWidgetOptions(id)
        val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 250
        val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 110
        return w.toFloat() to h.toFloat()
    }

    private fun dynamic(settings: Settings) = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun openAppIntent(entityId: String?): PendingIntent {
        val intent = Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (entityId != null) {
            intent.putExtra(MainActivity.EXTRA_ENTITY, entityId)
            intent.data = Uri.fromParts("hearth-widget", "open/$entityId", null)
        }
        return PendingIntent.getActivity(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private suspend fun openApp(entityId: String?) = withContext(Dispatchers.Main) {
        runCatching { openAppIntent(entityId).send() }
    }

    private data class CameraKey(val signedIn: Boolean, val cameraId: String?, val name: String?, val dynamic: Boolean)

    private companion object {
        const val TAG = "HomeWidgets"
        /** Broadcast receivers get about ten seconds; this leaves room to finish. */
        const val BroadcastBudgetMs = 9_000L
        const val SessionWaitMs = 7_000L
        /** How long a tap's guess shows before the session takes over (or gives up). */
        const val PendingMs = 10_000L
        /** An older still is refreshed when the session connects or the widget's camera is redrawn. */
        const val StaleFrameMs = 10 * 60_000L
        const val MaxFramePx = 1080
        const val KeyStates = "states"
        const val KeyCameraEntity = "camera_entity"
        const val KeyCameraTime = "camera_time"
        const val KeyCameraError = "camera_error"
        const val KeyCameraName = "camera_name"
    }
}

/** A colour role for both themes: the launcher picks per its own dark mode (12+), so a theme switch needs no redraw. */
internal class Tone(private val light: Int, private val dark: Int, private val current: Int) {
    fun applyTo(rv: RemoteViews, viewId: Int, method: String = "setColorFilter") {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) rv.setColorInt(viewId, method, light, dark)
        else rv.setInt(viewId, method, current)
    }
}

/** The widgets' colours: the wallpaper's ([dynamic], 12+) or Hearth's own warm palette. */
internal class Palette(private val context: Context, private val dynamic: Boolean) {
    private val lightCtx = context.withNight(false)
    private val darkCtx = context.withNight(true)

    val background = if (dynamic) R.drawable.widget_background_dyn else R.drawable.widget_background
    val pill = if (dynamic) R.drawable.widget_pill_primary_dyn else R.drawable.widget_pill_primary
    val primary = tone(R.color.widget_dyn_primary, R.color.widget_primary)
    val onPrimary = tone(R.color.widget_dyn_on_primary, R.color.widget_on_primary)
    val outline = tone(R.color.widget_dyn_outline, R.color.widget_outline)
    val onSurface = tone(R.color.widget_dyn_on_surface, R.color.widget_on_surface)
    val onSurfaceVariant = tone(R.color.widget_dyn_on_surface_variant, R.color.widget_on_surface_variant)
    val disabled = tone(R.color.widget_dyn_on_surface, R.color.widget_on_surface, alpha = 0.3f)

    private fun tone(dyn: Int, own: Int, alpha: Float = 1f): Tone {
        val res = if (dynamic) dyn else own
        fun Context.resolve(): Int {
            val c = getColor(res)
            return if (alpha < 1f) (c and 0xFFFFFF) or ((alpha * 255).roundToInt() shl 24) else c
        }
        return Tone(lightCtx.resolve(), darkCtx.resolve(), context.resolve())
    }

    private companion object {
        fun Context.withNight(night: Boolean): Context {
            val config = Configuration(resources.configuration)
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            return createConfigurationContext(config)
        }
    }
}
