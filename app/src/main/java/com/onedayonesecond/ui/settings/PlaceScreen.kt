package com.onedayonesecond.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.onedayonesecond.OneDayApp
import com.onedayonesecond.data.Home
import com.onedayonesecond.journal.Geo
import com.onedayonesecond.location.PlaceFinder
import com.onedayonesecond.ui.nav.Routes
import com.onedayonesecond.ui.theme.AppType
import com.onedayonesecond.ui.theme.BackBar
import com.onedayonesecond.ui.theme.Corners
import com.onedayonesecond.ui.theme.Palette
import com.onedayonesecond.ui.theme.RoseButton
import com.onedayonesecond.ui.theme.ScreenPadding
import com.onedayonesecond.ui.theme.Segmented
import com.onedayonesecond.ui.theme.TextAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaceUiState(
    val place: Home? = null,
    val radiusM: Int = Geo.DEFAULT_RADIUS,
    val locating: Boolean = false,
    val failed: Boolean = false,
)

/**
 * One picker for three things: your home ([Routes.PLACE_HOME]), the place of a topic not
 * yet added ([Routes.PLACE_NEW_TOPIC], handed back through the container), and the place
 * of a tracked topic (its id).
 */
class PlaceViewModel(private val app: OneDayApp, handle: SavedStateHandle) : ViewModel() {

    private val container = app.container
    val target: Long = handle.get<Long>(Routes.ARG_TOPIC) ?: Routes.PLACE_HOME
    val isHome get() = target == Routes.PLACE_HOME

    private val newTopicPlace = MutableStateFlow(container.pickedPlace)
    private val radius = MutableStateFlow<Int?>(null)
    private val working = MutableStateFlow(false to false)

    private val stored = when (target) {
        Routes.PLACE_HOME -> container.lifeSignalsPrefs.home
        Routes.PLACE_NEW_TOPIC -> newTopicPlace
        else -> container.topics.observeTracked().map { all ->
            all.firstOrNull { it.id == target }?.takeIf { it.hasPlace }?.let { Home(it.placeLat!!, it.placeLng!!, it.placeRadiusM!!) }
        }
    }
    private val pendingRadius = if (isHome) container.lifeSignalsPrefs.pendingRadius else flowOf(Geo.DEFAULT_RADIUS)

    val state: StateFlow<PlaceUiState> = combine(stored, pendingRadius, radius, working) { place, pending, chosen, work ->
        PlaceUiState(place, chosen ?: place?.radiusM ?: pending, work.first, work.second)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaceUiState())

    val hasPermission: Boolean get() = container.places.hasPermission

    fun setRadius(radiusM: Int) {
        radius.value = radiusM
        val place = state.value.place
        if (place != null) save(place.copy(radiusM = radiusM))
        else if (isHome) viewModelScope.launch { container.lifeSignalsPrefs.setHomeRadius(radiusM) }
    }

    /** "I am home now" / "I am here now": the phone's point, inside the chosen radius. */
    fun here() {
        if (working.value.first) return
        working.value = true to false
        viewModelScope.launch {
            val point = container.places.point()
            working.value = false to (point == null)
            if (point != null) save(Home(point.latitude, point.longitude, state.value.radiusM))
        }
    }

    fun remove() = save(null)

    private fun save(place: Home?) {
        viewModelScope.launch {
            when (target) {
                Routes.PLACE_HOME -> if (place == null) {
                    container.lifeSignalsPrefs.removeHome()
                } else {
                    container.lifeSignalsPrefs.setHome(place.lat, place.lng, place.radiusM)
                    container.appScope.launch { runCatching { container.phoneSignals.refresh() } } // weather needs the home
                }
                Routes.PLACE_NEW_TOPIC -> {
                    container.pickedPlace = place
                    newTopicPlace.value = place
                }
                else -> container.topics.setPlace(target, place)
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                PlaceViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as OneDayApp, createSavedStateHandle())
            }
        }
    }
}

/** Set my home, or Pick the place for a topic: a schematic map, the radius, and "I am here now". */
@Composable
fun PlaceScreen(
    onBack: () -> Unit,
    viewModel: PlaceViewModel = viewModel(factory = PlaceViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val home = viewModel.isHome
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.any { it }) viewModel.here()
    }
    val radii = Geo.RADII
    Column(Modifier.fillMaxSize()) {
        BackBar(onBack, title = if (home) "Set my home" else "Pick the place")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(bottom = 32.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            MapPreview(state.place != null, state.radiusM)
            Text(
                when {
                    state.locating -> "Finding you"
                    state.failed -> "Couldn't find you. Try again."
                    state.place != null -> "Saved, ${state.radiusM} m around"
                    else -> "Not set"
                },
                style = AppType.Meta,
                color = if (state.failed) Palette.Error else Palette.Muted,
                modifier = Modifier.padding(top = 12.dp).testTag("placeStatus"),
            )
            Spacer(Modifier.height(20.dp))
            Segmented(
                options = radii.map { "$it m" },
                selected = radii.indexOf(state.radiusM).coerceAtLeast(0),
                onSelect = { viewModel.setRadius(radii[it]) },
            )
            Spacer(Modifier.height(24.dp))
            RoseButton(
                if (home) "I am home now" else "I am here now",
                { if (viewModel.hasPermission) viewModel.here() else permission.launch(PlaceFinder.PERMISSIONS) },
                Modifier.fillMaxWidth(),
                enabled = !state.locating,
            )
            if (state.place != null) {
                TextAction(
                    if (home) "Remove my home" else "Remove the place",
                    { viewModel.remove() },
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
                )
            }
        }
    }
}

/** No real map: a soft grid with the circle, so nothing about where you are leaves the phone. */
@Composable
private fun MapPreview(set: Boolean, radiusM: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.6f)
            .clip(Corners.Preview)
            .background(Palette.BlushTint)
            .semantics { contentDescription = if (set) "Circle of $radiusM m" else "No place set" },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            var x = step / 2
            while (x < size.width) {
                drawLine(Palette.Hairline, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                x += step
            }
            var y = step / 2
            while (y < size.height) {
                drawLine(Palette.Hairline, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                y += step
            }
            drawLine(Palette.FrameLine, Offset(0f, size.height * 0.62f), Offset(size.width, size.height * 0.48f), 6.dp.toPx())
            drawLine(Palette.FrameLine, Offset(size.width * 0.3f, 0f), Offset(size.width * 0.38f, size.height), 4.dp.toPx())
            val center = Offset(size.width / 2, size.height / 2)
            val r = size.height * 0.14f * (radiusM / 100f)
            if (set) {
                drawCircle(Palette.Blush.copy(alpha = 0.55f), r, center)
                drawCircle(Palette.Rose, r, center, style = Stroke(2.dp.toPx()))
                drawCircle(Palette.Rose, 6.dp.toPx(), center)
            } else {
                drawCircle(Palette.Muted, r, center, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))))
            }
        }
    }
}
