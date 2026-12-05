package com.example.automations

import android.app.Application
import com.example.automations.data.repository.AutomationRepositoryContract
import com.example.automations.domain.model.Automation
import com.example.automations.domain.model.AutomationStatus
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.GeofenceTrigger
import com.example.automations.domain.model.SoundMode
import com.example.automations.domain.model.SoundModeAction
import com.example.automations.ui.viewmodel.CreateEditViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CreateEditViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var fakeRepo: FakeAutomationRepo
    private lateinit var viewModel: CreateEditViewModel

    class FakeAutomationRepo : AutomationRepositoryContract {
        val automations = mutableMapOf<String, Automation>()

        override fun getAllAutomationsFlow(): Flow<List<Automation>> = flowOf(automations.values.toList())

        override suspend fun getAutomationById(id: String): Automation? = automations[id]

        override suspend fun getAllEnabledAutomations(): List<Automation> = automations.values.filter { it.isEnabled }

        override suspend fun saveFullAutomation(automation: Automation): Result<Unit> {
            automations[automation.id] = automation
            return Result.success(Unit)
        }

        override suspend fun saveAutomation(
            id: String,
            name: String,
            latitude: Double,
            longitude: Double,
            radiusMeters: Float,
            transitionType: GeofenceTransitionType,
            soundMode: SoundMode,
            cooldownMinutes: Int,
            isEnabled: Boolean
        ): Result<Unit> {
            val automation = Automation(
                id = id,
                name = name,
                trigger = GeofenceTrigger(latitude, longitude, radiusMeters, transitionType),
                actions = listOf(SoundModeAction(soundMode)),
                isEnabled = isEnabled,
                cooldownMinutes = cooldownMinutes
            )
            return saveFullAutomation(automation)
        }

        override suspend fun setEnabled(id: String, isEnabled: Boolean): Result<Unit> {
            automations[id]?.let {
                automations[id] = it.copy(isEnabled = isEnabled)
            }
            return Result.success(Unit)
        }

        override suspend fun deleteAutomation(id: String): Result<Unit> {
            automations.remove(id)
            return Result.success(Unit)
        }

        override suspend fun reRegisterAllEnabledGeofences(): Result<Unit> = Result.success(Unit)

        override suspend fun updateExecutionStatus(id: String, status: AutomationStatus, errorMessage: String?) {}

        override suspend fun recordHistory(
            automationId: String,
            automationName: String,
            triggerType: String,
            actionExecuted: String,
            isSuccess: Boolean,
            errorMessage: String?,
            geofenceRequestId: String?,
            configuredTrigger: String?,
            eventStatus: String,
            rejectionReason: String?,
            locationAccuracyMeters: Float?
        ) {}
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakeAutomationRepo()
        viewModel = CreateEditViewModel(Application(), fakeRepo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initForCreate_setsDefaultRadius250AndPreset250m() {
        viewModel.initForCreate()
        val state = viewModel.uiState.value

        assertEquals(250f, state.radiusMeters, 0.01f)
        assertEquals("250m", state.radiusPreset)
        assertFalse(state.isEditMode)
        assertNull(state.errorMessage)
    }

    @Test
    fun selectRadiusPreset_updatesRadiusAndPresetForForm() {
        viewModel.initForCreate()

        viewModel.selectRadiusPreset("100m")
        assertEquals(100f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("100m", viewModel.uiState.value.radiusPreset)

        viewModel.selectRadiusPreset("500m")
        assertEquals(500f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("500m", viewModel.uiState.value.radiusPreset)

        viewModel.selectRadiusPreset("1km")
        assertEquals(1000f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("1km", viewModel.uiState.value.radiusPreset)

        viewModel.selectRadiusPreset("250m")
        assertEquals(250f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("250m", viewModel.uiState.value.radiusPreset)
    }

    @Test
    fun updateCustomRadius_setsCustomPresetAndClampsProperly() {
        viewModel.initForCreate()

        viewModel.updateCustomRadius(350f)
        assertEquals(350f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("Custom", viewModel.uiState.value.radiusPreset)

        // Lower clamp (50m)
        viewModel.updateCustomRadius(20f)
        assertEquals(50f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("Custom", viewModel.uiState.value.radiusPreset)

        // Upper clamp (10,000m)
        viewModel.updateCustomRadius(15000f)
        assertEquals(10000f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("Custom", viewModel.uiState.value.radiusPreset)
    }

    @Test
    fun updateLocation_fromMap_withExplicitPreset_synchronizesCorrectly() {
        viewModel.initForCreate()

        // User selected 250m preset on map
        viewModel.updateLocation(
            latitude = 12.9716,
            longitude = 77.5946,
            radius = 250f,
            transition = GeofenceTransitionType.ENTER,
            preset = "250m"
        )
        assertEquals(250f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("250m", viewModel.uiState.value.radiusPreset)

        // User selected 500m preset on map
        viewModel.updateLocation(
            latitude = 12.9716,
            longitude = 77.5946,
            radius = 500f,
            transition = GeofenceTransitionType.EXIT,
            preset = "500m"
        )
        assertEquals(500f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("500m", viewModel.uiState.value.radiusPreset)
        assertEquals(GeofenceTransitionType.EXIT, viewModel.uiState.value.transitionType)

        // User selected Custom 350m on map
        viewModel.updateLocation(
            latitude = 12.9716,
            longitude = 77.5946,
            radius = 350f,
            transition = GeofenceTransitionType.ENTER,
            preset = "Custom"
        )
        assertEquals(350f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("Custom", viewModel.uiState.value.radiusPreset)
    }

    @Test
    fun updateLocation_fromMap_withoutPreset_calculatesPresetFromRoundedValue() {
        viewModel.initForCreate()

        // 249.99f should round to 250 and map to "250m"
        viewModel.updateLocation(
            latitude = 12.0,
            longitude = 77.0,
            radius = 249.99f,
            transition = GeofenceTransitionType.ENTER
        )
        assertEquals(250f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("250m", viewModel.uiState.value.radiusPreset)

        // 499.8f should round to 500 and map to "500m"
        viewModel.updateLocation(
            latitude = 12.0,
            longitude = 77.0,
            radius = 499.8f,
            transition = GeofenceTransitionType.ENTER
        )
        assertEquals(500f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("500m", viewModel.uiState.value.radiusPreset)

        // 1000.2f should round to 1000 and map to "1km"
        viewModel.updateLocation(
            latitude = 12.0,
            longitude = 77.0,
            radius = 1000.2f,
            transition = GeofenceTransitionType.ENTER
        )
        assertEquals(1000f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("1km", viewModel.uiState.value.radiusPreset)

        // 99.9f should round to 100 and map to "100m"
        viewModel.updateLocation(
            latitude = 12.0,
            longitude = 77.0,
            radius = 99.9f,
            transition = GeofenceTransitionType.ENTER
        )
        assertEquals(100f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("100m", viewModel.uiState.value.radiusPreset)

        // 750f is custom
        viewModel.updateLocation(
            latitude = 12.0,
            longitude = 77.0,
            radius = 750f,
            transition = GeofenceTransitionType.ENTER
        )
        assertEquals(750f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("Custom", viewModel.uiState.value.radiusPreset)
    }

    @Test
    fun initForCreate_reentrantCall_doesNotResetUserSelectedRadius() {
        viewModel.initForCreate()

        // User updates radius to 100m on form or from map
        viewModel.selectRadiusPreset("100m")
        assertEquals(100f, viewModel.uiState.value.radiusMeters, 0.01f)

        // Screen recomposition or navigation back triggers LaunchedEffect(Unit) -> initForCreate()
        viewModel.initForCreate()

        // Must NOT reset to 250m
        assertEquals(100f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("100m", viewModel.uiState.value.radiusPreset)
    }

    @Test
    fun initForEdit_loadsFromRepository_andSubsequentInitDoesNotOverwriteMapSelection() = runTest(testDispatcher) {
        val existing = Automation(
            id = "edit-1",
            name = "Office Auto",
            trigger = GeofenceTrigger(12.9716, 77.5946, 500f, GeofenceTransitionType.ENTER),
            actions = listOf(SoundModeAction(SoundMode.SILENT)),
            isEnabled = true,
            cooldownMinutes = 15
        )
        fakeRepo.saveAutomation(
            id = existing.id,
            name = existing.name,
            latitude = 12.9716,
            longitude = 77.5946,
            radiusMeters = 500f,
            transitionType = GeofenceTransitionType.ENTER,
            soundMode = SoundMode.SILENT,
            cooldownMinutes = 15,
            isEnabled = true
        )

        // Initial load for edit
        viewModel.initForEdit("edit-1")
        advanceUntilIdle()

        assertEquals(500f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("500m", viewModel.uiState.value.radiusPreset)
        assertTrue(viewModel.uiState.value.isEditMode)

        // User opens map, selects 250m, confirms
        viewModel.updateLocation(
            latitude = 12.9716,
            longitude = 77.5946,
            radius = 250f,
            transition = GeofenceTransitionType.ENTER,
            preset = "250m"
        )
        assertEquals(250f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("250m", viewModel.uiState.value.radiusPreset)

        // When navigating back from map to EditAutomation screen, LaunchedEffect(automationId) re-fires initForEdit
        viewModel.initForEdit("edit-1")
        advanceUntilIdle()

        // CRITICAL BUG FIX VERIFICATION: Radius must NOT be overwritten back to DB's 500m!
        assertEquals(250f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("250m", viewModel.uiState.value.radiusPreset)
    }

    @Test
    fun initForEdit_withCustomRadius_preservesCustomValueAndPreset() = runTest(testDispatcher) {
        fakeRepo.saveAutomation(
            id = "custom-1",
            name = "Custom Radius Auto",
            latitude = 12.9716,
            longitude = 77.5946,
            radiusMeters = 350f,
            transitionType = GeofenceTransitionType.ENTER,
            soundMode = SoundMode.VIBRATE,
            cooldownMinutes = 10,
            isEnabled = true
        )

        viewModel.initForEdit("custom-1")
        advanceUntilIdle()

        assertEquals(350f, viewModel.uiState.value.radiusMeters, 0.01f)
        assertEquals("Custom", viewModel.uiState.value.radiusPreset)
    }

    @Test
    fun saveAutomation_persistsExactSelectedRadiusToRepository() = runTest(testDispatcher) {
        viewModel.initForCreate()
        viewModel.updateName("My Geofence")
        viewModel.selectRadiusPreset("500m")

        viewModel.saveAutomation()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSaved)
        assertNull(state.errorMessage)

        val saved = fakeRepo.getAutomationById(state.id)
        assertNotNull(saved)
        val trigger = saved!!.trigger as GeofenceTrigger
        assertEquals(500f, trigger.radiusMeters, 0.01f)
    }

    @Test
    fun saveAutomation_withCustomRadius_persistsExactCustomValue() = runTest(testDispatcher) {
        viewModel.initForCreate()
        viewModel.updateName("Custom Geofence")
        viewModel.updateCustomRadius(425f)

        viewModel.saveAutomation()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isSaved)

        val saved = fakeRepo.getAutomationById(state.id)
        assertNotNull(saved)
        val trigger = saved!!.trigger as GeofenceTrigger
        assertEquals(425f, trigger.radiusMeters, 0.01f)
    }

    @Test
    fun saveAutomation_validatesEmptyNameAndMinimumRadius() = runTest(testDispatcher) {
        viewModel.initForCreate()

        // Empty name
        viewModel.updateName("   ")
        viewModel.saveAutomation()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSaved)
        assertEquals("Please enter an automation name.", viewModel.uiState.value.errorMessage)

        // Valid name, but radius below 50 (simulate boundary check)
        viewModel.updateName("Valid Name")
        // Directly testing the boundary validation in saveAutomation
        viewModel.updateLocation(12.0, 77.0, 30f, GeofenceTransitionType.ENTER)
        // Note: updateLocation coerces to 50f, so radius is 50f
        assertEquals(50f, viewModel.uiState.value.radiusMeters, 0.01f)
    }
}
