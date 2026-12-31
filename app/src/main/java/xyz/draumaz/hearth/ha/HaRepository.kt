package xyz.draumaz.hearth.ha

import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import android.os.SystemClock
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.toByteString
import xyz.draumaz.hearth.data.CredentialStore
import xyz.draumaz.hearth.data.Credentials
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * The app's one link to Home Assistant. It keeps a WebSocket session open while the app is in
 * the foreground (and for a short grace period after), mirrors every entity's state from it,
 * and reconnects with backoff, or straight away when the network comes back.
 *
 * All entity-state mutation happens on one single-threaded dispatcher, into a plain HashMap.
 * A snapshot of it is published at most every [EmitIntervalMs], so a burst of sensor updates
 * costs one recomposition, not dozens.
 */
class HaRepository(
    context: Context,
    private val credentialStore: CredentialStore,
    private val scope: CoroutineScope,
) {
    private val app = context.applicationContext

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        // Notices a dead socket (NAT drop or VPN roam without a FIN) within ~30s.
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val stateDispatcher = Dispatchers.Default.limitedParallelism(1)

    private val _credentials = MutableStateFlow(credentialStore.load())
    val credentials: StateFlow<Credentials?> = _credentials.asStateFlow()

    private val _connection = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connection: StateFlow<ConnectionState> = _connection.asStateFlow()

    private val _entities = MutableStateFlow<Map<String, EntityState>>(emptyMap())
    val entities: StateFlow<Map<String, EntityState>> = _entities.asStateFlow()

    private val _registry = MutableStateFlow(Registry())
    val registry: StateFlow<Registry> = _registry.asStateFlow()

    private val _config = MutableStateFlow<HaConfig?>(null)
    val config: StateFlow<HaConfig?> = _config.asStateFlow()

    /** True once the first full state list has arrived in this process. */
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    // Touched only on stateDispatcher.
    private val working = HashMap<String, EntityState>()

    /**
     * Each light's last brightness while on. Home Assistant drops the attribute when a light
     * turns off, so a guessed "on" would otherwise have no level and show as 100% until the
     * real state arrives. Touched only on [stateDispatcher].
     */
    private val lastBrightness = HashMap<String, JsonElement>()
    private val dirty = Channel<Unit>(Channel.CONFLATED)
    private val retrySignal = Channel<Unit>(Channel.CONFLATED)

    @Volatile private var socket: HaSocket? = null
        set(value) {
            field = value
            if (value == null) ready.value = null
        }

    /**
     * The session once it's authenticated and subscribed to state changes, before the full
     * state list has loaded: enough to call a service whose outcome the caller already knows
     * (a Quick Settings tap), and early enough to skip the slowest part of a cold connect.
     */
    private val ready = MutableStateFlow<HaSocket?>(null)
    private var sessionJob: Job? = null
    private var stopJob: Job? = null
    private var probeJob: Job? = null
    /** When the current connection attempt began (elapsedRealtime). */
    @Volatile private var attemptStartedAt = 0L
    private var activeNetwork: Network? = null
    private var activeTransports: Int = 0
    @Volatile private var foreground = false
    /** Holders of [hold]; touched only on the main thread (scope). */
    @Volatile private var holds = 0

    private val artCache = LruCache<String, ImageBitmap>(24)

    init {
        scope.launch(stateDispatcher) {
            for (signal in dirty) {
                _entities.value = HashMap(working)
                delay(EmitIntervalMs)
            }
        }
    }

    /** Ties the session to the app being visible. Call once, from Application.onCreate. */
    fun bindToProcessLifecycle() {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground = true
                stopJob?.cancel()
                resume()
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground = false
                scheduleStopIfIdle()
            }
        })
        val cm = app.getSystemService(ConnectivityManager::class.java)
        if (cm != null) {
            activeNetwork = cm.activeNetwork
            activeTransports = transportsOf(cm.getNetworkCapabilities(activeNetwork))
            cm.registerDefaultNetworkCallback(
                object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        val caps = cm.getNetworkCapabilities(network)
                        scope.launch { onNetworkAvailable(network, transportsOf(caps)) }
                    }

                    override fun onLost(network: Network) {
                        scope.launch { onNetworkLost(network) }
                    }

                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        val transports = transportsOf(capabilities)
                        scope.launch { onNetworkTransportsChanged(network, transports) }
                    }
                }
            )
        }
    }

    /**
     * When the default network switches (e.g. 5G -> Wi-Fi), any TCP socket bound to the old
     * interface becomes a zombie (no FIN arrives) and any in-flight connect hangs on the dead
     * route. Tear it down immediately so active holders reconnect on the new network and
     * grace-period sessions don't hand a dead socket to the next Quick Settings tap.
     */
    private fun onNetworkAvailable(network: Network, transports: Int) {
        val switched = activeNetwork != network
        activeNetwork = network
        activeTransports = transports
        if (switched) {
            http.connectionPool.evictAll()
            if (foreground || holds > 0) restartSession()
            else {
                stopJob?.cancel()
                stopSession(graceful = false)
            }
        } else if ((foreground || holds > 0) && _connection.value is ConnectionState.Failed) {
            retrySignal.trySend(Unit)
        }
    }

    private fun onNetworkLost(network: Network) {
        if (activeNetwork != network) return
        activeNetwork = null
        activeTransports = 0
        http.connectionPool.evictAll()
        if (foreground || holds > 0) restartSession()
        else {
            stopJob?.cancel()
            stopSession(graceful = false)
        }
    }

    /**
     * Under a VPN (e.g. Tailscale), the default [Network] stays the VPN interface across a
     * 5G -> Wi-Fi switch while its underlying transport changes. Probe the socket with a short
     * HA ping rather than blindly dropping a working VPN tunnel.
     */
    private fun onNetworkTransportsChanged(network: Network, transports: Int) {
        if (network != activeNetwork || transports == activeTransports) return
        val hadTransports = activeTransports != 0
        activeTransports = transports
        if (!hadTransports) return
        http.connectionPool.evictAll()
        val s = socket ?: return
        if (s.isClosed) return
        probeJob?.cancel()
        probeJob = null
        probe(s)
    }

    /** Pings [s]; if it doesn't answer, the session is replaced (or dropped, if nobody wants it). */
    private fun probe(s: HaSocket) {
        if (probeJob?.isActive == true) return
        probeJob = scope.launch {
            val alive = try {
                s.command("ping", timeoutMs = ProbeTimeoutMs)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                false
            }
            if (!alive && socket === s) {
                if (foreground || holds > 0) restartSession()
                else {
                    stopJob?.cancel()
                    stopSession(graceful = false)
                }
            }
        }
    }

    private fun transportsOf(caps: NetworkCapabilities?): Int {
        if (caps == null) return 0
        var mask = 0
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) mask = mask or 1
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) mask = mask or 2
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) mask = mask or 4
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) mask = mask or 8
        return mask
    }

    /**
     * Keeps the session open without the app on screen (the Quick Settings device controls,
     * for one), until the returned release is called. Safe from any thread.
     */
    fun hold(): () -> Unit {
        scope.launch {
            holds++
            stopJob?.cancel()
            start()
            // A session kept from earlier can die unnoticed while the process sits cached: frozen,
            // OkHttp's pings don't run. Check it now, before a Quick Settings tap trusts it.
            val s = socket
            if (!foreground && s != null && !s.isClosed && s.quietMs > QuietProbeMs) probe(s)
        }
        val released = java.util.concurrent.atomic.AtomicBoolean(false)
        return {
            if (released.compareAndSet(false, true)) scope.launch {
                holds--
                scheduleStopIfIdle()
            }
        }
    }

    /** Closes the session after a grace period, if nothing is showing or holding it by then. */
    private fun scheduleStopIfIdle() {
        if (foreground || holds > 0) return
        stopJob?.cancel()
        // A grace period, so a glance at another app doesn't cost a full resync.
        stopJob = scope.launch {
            delay(BackgroundGraceMs)
            if (!foreground && holds == 0) stopSession()
        }
    }

    /**
     * Waits up to [timeoutMs] for a live [ConnectionState.Connected] session (returning early if
     * auth fails). Callers should hold the session via [hold].
     */
    suspend fun awaitConnected(timeoutMs: Long = 10_000): Boolean =
        withTimeoutOrNull(timeoutMs) {
            connection.first {
                (it is ConnectionState.Connected && socket?.isClosed == false) ||
                    (it is ConnectionState.Failed && it.authFailed)
            }
        } is ConnectionState.Connected

    /**
     * Waits up to [timeoutMs] for a session that can take commands: authenticated and subscribed,
     * though its states may still be loading (see [ready]). A probe of a possibly dead session
     * is waited out first, so a tap doesn't go down a zombie socket. Main thread; hold first.
     */
    suspend fun awaitReady(timeoutMs: Long): Boolean = withTimeoutOrNull(timeoutMs) {
        probeJob?.join()
        combine(ready, connection) { s, c -> s to c }
            .first { (s, c) -> (s != null && !s.isClosed) || (c is ConnectionState.Failed && c.authFailed) }
            .first != null
    } == true

    /**
     * Back on screen: the user is about to act, so whatever state the session is in, get it
     * live now rather than when a backoff built up in the background runs out. A failed session
     * starts over (fresh backoff), an attempt begun before the process was frozen is abandoned
     * (it may be stuck on a dead route), and a kept session that's gone quiet is pinged.
     */
    private fun resume() {
        val s = socket
        when (val c = _connection.value) {
            is ConnectionState.Failed -> if (!c.authFailed) restartSession()
            ConnectionState.Connecting ->
                if (SystemClock.elapsedRealtime() - attemptStartedAt > StaleAttemptMs) restartSession() else start()
            else -> {
                start()
                if (s != null && !s.isClosed && s.quietMs > QuietProbeMs) probe(s)
            }
        }
    }

    fun retryNow() {
        retrySignal.trySend(Unit)
        if (sessionJob?.isActive != true) start()
    }

    private fun start() {
        val creds = _credentials.value ?: return
        if (sessionJob?.isActive == true) {
            // Wake a backed-off session immediately when a new caller (e.g. Quick Settings) asks for it.
            if (_connection.value is ConnectionState.Failed) retrySignal.trySend(Unit)
            return
        }
        sessionJob = scope.launch { runSessions(creds) }
    }

    private fun stopSession(graceful: Boolean = true) {
        probeJob?.cancel()
        probeJob = null
        val s = socket
        socket = null
        _connection.value = ConnectionState.Idle
        sessionJob?.cancel()
        sessionJob = null
        if (graceful) s?.close() else s?.cancel()
    }

    private fun restartSession() {
        stopJob?.cancel()
        probeJob?.cancel()
        probeJob = null
        val creds = _credentials.value ?: return
        val s = socket
        socket = null
        _connection.value = ConnectionState.Connecting
        sessionJob?.cancel()
        s?.cancel()
        sessionJob = scope.launch { runSessions(creds) }
    }

    private suspend fun runSessions(creds: Credentials) {
        var attempt = 0
        while (currentCoroutineContext().isActive) {
            attemptStartedAt = SystemClock.elapsedRealtime()
            _connection.value = ConnectionState.Connecting
            val failure: Throwable = try {
                val session = HaSocket.connect(http, creds.baseUrl, creds.token)
                socket = session
                coroutineScope {
                    launch { session.pump() }
                    bootstrap(session)
                    attempt = 0
                    _connection.value = ConnectionState.Connected
                    // Rooms and device metadata are large and not needed to act on entities;
                    // load them in the background once states are live.
                    launch {
                        try {
                            _registry.value = loadRegistry(session)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            // Optional metadata; entities remain usable without it.
                        }
                    }
                    for (event in session.events) handleEvent(event)
                }
                IOException("Connection closed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: AuthFailedException) {
                _connection.value = ConnectionState.Failed(e.message ?: "Invalid token", authFailed = true, retryInSec = null)
                return
            } catch (e: Throwable) {
                e
            } finally {
                val s = socket
                socket = null
                s?.close()
            }
            attempt++
            // On screen, never wait long: someone is looking at it. In the background (a Quick
            // Settings tile holding it), back off further.
            val waitSec = min(if (foreground) ForegroundMaxBackoffSec else 30, 1 shl min(attempt, 5))
            _connection.value = ConnectionState.Failed(friendly(failure), authFailed = false, retryInSec = waitSec)
            withTimeoutOrNull(waitSec * 1000L) { retrySignal.receive() }
        }
    }

    /**
     * Subscribes before fetching, so no change slips between the snapshot and the stream
     * (events older than the snapshot are dropped by their timestamp in [applyState]).
     */
    private suspend fun bootstrap(s: HaSocket) = coroutineScope {
        s.command("subscribe_events") { put("event_type", "state_changed") }
        // From here no change is missed (events queue until the snapshot lands), so calls may go.
        if (socket === s) ready.value = s
        val configJob = async { s.command("get_config") }
        val statesJob = async { s.command("get_states", timeoutMs = 45_000) }

        (configJob.await() as? JsonObject)?.let { c ->
            val units = c["unit_system"] as? JsonObject
            _config.value = HaConfig(
                locationName = c.string("location_name") ?: "Home",
                version = c.string("version") ?: s.haVersion,
                temperatureUnit = units?.string("temperature") ?: "°C",
            )
        }
        val states = (statesJob.await() as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(EntityState::fromJson) }
        withContext(stateDispatcher) {
            working.clear()
            states.forEach { working[it.entityId] = it; rememberBrightness(it) }
            _entities.value = HashMap(working)
        }
        _loaded.value = true
    }

    private suspend fun loadRegistry(s: HaSocket): Registry = coroutineScope {
        val areasJob = async { s.command("config/area_registry/list") }
        val devicesJob = async { s.command("config/device_registry/list", timeoutMs = 30_000) }
        val entitiesJob = async { s.command("config/entity_registry/list", timeoutMs = 45_000) }

        val areas = (areasJob.await() as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            Area(o.string("area_id") ?: return@mapNotNull null, o.string("name") ?: "Room", o.string("icon"))
        }.sortedBy { it.name.lowercase() }
        val deviceArea = (devicesJob.await() as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.string("id") ?: return@mapNotNull null
            o.string("area_id")?.let { id to it }
        }.toMap()
        val entityArea = HashMap<String, String>()
        val hidden = HashSet<String>()
        val entityDevice = HashMap<String, String>()
        val entityPlatform = HashMap<String, String>()
        (entitiesJob.await() as? JsonArray).orEmpty().forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val id = o.string("entity_id") ?: return@forEach
            val area = o.string("area_id") ?: o.string("device_id")?.let(deviceArea::get)
            if (area != null) entityArea[id] = area
            o.string("device_id")?.let { entityDevice[id] = it }
            o.string("platform")?.let { entityPlatform[id] = it }
            if (o.string("hidden_by") != null || o.string("entity_category") != null || o.string("disabled_by") != null) {
                hidden += id
            }
        }
        Registry(areas, entityArea, hidden, entityDevice, entityPlatform)
    }

    private suspend fun handleEvent(msg: JsonObject) {
        val event = msg["event"] as? JsonObject ?: return
        if (event.string("event_type") != "state_changed") return
        val data = event["data"] as? JsonObject ?: return
        val id = data.string("entity_id") ?: return
        val newState = (data["new_state"] as? JsonObject)?.let(EntityState::fromJson)
        withContext(stateDispatcher) {
            if (newState == null) working.remove(id) else applyState(newState)
            dirty.trySend(Unit)
        }
    }

    private fun applyState(state: EntityState) {
        val current = working[state.entityId]
        // A buffered event from before the snapshot; the optimistic guess never blocks a real state.
        if (current != null && !current.optimistic && state.lastUpdated < current.lastUpdated) return
        working[state.entityId] = state
        rememberBrightness(state)
    }

    private fun rememberBrightness(state: EntityState) {
        if (state.domain != "light") return
        state.attributes["brightness"]?.takeIf { it !is JsonNull }?.let { lastBrightness[state.entityId] = it }
    }

    /** A guessed "on" for a light gets back the brightness it had when last on. */
    private fun recallBrightness(guess: EntityState): EntityState {
        if (guess.domain != "light" || guess.state != "on") return guess
        if (guess.attributes["brightness"].let { it != null && it !is JsonNull }) return guess
        val level = lastBrightness[guess.entityId] ?: return guess
        return guess.copy(attributes = JsonObject(guess.attributes + ("brightness" to level)))
    }

    // ---------------------------------------------------------------------------------------
    // Actions
    // ---------------------------------------------------------------------------------------

    /**
     * Calls `domain.service` on [entityIds] with [data]. When [predict] is given, its guess of
     * the outcome shows immediately (tiles respond on the touch, not a round trip later), and
     * is rolled back if the call fails, or if Home Assistant never reports a change.
     */
    suspend fun call(
        domain: String,
        service: String,
        entityIds: List<String>,
        data: JsonObject = emptyJson(),
        predict: ((EntityState) -> EntityState?)? = null,
    ): Result<Unit> {
        val predictions: Map<String, Pair<EntityState, EntityState>> =
            if (predict == null) emptyMap() else withContext(stateDispatcher) {
                val out = HashMap<String, Pair<EntityState, EntityState>>()
                for (id in entityIds) {
                    val prev = working[id] ?: continue
                    val guess = predict(prev)?.let(::recallBrightness)?.copy(optimistic = true) ?: continue
                    working[id] = guess
                    out[id] = prev to guess
                }
                if (out.isNotEmpty()) dirty.trySend(Unit)
                out
            }

        val s = socket
        val result = if (s == null || s.isClosed) {
            Result.failure(IOException("Not connected to Home Assistant"))
        } else {
            try {
                coroutineScope {
                    // If call_service stalls (e.g. a zombie socket without a network callback),
                    // probe with an HA ping: a slow script still pongs, a dead socket doesn't.
                    val probe = launch {
                        delay(CallProbeDelayMs)
                        try {
                            s.command("ping", timeoutMs = ProbeTimeoutMs)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            s.cancel()
                        }
                    }
                    try {
                        s.command("call_service") {
                            put("domain", domain)
                            put("service", service)
                            put("service_data", data)
                            put("target", buildJsonObject { put("entity_id", JsonArray(entityIds.map(::JsonPrimitive))) })
                        }
                    } finally {
                        probe.cancel()
                    }
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

        if (predictions.isNotEmpty()) {
            val rollback = suspend {
                withContext(stateDispatcher) {
                    var changed = false
                    predictions.forEach { (id, pair) ->
                        if (working[id] === pair.second) { working[id] = pair.first; changed = true }
                    }
                    if (changed) dirty.trySend(Unit)
                }
            }
            if (result.isFailure) rollback()
            else scope.launch { delay(OptimisticTimeoutMs); rollback() }
        }
        return result
    }

    // ---------------------------------------------------------------------------------------
    // Cameras and pictures
    // ---------------------------------------------------------------------------------------

    /** One still from [entityId], scaled server-side to about [width] px where supported. */
    suspend fun cameraSnapshot(entityId: String, width: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val creds = _credentials.value ?: return@withContext null
        val url = "${creds.baseUrl}/api/camera_proxy/$entityId?width=$width"
        fetchBitmap(url, creds.token, width)
    }

    /** One still from [entityId] as the encoded bytes Home Assistant sent, for relaying on. */
    suspend fun cameraBytes(entityId: String, width: Int): Result<ByteArray> = withContext(Dispatchers.IO) {
        val creds = _credentials.value ?: return@withContext Result.failure(IOException("Not signed in"))
        try {
            val request = Request.Builder()
                .url("${creds.baseUrl}/api/camera_proxy/$entityId?width=$width")
                .header("Authorization", "Bearer ${creds.token}")
                .build()
            http.newCall(request).execute().use { r ->
                if (r.isSuccessful) Result.success(r.body.bytes()) else Result.failure(IOException("Camera HTTP ${r.code}"))
            }
        } catch (e: IOException) {
            Result.failure(IOException(friendly(e)))
        }
    }

    /**
     * Live MJPEG from Home Assistant's camera proxy stream, as decoded frames. Frames the
     * decoder can't keep up with are dropped, never queued, so the picture stays current.
     */
    fun cameraStream(entityId: String, width: Int): Flow<ImageBitmap> = channelFlow {
        val creds = _credentials.value ?: throw IOException("Not signed in")
        val request = Request.Builder()
            .url("${creds.baseUrl}/api/camera_proxy_stream/$entityId")
            .header("Authorization", "Bearer ${creds.token}")
            .build()
        val call = http.newBuilder().readTimeout(15, TimeUnit.SECONDS).build().newCall(request)
        // The reader can be blocked waiting for the next JPEG when the dialog closes.
        // Cancel the HTTP call immediately instead of waiting for the read timeout.
        val reader = launch(Dispatchers.IO) {
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("Stream HTTP ${response.code}")
                val source = response.body.source()
                while (currentCoroutineContext().isActive) {
                    val start = source.indexOf(JpegStart)
                    if (start < 0) break
                    source.skip(start)
                    val end = source.indexOf(JpegEnd, 2)
                    if (end < 0) break
                    if (end > MaxFrameBytes) throw IOException("Frame too large")
                    send(source.readByteArray(end + 2))
                }
            }
        }
        try {
            reader.join()
        } finally {
            call.cancel()
        }
    }.conflate().mapNotNull { decode(it, width) }.flowOn(Dispatchers.Default)

    /** A picture Home Assistant serves under [path] (media artwork), cached by path. */
    suspend fun picture(path: String, width: Int): ImageBitmap? {
        artCache.get(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            val creds = _credentials.value ?: return@withContext null
            val url = if (path.startsWith("http")) path else creds.baseUrl + path
            fetchBitmap(url, creds.token, width)?.also { artCache.put(path, it) }
        }
    }

    private fun fetchBitmap(url: String, token: String, width: Int): ImageBitmap? = try {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
        http.newCall(request).execute().use { r -> if (r.isSuccessful) decode(r.body.bytes(), width) else null }
    } catch (e: IOException) {
        null
    }

    // ---------------------------------------------------------------------------------------
    // Sign in / out
    // ---------------------------------------------------------------------------------------

    /** Opens a throwaway session with [url] and [token]; on success returns the server's config. */
    suspend fun test(url: String, token: String): Result<HaConfig> = try {
        val base = HaSocket.normalizeBaseUrl(url)
        val s = HaSocket.connect(http, base, token)
        try {
            coroutineScope {
                val pump = launch { s.pump() }
                val c = s.command("get_config") as? JsonObject
                pump.cancel()
                Result.success(HaConfig(c?.string("location_name") ?: "Home", c?.string("version") ?: s.haVersion))
            }
        } finally {
            s.close()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(IOException(friendly(e), e))
    }

    fun signIn(url: String, token: String) {
        val creds = Credentials(HaSocket.normalizeBaseUrl(url), token.trim())
        credentialStore.save(creds)
        stopSession()
        _credentials.value = creds
        start()
    }

    fun signOut() {
        stopSession()
        credentialStore.clear()
        _credentials.value = null
        _config.value = null
        _registry.value = Registry()
        _loaded.value = false
        artCache.evictAll()
        scope.launch(stateDispatcher) {
            working.clear()
            _entities.value = emptyMap()
        }
    }

    private fun friendly(e: Throwable): String = when (e) {
        is AuthFailedException -> "Home Assistant rejected that token"
        is java.net.UnknownHostException -> "Couldn't find that address"
        is java.net.ConnectException -> "Couldn't reach Home Assistant"
        is java.net.SocketTimeoutException -> "Home Assistant took too long to answer"
        is javax.net.ssl.SSLException -> "Secure connection failed (${e.message})"
        is IllegalArgumentException -> "That doesn't look like a valid address"
        else -> e.message ?: "Connection lost"
    }

    private companion object {
        const val EmitIntervalMs = 48L
        const val BackgroundGraceMs = 15_000L
        const val OptimisticTimeoutMs = 6_000L
        const val CallProbeDelayMs = 3_000L
        const val ProbeTimeoutMs = 3_000L
        /** A kept session silent for longer than this is pinged when something new holds it. */
        const val QuietProbeMs = 5_000L
        /** A connect running this long when the app comes back began before it was frozen. */
        const val StaleAttemptMs = 3_000L
        const val ForegroundMaxBackoffSec = 4
        const val MaxFrameBytes = 8L * 1024 * 1024
        val JpegStart = byteArrayOf(0xFF.toByte(), 0xD8.toByte()).toByteString()
        val JpegEnd = byteArrayOf(0xFF.toByte(), 0xD9.toByte()).toByteString()

        /** Decodes at the smallest power-of-two downsample that still covers [width]. */
        fun decode(bytes: ByteArray, width: Int): ImageBitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= width) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.also { it.prepareToDraw() }?.asImageBitmap()
        }
    }
}
