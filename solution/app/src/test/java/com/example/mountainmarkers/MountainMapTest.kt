// Copyright 2026 Google LLC
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.example.mountainmarkers

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.example.mountainmarkers.data.local.Mountain
import com.example.mountainmarkers.data.utils.ImperialUnitsConverter
import com.example.mountainmarkers.data.utils.LocalUnitsConverter
import com.example.mountainmarkers.data.utils.m
import com.example.mountainmarkers.domain.mappers.toLatLngBounds
import com.example.mountainmarkers.presentation.MountainsScreenEvent
import com.example.mountainmarkers.presentation.MountainsScreenViewState
import com.example.mountainmarkers.ui.theme.MountainMarkersTheme
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.LatLng
import com.google.common.truth.Truth.assertThat as truthAssertThat
import com.google.maps.android.robolectric.MapsRobolectricTestRunner
import com.google.maps.android.robolectric.clickMarker
import com.google.maps.android.robolectric.getMapBlocking
import com.google.maps.android.robolectric.markers
import com.google.maps.android.robolectric.polygons
import com.google.maps.android.robolectric.requireMapView
import com.google.maps.android.robolectric.truth.assertThat
import com.google.maps.android.robolectric.truth.meters
import kotlinx.coroutines.flow.MutableSharedFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * Headless JVM integration tests for the production [MountainMap] composable using the
 * Android Maps Testing Toolkit (`maps-testing-robolectric`).
 */
