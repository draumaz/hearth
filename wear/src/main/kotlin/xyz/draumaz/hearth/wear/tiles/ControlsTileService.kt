package xyz.draumaz.hearth.wear.tiles

import android.animation.ValueAnimator
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.protolayout.TriggerBuilders
import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.AnimationParameterBuilders
import androidx.wear.protolayout.expression.DynamicBuilders
import androidx.wear.tiles.EventBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import xyz.draumaz.hearth.shared.EntityActionRequest
import xyz.draumaz.hearth.shared.EntityStatesSnapshot
import xyz.draumaz.hearth.shared.HaEntityConfig
import xyz.draumaz.hearth.shared.WatchConfig
import xyz.draumaz.hearth.wear.R
import xyz.draumaz.hearth.wear.data.WearLocalStore
import xyz.draumaz.hearth.wear.relay.PhoneRelayClient
import xyz.draumaz.hearth.wear.ui.WearHaptics

/**
 * Wear OS Tile 1: Minimalist glyph-only Material 3 Expressive scallop buttons.
 * No header, no ON/OFF text — just tactile scalloped glyph buttons that
 * fill in when active and empty out (outlined scallop) when inactive,
 * with instant non-blocking tap response, springy kinetic bounce, and haptics.
 */
class ControlsTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val relay by lazy { PhoneRelayClient(applicationContext) }

    private var lastFaces = emptyMap<String, ControlFace>()

    // Legacy hosts deliver tile-enter events here.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onTileEnterEvent(requestParams: EventBuilders.TileEnterEvent) {
        refreshFromPhone(minIntervalMs = ENTER_REFRESH_MIN_INTERVAL_MS)
    }

    // Newer hosts batch interaction events and only deliver them here; the default
    // implementation drops them, so onTileEnterEvent above is never called on those watches.
    override fun onRecentInteractionEventsAsync(
        events: List<EventBuilders.TileInteractionEvent>,
    ): ListenableFuture<Void?> {
        if (events.any { it.eventType == EventBuilders.TileInteractionEvent.ENTER }) {
            refreshFromPhone(minIntervalMs = ENTER_REFRESH_MIN_INTERVAL_MS)
        }
        return CallbackToFutureAdapter.getFuture { completer ->
            completer.set(null)
            "ControlsTileService.onRecentInteractionEventsAsync"
        }
    }

    /**
     * Pulls the latest synced states and asks the phone to re-query Home Assistant, so changes
     * made outside the watch (wall switch, HA app, automations) reach the tile. The phone's reply
     * arrives via PhoneDataListenerService, which redraws the tile only if a state changed.
     */
    private fun refreshFromPhone(minIntervalMs: Long) {
        val configBefore = WearLocalStore.readConfig(applicationContext)
        val hydrateBefore = WearLocalStore.readStates(applicationContext).states
        scope.launch {
            relay.hydrateFromDataClient()
            if (WearLocalStore.readConfig(applicationContext).controlsChangedSince(configBefore) ||
                WearLocalStore.readStates(applicationContext).states != hydrateBefore
            ) {
                runCatching { getUpdater(applicationContext).requestUpdate(ControlsTileService::class.java) }
            }
            if (WearLocalStore.tryClaimStateRefresh(minIntervalMs)) {
                relay.requestRefreshStates()
            }
        }
    }

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        return CallbackToFutureAdapter.getFuture { completer ->
            val clickId = requestParams.currentState.lastClickableId
            var justToggledEntityId: String? = null

            if (clickId.startsWith(CLICK_TOGGLE_PREFIX)) {
                val entityId = clickId.removePrefix(CLICK_TOGGLE_PREFIX)
                justToggledEntityId = entityId

                val cfg = WearLocalStore.readConfig(applicationContext)
                val entityCfg = cfg.selectedEntities.firstOrNull { it.entityId == entityId }
                val prevState = WearLocalStore.readStates(applicationContext).stateFor(entityId)
                val wasOn = prevState?.isOn == true
                val isMomentary = entityCfg?.isMomentary == true

                // Immediate expressive haptic feedback on tap
                WearHaptics.playToggle(
                    context = applicationContext,
                    turningOn = !wasOn,
                    isMomentary = isMomentary,
                )

                if (entityCfg != null && !isMomentary) {
                    WearLocalStore.applyOptimisticToggle(applicationContext, entityId)
                } else {
                    WearLocalStore.markOptimisticToggle()
                }

                // Fire phone relay asynchronously so onTileRequest returns instantaneously (<5ms)
                // and the kinetic animation is never stalled or dropped waiting on Bluetooth/HA.
                val actionReq = EntityActionRequest(
                    entityId = entityId,
                    domain = entityCfg?.domain ?: entityId.substringBefore('.', ""),
                    currentState = prevState?.state,
                )
                scope.launch {
                    val delivered = relay.sendEntityAction(actionReq)
                    if (!delivered && WearLocalStore.revertOptimisticToggle(applicationContext, PHONE_UNREACHABLE)) {
                        runCatching { getUpdater(applicationContext).requestUpdate(ControlsTileService::class.java) }
                    }
                }
            } else {
                // Refresh asynchronously so tile rendering is never blocked. Throttled, because the
                // phone's reply can itself trigger a re-render.
                refreshFromPhone(minIntervalMs = RENDER_REFRESH_MIN_INTERVAL_MS)
            }

            val config = WearLocalStore.readConfig(applicationContext)
            val snapshot = WearLocalStore.readStates(applicationContext)

            val device = requestParams.deviceConfiguration
            val schema = device.rendererSchemaVersion
            val motionEnabled = ValueAnimator.areAnimatorsEnabled()
            val supportsAvd = schema.major > 1 || schema.major == 1 && schema.minor >= 200
            val layout = buildMinimalistLayout(
                config, snapshot, justToggledEntityId.takeIf { motionEnabled },
                device.screenWidthDp, device.screenHeightDp,
                allowMotion = motionEnabled && supportsAvd,
            )
            val tile = TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setFreshnessIntervalMillis(60_000L)
                .setTileTimeline(
                    TimelineBuilders.Timeline.Builder()
                        .addTimelineEntry(
                            TimelineBuilders.TimelineEntry.Builder()
                                .setLayout(
                                    LayoutElementBuilders.Layout.Builder()
                                        .setRoot(layout)
                                        .build(),
                                )
                                .build(),
                        )
                        .build(),
                )
                .build()

            completer.set(tile)
            "ControlsTileService.onTileRequest"
        }
    }

    @androidx.annotation.OptIn(androidx.wear.protolayout.expression.ProtoLayoutExperimental::class)
    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> {
        return CallbackToFutureAdapter.getFuture { completer ->
            val builder = ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)

            RESOURCE_MAP.forEach { (id, drawableRes) ->
                builder.addIdToImageMapping(
                    id,
                    ResourceBuilders.ImageResource.Builder()
                        .setAndroidResourceByResId(
                            ResourceBuilders.AndroidImageResourceByResId.Builder()
                                .setResourceId(drawableRes)
                                .build(),
                        )
                        .build(),
                )
            }

            // Supply the destination frame as a fallback for hosts without an animation resolver.
            motionFrames.forEach { (id, frames) ->
                builder.addIdToImageMapping(
                    "${id}_motion",
                    ResourceBuilders.ImageResource.Builder()
                        .setAndroidResourceByResId(
                            ResourceBuilders.AndroidImageResourceByResId.Builder()
                                .setResourceId(frames.still).build(),
                        )
                        .setAndroidAnimatedResourceByResId(
                            ResourceBuilders.AndroidAnimatedImageResourceByResId.Builder()
                                .setResourceId(frames.animation)
                                .setAnimatedImageFormat(ResourceBuilders.ANIMATED_IMAGE_FORMAT_AVD)
                                .setStartTrigger(TriggerBuilders.createOnLoadTrigger())
                                .build(),
                        )
                        .build(),
                )
            }

            completer.set(builder.build())
            "ControlsTileService.onTileResourcesRequest"
        }
    }

    private fun buildMinimalistLayout(
        config: WatchConfig,
        snapshot: EntityStatesSnapshot,
        justToggledEntityId: String?,
        width: Int,
        height: Int,
        allowMotion: Boolean,
    ): LayoutElementBuilders.LayoutElement {
        val entities = config.selectedEntities.take(6)

        val root = LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(COLOR_BG))
                            .build(),
                    )
                    .build(),
            )

        if (!config.isHaConfigured || entities.isEmpty()) {
            lastFaces = emptyMap()
            root.addContent(
                LayoutElementBuilders.Text.Builder()
                    .setText(if (!config.isHaConfigured) "Sign in on your phone" else "Pick buttons on your phone")
                    .setFontStyle(
                        LayoutElementBuilders.FontStyle.Builder()
                            .setSize(sp(12f))
                            .setColor(argb(COLOR_MUTED))
                            .build(),
                    )
                    .build(),
            )
            return root.build()
        }

        val previous = lastFaces
        lastFaces = entities.associate { it.entityId to it.face(snapshot.stateFor(it.entityId)) }
        controlsGrid(entities.size, width, height).forEachIndexed { index, slot ->
            val entity = entities[index]
            val tapped = entity.entityId == justToggledEntityId
            val face = lastFaces.getValue(entity.entityId)
            // The root centres each wrapper. One-sided padding shifts its child
            // by half the padding while keeping the clickable bounds local.
            val padding = ModifiersBuilders.Padding.Builder()
            if (slot.x > 0) padding.setStart(dp(2 * slot.x)) else padding.setEnd(dp(-2 * slot.x))
            if (slot.y > 0) padding.setTop(dp(2 * slot.y)) else padding.setBottom(dp(-2 * slot.y))
            root.addContent(
                LayoutElementBuilders.Box.Builder()
                    .setWidth(wrap())
                    .setHeight(wrap())
                    .setModifiers(ModifiersBuilders.Modifiers.Builder().setPadding(padding.build()).build())
                    .addContent(
                        buildScallopButton(
                            entity = entity,
                            variantIndex = index,
                            snapshot = snapshot,
                            sizeDp = slot.size,
                            targetDp = slot.target,
                            iconDp = slot.size * 0.42f,
                            iconId = face.resource(previous[entity.entityId], tapped, allowMotion),
                            animateKinetic = tapped,
                        ),
                    )
                    .build(),
            )
        }
        return root.build()
    }

    private fun buildScallopButton(
        entity: HaEntityConfig,
        variantIndex: Int,
        snapshot: EntityStatesSnapshot,
        sizeDp: Float,
        targetDp: Float,
        iconDp: Float,
        iconId: String,
        animateKinetic: Boolean,
    ): LayoutElementBuilders.LayoutElement {
        val state = snapshot.stateFor(entity.entityId)
        val isFilled = !entity.isMomentary && state?.isOn == true
        val isUnavailable = state?.isUnavailable == true

        val variant = SCALLOP_VARIANTS[variantIndex % SCALLOP_VARIANTS.size]
        val scallopResId = if (isFilled) variant.filledId else variant.outlinedId
        val accent = getColor(variant.accent)
        val outline = getColor(variant.outline)
        val ink = getColor(R.color.control_ink)
        val scallopTint = when {
            isFilled -> accent
            isUnavailable -> COLOR_UNAVAILABLE
            else -> outline
        }
        val prevScallopTint = if (isFilled) outline else accent

        val glyphTint = when {
            isFilled -> ink
            isUnavailable -> COLOR_UNAVAILABLE
            else -> accent
        }
        val prevGlyphTint = if (isFilled) accent else ink

        // Leave room in the host's animation quota for the vector, two scales and rotation.
        val animateTint = animateKinetic && !entity.isMomentary && !iconId.endsWith("_motion")
        val scallopTintProp = if (animateTint) {
            ColorBuilders.ColorProp.Builder(scallopTint)
                .setDynamicValue(DynamicBuilders.DynamicColor.animate(prevScallopTint, scallopTint, COLOR_ANIM_SPEC))
                .build()
        } else {
            argb(scallopTint)
        }

        val glyphTintProp = if (animateTint) {
            ColorBuilders.ColorProp.Builder(glyphTint)
                .setDynamicValue(DynamicBuilders.DynamicColor.animate(prevGlyphTint, glyphTint, COLOR_ANIM_SPEC))
                .build()
        } else {
            argb(glyphTint)
        }

        val targetModifiers = ModifiersBuilders.Modifiers.Builder()
            .setClickable(
                ModifiersBuilders.Clickable.Builder()
                    .setMinimumClickableWidth(dp(targetDp))
                    .setMinimumClickableHeight(dp(targetDp))
                    .setId("$CLICK_TOGGLE_PREFIX${entity.entityId}")
                    .setOnClick(ActionBuilders.LoadAction.Builder().build())
                    .build(),
            )
            .build()

        val modifiersBuilder = ModifiersBuilders.Modifiers.Builder()
        // Springy kinetic overshoot pop on the tapped scallop (0.76 -> ~1.10 -> 1.00)
        if (animateKinetic) {
            val scaleAnim = DynamicBuilders.DynamicFloat.animate(0.76f, 1.0f, SPRING_SCALE_SPEC)
            val scaleProp = TypeBuilders.FloatProp.Builder(1.0f)
                .setDynamicValue(scaleAnim)
                .build()
            modifiersBuilder.setTransformation(
                ModifiersBuilders.Transformation.Builder()
                    .setScaleX(scaleProp)
                    .setScaleY(scaleProp)
                    .build(),
            )
        }

        val scallopImageBuilder = @Suppress("DEPRECATION") LayoutElementBuilders.Image.Builder()
            .setResourceId(scallopResId)
            .setWidth(dp(sizeDp))
            .setHeight(dp(sizeDp))
            .setColorFilter(
                LayoutElementBuilders.ColorFilter.Builder()
                    .setTint(scallopTintProp)
                    .build(),
            )

        // Rev-up gear spin on the scallop outer ring only (glyph stays upright!).
        // Spin angle is an exact multiple of 360/lobes so it lands seamlessly on its symmetry.
        if (animateKinetic) {
            val targetDegrees = if (isFilled || entity.isMomentary) variant.spinDegrees else -variant.spinDegrees
            val spinAnim = DynamicBuilders.DynamicFloat.animate(0f, targetDegrees, GEAR_SPIN_SPEC)
            val rotationProp = DimensionBuilders.DegreesProp.Builder(targetDegrees)
                .setDynamicValue(spinAnim)
                .build()
            scallopImageBuilder.setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setTransformation(
                        ModifiersBuilders.Transformation.Builder()
                            .setRotation(rotationProp)
                            .build(),
                    )
                    .build(),
            )
        }
        val scallopLayer = scallopImageBuilder.build()

        @Suppress("DEPRECATION")
        val glyphLayer = LayoutElementBuilders.Image.Builder()
            .setResourceId(iconId)
            .setWidth(dp(iconDp))
            .setHeight(dp(iconDp))
            .setColorFilter(
                LayoutElementBuilders.ColorFilter.Builder()
                    .setTint(glyphTintProp)
                    .build(),
            )
            .build()

        return LayoutElementBuilders.Box.Builder()
            .setWidth(dp(sizeDp))
            .setHeight(dp(sizeDp))
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
            .setModifiers(modifiersBuilder.build())
            .addContent(scallopLayer)
            .addContent(
                LayoutElementBuilders.Box.Builder()
                    .setWidth(dp(targetDp))
                    .setHeight(dp(targetDp))
                    .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                    .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_CENTER)
                    .setModifiers(targetModifiers)
                    .addContent(glyphLayer)
                    .build(),
            )
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    companion object {
        private const val RESOURCES_VERSION = "controls_v7_color"
        private const val PHONE_UNREACHABLE = "Phone unreachable"
        private const val CLICK_TOGGLE_PREFIX = "toggle:"
        private const val ENTER_REFRESH_MIN_INTERVAL_MS = 2_000L
        private const val RENDER_REFRESH_MIN_INTERVAL_MS = 20_000L

        private data class ScallopVariant(
            val filledId: String,
            val outlinedId: String,
            val filledRes: Int,
            val outlinedRes: Int,
            val spinDegrees: Float,
            @androidx.annotation.ColorRes val accent: Int,
            @androidx.annotation.ColorRes val outline: Int,
        )

        private val SCALLOP_VARIANTS = listOf(
            ScallopVariant(
                "bg_scallop_0_f", "bg_scallop_0_o",
                R.drawable.bg_scallop_0_filled, R.drawable.bg_scallop_0_outlined,
                360f / 7f, R.color.control_honey, R.color.control_honey_outline,
            ),
            ScallopVariant(
                "bg_scallop_1_f", "bg_scallop_1_o",
                R.drawable.bg_scallop_1_filled, R.drawable.bg_scallop_1_outlined,
                90f, R.color.control_sky, R.color.control_sky_outline,
            ),
            ScallopVariant(
                "bg_scallop_2_f", "bg_scallop_2_o",
                R.drawable.bg_scallop_2_filled, R.drawable.bg_scallop_2_outlined,
                60f, R.color.control_rose, R.color.control_rose_outline,
            ),
            ScallopVariant(
                "bg_scallop_3_f", "bg_scallop_3_o",
                R.drawable.bg_scallop_3_filled, R.drawable.bg_scallop_3_outlined,
                90f, R.color.control_sage, R.color.control_sage_outline,
            ),
            ScallopVariant(
                "bg_scallop_4_f", "bg_scallop_4_o",
                R.drawable.bg_scallop_4_filled, R.drawable.bg_scallop_4_outlined,
                90f, R.color.control_lilac, R.color.control_lilac_outline,
            ),
            ScallopVariant(
                "bg_scallop_5_f", "bg_scallop_5_o",
                R.drawable.bg_scallop_5_filled, R.drawable.bg_scallop_5_outlined,
                120f, R.color.control_seaglass, R.color.control_seaglass_outline,
            ),
        )

        // Material 3 Expressive spring-overshoot cubic bezier (snappy pop + elastic settle)
        private val SPRING_OVERSHOOT_EASING =
            AnimationParameterBuilders.Easing.cubicBezier(0.34f, 1.56f, 0.64f, 1.0f)

        private val SPRING_SCALE_SPEC = AnimationParameterBuilders.AnimationSpec.Builder()
            .setAnimationParameters(
                AnimationParameterBuilders.AnimationParameters.Builder()
                    .setDurationMillis(400L)
                    .setEasing(SPRING_OVERSHOOT_EASING)
                    .build(),
            )
            .build()

        // Gear rev-up curve: accelerates like a revving gear and settles with a slight kinetic overshoot
        private val GEAR_REV_EASING =
            AnimationParameterBuilders.Easing.cubicBezier(0.45f, 0.0f, 0.20f, 1.18f)

        private val GEAR_SPIN_SPEC = AnimationParameterBuilders.AnimationSpec.Builder()
            .setAnimationParameters(
                AnimationParameterBuilders.AnimationParameters.Builder()
                    .setDurationMillis(520L)
                    .setEasing(GEAR_REV_EASING)
                    .build(),
            )
            .build()

        private val COLOR_ANIM_SPEC = AnimationParameterBuilders.AnimationSpec.Builder()
            .setAnimationParameters(
                AnimationParameterBuilders.AnimationParameters.Builder()
                    .setDurationMillis(240L)
                    .build(),
            )
            .build()

        private val RESOURCE_MAP: Map<String, Int> = buildMap {
            SCALLOP_VARIANTS.forEach { v ->
                put(v.filledId, v.filledRes)
                put(v.outlinedId, v.outlinedRes)
            }
            putAll(controlGlyphs)
            motionFrames.forEach { (id, frames) -> put(id, frames.still) }
        }

        private const val COLOR_BG = 0xFF000000.toInt()
        private const val COLOR_UNAVAILABLE = 0xFF3A3F45.toInt()
        private const val COLOR_MUTED = 0xFF90A4AE.toInt()
    }
}
