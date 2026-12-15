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

package com.example.mountainmarkers.presentation

import androidx.test.core.app.ApplicationProvider
import com.example.mountainmarkers.data.local.MountainsRepository
import com.example.mountainmarkers.data.local.is14er
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class MountainsViewModelTest {

    private val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() {
        collectorScope.cancel()
    }

    private fun awaitMountainList(viewModel: MountainsViewModel): MountainsScreenViewState.MountainList {
        // Subscribe so SharingStarted.WhileSubscribed activates the upstream StateFlow.
        val job = collectorScope.launch {
            viewModel.mountainsScreenViewState.collect {}
        }
        repeat(20) {
            ShadowLooper.idleMainLooper()
            val current = viewModel.mountainsScreenViewState.value
            if (current is MountainsScreenViewState.MountainList) {
                job.cancel()
                return current
            }
            Thread.sleep(25)
        }
        job.cancel()
        error("Timed out waiting for MountainsScreenViewState.MountainList")
    }

    @Test
    fun initialState_loadsColorado14ersOnly() {
        val repository = MountainsRepository(ApplicationProvider.getApplicationContext())
        val viewModel = MountainsViewModel(repository)

        val state = awaitMountainList(viewModel)

        assertThat(state.showingAllPeaks).isFalse()
        assertThat(state.mountains).isNotEmpty()
        assertThat(state.mountains.all { it.is14er() }).isTrue()
        assertThat(state.mountains.all { state.boundingBox.contains(it.location) }).isTrue()
    }

    @Test
    fun toggleAllPeaks_switchesBetween14ersAndAllPeaks() {
        val repository = MountainsRepository(ApplicationProvider.getApplicationContext())
        val viewModel = MountainsViewModel(repository)

        val states = mutableListOf<MountainsScreenViewState>()
        collectorScope.launch {
            viewModel.mountainsScreenViewState.collect { states.add(it) }
        }

        val fourteenersState = awaitMountainList(viewModel)

        viewModel.onEvent(MountainsViewModelEvent.OnToggleAllPeaks)
        ShadowLooper.idleMainLooper()
        val allPeaksState = viewModel.mountainsScreenViewState.value as MountainsScreenViewState.MountainList

        assertThat(allPeaksState.showingAllPeaks).isTrue()
        assertThat(allPeaksState.mountains).hasSize(143)
        assertThat(allPeaksState.mountains.size).isGreaterThan(fourteenersState.mountains.size)

        viewModel.onEvent(MountainsViewModelEvent.OnToggleAllPeaks)
        ShadowLooper.idleMainLooper()
        val filteredBackState = viewModel.mountainsScreenViewState.value as MountainsScreenViewState.MountainList

        assertThat(filteredBackState.showingAllPeaks).isFalse()
        assertThat(filteredBackState.mountains).hasSize(fourteenersState.mountains.size)
    }

    @Test
    fun onZoomAll_emitsZoomAllScreenEvent() {
        val repository = MountainsRepository(ApplicationProvider.getApplicationContext())
        val viewModel = MountainsViewModel(repository)

        val receivedEvents = mutableListOf<MountainsScreenEvent>()
        collectorScope.launch {
            viewModel.getEventChannel().collect { receivedEvents.add(it) }
        }

        viewModel.onEvent(MountainsViewModelEvent.OnZoomAll)
        ShadowLooper.idleMainLooper()

        assertThat(receivedEvents).containsExactly(MountainsScreenEvent.OnZoomAll)
    }
}