@RunWith(MapsRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MountainMapTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val mountElbert = Mountain(
        id = 1,
        name = "Mount Elbert",
        location = LatLng(39.1178, -106.4454),
        elevation = 4401.2.m,
    )

    private val mountSneffels = Mountain(
        id = 2,
        name = "Mount Sneffels",
        location = LatLng(38.0038, -107.7923),
        elevation = 4315.4.m,
    )

    private val grizzlyPeak = Mountain(
        id = 3,
        name = "Grizzly Peak",
        location = LatLng(39.0425, -106.5976),
        elevation = 4265.6.m,
    )

    private val sampleMountains = listOf(mountElbert, mountSneffels, grizzlyPeak)

    private fun pumpComposeAndLooper(frames: Int = 3) {
        repeat(frames) {
            composeTestRule.mainClock.advanceTimeByFrame()
            ShadowLooper.idleMainLooper()
        }
    }

    private fun mountMountainMap(
        mountains: List<Mountain> = sampleMountains,
        markerType: MarkerType = MarkerType.Basic,
        eventFlow: MutableSharedFlow<MountainsScreenEvent> = MutableSharedFlow(extraBufferCapacity = 1),
    ): GoogleMap {
        // Disable autoAdvance so the loading CircularProgressIndicator does not block composition.
        composeTestRule.mainClock.autoAdvance = false
        val viewState = MountainsScreenViewState.MountainList(
            mountains = mountains,
            boundingBox = mountains.map { it.location }.toLatLngBounds(),
            showingAllPeaks = true,
        )
        composeTestRule.setContent {
            CompositionLocalProvider(LocalUnitsConverter provides ImperialUnitsConverter) {
                MountainMarkersTheme(dynamicColor = false) {
                    MountainMap(
                        paddingValues = PaddingValues(),
                        viewState = viewState,
                        eventFlow = eventFlow,
                        selectedMarkerType = markerType,
                    )
                }
            }
        }
        pumpComposeAndLooper()

        val mapView = composeTestRule.activity.window.decorView.requireMapView()
        return mapView.getMapBlocking()
    }

    @Test
    fun basicMarkers_rendersMountainsColoradoPolygonAndMarkerZIndex() {
        val googleMap = mountMountainMap(markerType = MarkerType.Basic)

        // Verify the hosted GoogleMap has normal map type and the Colorado boundary polygon.
        truthAssertThat(googleMap.mapType).isEqualTo(GoogleMap.MAP_TYPE_NORMAL)
        truthAssertThat(googleMap.polygons).isNotEmpty()
        val coloradoPolygon = googleMap.polygons.first { it.points.size == 4 }
        truthAssertThat(coloradoPolygon.points.map { it.latitude })
            .containsExactly(41.0, 37.0, 37.0, 41.0)

        // Verify all 3 mountain markers are rendered with expected locations, tags, and z-indices.
        assertThat(googleMap).hasMarkerCount(3)
        assertThat(googleMap)
            .hasMarkerWithTitle("Mount Elbert")
            .isAt(mountElbert.location, tolerance = 1.meters)
            .hasTag(mountElbert)
        assertThat(googleMap)
            .hasMarkerWithTitle("Mount Sneffels")
            .isAt(mountSneffels.location, tolerance = 1.meters)
            .hasTag(mountSneffels)
        assertThat(googleMap)
            .hasMarkerWithTitle("Grizzly Peak")
            .isAt(grizzlyPeak.location, tolerance = 1.meters)
            .hasTag(grizzlyPeak)

        // 14ers use zIndex 5f while non-14ers use zIndex 2f.
        val elbertMarker = googleMap.markers.first { it.title == "Mount Elbert" }
        val grizzlyMarker = googleMap.markers.first { it.title == "Grizzly Peak" }
        truthAssertThat(elbertMarker.zIndex).isEqualTo(5f)
        truthAssertThat(grizzlyMarker.zIndex).isEqualTo(2f)
    }

    @Test
    fun basicMarkers_clickSwitchesSingleActiveInfoWindow() {
        val googleMap = mountMountainMap(markerType = MarkerType.Basic)

        googleMap.clickMarker("Mount Sneffels")
        assertThat(googleMap).hasActiveInfoWindowWithTitle("Mount Sneffels")

        googleMap.clickMarker("Mount Elbert")
        assertThat(googleMap).hasActiveInfoWindowWithTitle("Mount Elbert")
    }

    @Test
    fun zoomAllEvent_centersCameraOnMountainBoundingBox() {
        val events = MutableSharedFlow<MountainsScreenEvent>(extraBufferCapacity = 1)
        val googleMap = mountMountainMap(eventFlow = events)
        val expectedBounds = sampleMountains.map { it.location }.toLatLngBounds()

        events.tryEmit(MountainsScreenEvent.OnZoomAll)
        pumpComposeAndLooper()

        assertThat(googleMap).isCenteredOn(expectedBounds.center, tolerance = 5000.meters)
    }

    @Test
    fun togglingDisplayedMountains_updatesMarkersWithoutLeavingStalePins() {
        composeTestRule.mainClock.autoAdvance = false
        var currentState by mutableStateOf(
            MountainsScreenViewState.MountainList(
                mountains = listOf(mountElbert, mountSneffels),
                boundingBox = listOf(mountElbert.location, mountSneffels.location).toLatLngBounds(),
                showingAllPeaks = false,
            ),
        )
        val events = MutableSharedFlow<MountainsScreenEvent>(extraBufferCapacity = 1)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalUnitsConverter provides ImperialUnitsConverter) {
                MountainMarkersTheme(dynamicColor = false) {
                    MountainMap(
                        paddingValues = PaddingValues(),
                        viewState = currentState,
                        eventFlow = events,
                        selectedMarkerType = MarkerType.Basic,
                    )
                }
            }
        }
        pumpComposeAndLooper()

        val googleMap = composeTestRule.activity.window.decorView.requireMapView().getMapBlocking()
        assertThat(googleMap).hasMarkerCount(2)

        // Expand to all peaks (including non-14er Grizzly Peak).
        currentState = MountainsScreenViewState.MountainList(
            mountains = sampleMountains,
            boundingBox = sampleMountains.map { it.location }.toLatLngBounds(),
            showingAllPeaks = true,
        )
        pumpComposeAndLooper()
        assertThat(googleMap).hasMarkerCount(3)
        assertThat(googleMap).hasMarkerWithTitle("Grizzly Peak")

        // Filter back down to 14ers only and verify non-14er pin is removed.
        currentState = MountainsScreenViewState.MountainList(
            mountains = listOf(mountElbert, mountSneffels),
            boundingBox = listOf(mountElbert.location, mountSneffels.location).toLatLngBounds(),
            showingAllPeaks = false,
        )
        pumpComposeAndLooper()
        assertThat(googleMap).hasMarkerCount(2)
        truthAssertThat(googleMap.markers.map { it.title }).doesNotContain("Grizzly Peak")
    }
}
