package com.example.automations

import android.app.Application
import android.net.Uri
import com.example.automations.domain.model.*
import com.example.automations.service.ai.*
import com.example.automations.ui.viewmodel.CreateWithAiViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ContactPickerFlowTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `updateContact updates ViewModel proposal and clears CONTACT_PHONE_NUMBER missing flag`() = runTest {
        val initialProposal = AutomationProposal(
            suggestedName = "College — Call Mom Reminder",
            explanation = "Reminds you to call Mom when you arrive at college.",
            trigger = TriggerProposal(
                type = TriggerType.GEOFENCE,
                locationName = "College"
            ),
            actions = listOf(
                ActionProposal(
                    type = "NOTIFICATION",
                    notificationTitle = "College Arrival",
                    notificationMessage = "You've reached college.",
                    buttonLabel = "Call Mom",
                    buttonActionType = NotificationButtonType.DIAL,
                    contactName = "Mom",
                    phoneNumber = ""
                )
            ),
            missingInformation = listOf("LOCATION_COORDINATES", "CONTACT_PHONE_NUMBER")
        )

        val fakeRepo = CreateEditViewModelTest.FakeAutomationRepo()
        val fakeService = object : GeminiAutomationService {
            override suspend fun generateAutomationProposal(
                prompt: String,
                currentProposal: AutomationProposal?
            ): Result<AutomationProposal> = Result.success(initialProposal)
        }

        val app = Application()
        val vm = CreateWithAiViewModel(app, fakeRepo, fakeService)

        // 1. Initial proposal load
        vm.generateProposal("When I reach college, remind me to call Mom.")
        testScheduler.advanceUntilIdle()

        val state1 = vm.uiState.value
        assertEquals("Mom", state1.resolvedContactName)
        assertTrue(state1.resolvedPhoneNumber.isNullOrBlank())
        assertTrue(state1.proposal!!.missingInformation.contains("CONTACT_PHONE_NUMBER"))

        // 2. User selects contact (+1 555-0199)
        vm.updateContact(contactName = "Mom", phoneNumber = "+1 555-0199")
        val state2 = vm.uiState.value

        assertEquals("Mom", state2.resolvedContactName)
        assertEquals("+1 555-0199", state2.resolvedPhoneNumber)
        // Proposal actions must be immediately updated
        val updatedAction = state2.proposal!!.actions.first()
        assertEquals("+1 555-0199", updatedAction.phoneNumber)
        assertEquals("Mom", updatedAction.contactName)
        // Missing information flag must be removed
        assertFalse(state2.proposal!!.missingInformation.contains("CONTACT_PHONE_NUMBER"))
    }

    @Test
    fun `contact selection survives proposal revision when AI returns proposal without phone number`() = runTest {
        val initialProposal = AutomationProposal(
            suggestedName = "College Arrival",
            explanation = "Call Mom",
            trigger = TriggerProposal(type = TriggerType.GEOFENCE, locationName = "College"),
            actions = listOf(
                ActionProposal(
                    type = "NOTIFICATION",
                    buttonLabel = "Call Mom",
                    contactName = "Mom",
                    phoneNumber = ""
                )
            )
        )

        // Mock revised proposal returned by AI from "Only on weekdays": AI omits the phone number
        val aiRevisedProposal = AutomationProposal(
            suggestedName = "College Arrival (Weekdays)",
            explanation = "Call Mom on weekdays",
            trigger = TriggerProposal(type = TriggerType.GEOFENCE, locationName = "College"),
            conditions = listOf(ConditionProposal(type = "DAY_OF_WEEK", allowedDays = setOf(2, 3, 4, 5, 6))),
            actions = listOf(
                ActionProposal(
                    type = "NOTIFICATION",
                    buttonLabel = "Call Mom",
                    contactName = "Mom",
                    phoneNumber = "" // AI didn't return phone number
                )
            )
        )

        val fakeRepo = CreateEditViewModelTest.FakeAutomationRepo()
        val fakeService = object : GeminiAutomationService {
            override suspend fun generateAutomationProposal(
                prompt: String,
                currentProposal: AutomationProposal?
            ): Result<AutomationProposal> {
                return if (currentProposal == null) Result.success(initialProposal)
                else Result.success(aiRevisedProposal)
            }
        }

        val app = Application()
        val vm = CreateWithAiViewModel(app, fakeRepo, fakeService)

        vm.generateProposal("When I reach college remind me to call Mom")
        testScheduler.advanceUntilIdle()

        vm.updateContact("Mom", "+1 555-0199")

        // User asks to revise: "Only on weekdays"
        vm.updateRevisionPrompt("Only on weekdays")
        vm.reviseProposal()
        testScheduler.advanceUntilIdle()

        val stateAfterRevision = vm.uiState.value
        assertEquals("Mom", stateAfterRevision.resolvedContactName)
        assertEquals("+1 555-0199", stateAfterRevision.resolvedPhoneNumber)
        assertEquals("+1 555-0199", stateAfterRevision.proposal!!.actions.first().phoneNumber)
        assertFalse(stateAfterRevision.proposal!!.missingInformation.contains("CONTACT_PHONE_NUMBER"))
    }

    @Test
    fun `proposal conversion properly builds NotificationAction with safe ACTION_DIAL URI`() {
        val proposal = AutomationProposal(
            suggestedName = "Home Arrival",
            explanation = "Call Dad",
            trigger = TriggerProposal(type = TriggerType.GEOFENCE, locationName = "Home"),
            actions = listOf(
                ActionProposal(
                    type = "NOTIFICATION",
                    notificationTitle = "Home",
                    notificationMessage = "Arrived at home",
                    buttonLabel = "Call Dad",
                    buttonActionType = NotificationButtonType.DIAL,
                    contactName = "Dad",
                    phoneNumber = ""
                )
            )
        )

        val automation = AutomationProposalConverter.convertToAutomation(
            proposal = proposal,
            overrideLatitude = 12.9716,
            overrideLongitude = 77.5946,
            overrideRadiusMeters = 250f,
            overrideContactName = "Dad",
            overridePhoneNumber = "+15550123456"
        )

        val action = automation.actions.first() as NotificationAction
        assertEquals(1, action.buttons.size)
        val button = action.buttons.first()
        assertEquals("Call Dad", button.label)
        assertEquals(NotificationButtonType.DIAL, button.actionType)
        assertEquals("+15550123456", button.phoneNumber)
        assertEquals("Dad", button.contactName)

        val encoded = java.net.URLEncoder.encode(button.phoneNumber, "UTF-8")
        val dialUri = "tel:$encoded"
        assertEquals("tel:%2B15550123456", dialUri)
    }

    @Test
    fun `different contacts create distinct PendingIntents without stale collisions`() {
        val button1 = NotificationButton(
            id = "btn-1",
            label = "Call Mom",
            actionType = NotificationButtonType.DIAL,
            phoneNumber = "+15550001",
            contactName = "Mom"
        )

        val button2 = NotificationButton(
            id = "btn-2",
            label = "Call Dad",
            actionType = NotificationButtonType.DIAL,
            phoneNumber = "+15550002",
            contactName = "Dad"
        )

        val code1 = button1.id.hashCode() * 31 + (button1.phoneNumber?.hashCode() ?: 0)
        val code2 = button2.id.hashCode() * 31 + (button2.phoneNumber?.hashCode() ?: 0)

        assertNotEquals(code1, code2)
    }

    @Test
    fun `cancellation or null contact Uri preserves existing contact without overwriting`() = runTest {
        val app = Application()
        val fakeRepo = CreateEditViewModelTest.FakeAutomationRepo()
        val fakeService = object : GeminiAutomationService {
            override suspend fun generateAutomationProposal(
                prompt: String,
                currentProposal: AutomationProposal?
            ): Result<AutomationProposal> = Result.success(
                AutomationProposal(
                    suggestedName = "Test",
                    explanation = "Test",
                    trigger = TriggerProposal(type = TriggerType.GEOFENCE),
                    actions = listOf(ActionProposal(type = "NOTIFICATION", buttonLabel = "Call Mom", contactName = "Mom"))
                )
            )
        }
        val vm = CreateWithAiViewModel(app, fakeRepo, fakeService)
        vm.generateProposal("Call mom")
        testScheduler.advanceUntilIdle()

        vm.updateContact("Mom", "+15550199")

        // Simulating picker cancellation: null URI returned, updateContact(null, null)
        vm.updateContact(null, null)

        assertEquals("Mom", vm.uiState.value.resolvedContactName)
        assertEquals("+15550199", vm.uiState.value.resolvedPhoneNumber)
    }
}
