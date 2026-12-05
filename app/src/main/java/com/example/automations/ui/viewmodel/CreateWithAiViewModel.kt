package com.example.automations.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.automations.data.repository.AutomationRepository
import com.example.automations.data.repository.AutomationRepositoryContract
import com.example.automations.domain.model.TriggerType
import com.example.automations.service.ai.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CreateWithAiUiState(
    val prompt: String = "",
    val isLoading: Boolean = false,
    val proposal: AutomationProposal? = null,
    val errorMessage: String? = null,
    val isSaved: Boolean = false,

    // Overrides / clarifications resolved by user
    val resolvedLatitude: Double? = null,
    val resolvedLongitude: Double? = null,
    val resolvedRadiusMeters: Float = 250f,
    val resolvedLocationName: String? = null,
    val resolvedTransitionType: com.example.automations.domain.model.GeofenceTransitionType? = null,

    val resolvedContactName: String? = null,
    val resolvedPhoneNumber: String? = null,

    val revisionPrompt: String = "",
    val isRevising: Boolean = false
)

class CreateWithAiViewModel @JvmOverloads constructor(
    application: Application,
    private val repository: AutomationRepositoryContract = AutomationRepository.getInstance(application),
    private val geminiService: GeminiAutomationService = GeminiAutomationServiceImpl(application)
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(CreateWithAiUiState())
    val uiState: StateFlow<CreateWithAiUiState> = _uiState.asStateFlow()

    fun updatePrompt(text: String) {
        _uiState.value = _uiState.value.copy(prompt = text, errorMessage = null)
    }

    fun updateRevisionPrompt(text: String) {
        _uiState.value = _uiState.value.copy(revisionPrompt = text)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun generateProposal(promptToUse: String? = null) {
        val query = (promptToUse ?: _uiState.value.prompt).trim()
        if (query.isBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Please enter what you want your phone to do.")
            return
        }

        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)

        viewModelScope.launch {
            val result = geminiService.generateAutomationProposal(query)
            result.fold(
                onSuccess = { proposal ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        proposal = proposal,
                        prompt = query,
                        resolvedLatitude = proposal.trigger.latitude,
                        resolvedLongitude = proposal.trigger.longitude,
                        resolvedRadiusMeters = proposal.trigger.radiusMeters,
                        resolvedLocationName = proposal.trigger.locationName,
                        resolvedContactName = proposal.actions.firstOrNull { !it.contactName.isNullOrBlank() }?.contactName,
                        resolvedPhoneNumber = proposal.actions.firstOrNull { !it.phoneNumber.isNullOrBlank() }?.phoneNumber,
                        errorMessage = null
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = error.localizedMessage ?: "Failed to generate automation with AI."
                    )
                }
            )
        }
    }

    fun reviseProposal() {
        val revision = _uiState.value.revisionPrompt.trim()
        val current = _uiState.value.proposal ?: return
        if (revision.isBlank()) return

        _uiState.value = _uiState.value.copy(isRevising = true, errorMessage = null)

        viewModelScope.launch {
            val result = geminiService.generateAutomationProposal(revision, currentProposal = current)
            result.fold(
                onSuccess = { newProposal ->
                    val carriedContact = newProposal.actions.firstOrNull { !it.contactName.isNullOrBlank() }?.contactName ?: _uiState.value.resolvedContactName
                    val carriedPhone = newProposal.actions.firstOrNull { !it.phoneNumber.isNullOrBlank() }?.phoneNumber ?: _uiState.value.resolvedPhoneNumber

                    val mergedProposal = if (!carriedPhone.isNullOrBlank()) {
                        val mergedActions = newProposal.actions.map { action ->
                            if (!action.buttonLabel.isNullOrBlank() || action.type == "CALL" || action.type == "SMS") {
                                action.copy(
                                    contactName = carriedContact ?: action.contactName,
                                    phoneNumber = carriedPhone
                                )
                            } else action
                        }
                        val mergedMissing = newProposal.missingInformation.filter { it != "CONTACT_PHONE_NUMBER" }
                        newProposal.copy(actions = mergedActions, missingInformation = mergedMissing)
                    } else {
                        newProposal
                    }

                    _uiState.value = _uiState.value.copy(
                        isRevising = false,
                        proposal = mergedProposal,
                        revisionPrompt = "",
                        resolvedLatitude = mergedProposal.trigger.latitude ?: _uiState.value.resolvedLatitude,
                        resolvedLongitude = mergedProposal.trigger.longitude ?: _uiState.value.resolvedLongitude,
                        resolvedRadiusMeters = if (mergedProposal.trigger.radiusMeters != 250f || current.trigger.radiusMeters == 250f) {
                            mergedProposal.trigger.radiusMeters
                        } else {
                            _uiState.value.resolvedRadiusMeters
                        },
                        resolvedLocationName = mergedProposal.trigger.locationName ?: _uiState.value.resolvedLocationName,
                        resolvedContactName = carriedContact,
                        resolvedPhoneNumber = carriedPhone,
                        errorMessage = null
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isRevising = false,
                        errorMessage = error.localizedMessage ?: "Failed to revise automation with AI."
                    )
                }
            )
        }
    }

    fun updateLocation(lat: Double, lng: Double, radius: Float, name: String? = null, transition: com.example.automations.domain.model.GeofenceTransitionType? = null) {
        _uiState.value = _uiState.value.copy(
            resolvedLatitude = lat,
            resolvedLongitude = lng,
            resolvedRadiusMeters = radius,
            resolvedLocationName = name ?: _uiState.value.resolvedLocationName,
            resolvedTransitionType = transition ?: _uiState.value.resolvedTransitionType
        )
    }

    fun updateRadius(radius: Float) {
        _uiState.value = _uiState.value.copy(resolvedRadiusMeters = radius)
    }

    fun updateContact(contactName: String?, phoneNumber: String?) {
        val currentProposal = _uiState.value.proposal
        val newContactName = contactName ?: _uiState.value.resolvedContactName
        val newPhoneNumber = phoneNumber ?: _uiState.value.resolvedPhoneNumber

        val updatedProposal = if (currentProposal != null) {
            val updatedActions = currentProposal.actions.map { action ->
                if (!action.buttonLabel.isNullOrBlank() || action.type == "CALL" || action.type == "SMS") {
                    action.copy(
                        contactName = newContactName ?: action.contactName,
                        phoneNumber = newPhoneNumber ?: action.phoneNumber
                    )
                } else {
                    action
                }
            }
            val updatedMissing = currentProposal.missingInformation.filter {
                if (!newPhoneNumber.isNullOrBlank() && it == "CONTACT_PHONE_NUMBER") false else true
            }
            currentProposal.copy(actions = updatedActions, missingInformation = updatedMissing)
        } else {
            null
        }

        _uiState.value = _uiState.value.copy(
            proposal = updatedProposal ?: currentProposal,
            resolvedContactName = newContactName,
            resolvedPhoneNumber = newPhoneNumber
        )
    }

    fun confirmAndSave() {
        val proposal = _uiState.value.proposal ?: return

        // Check if location coordinates are required but still missing
        if (proposal.trigger.type == TriggerType.GEOFENCE &&
            _uiState.value.resolvedLatitude == null &&
            proposal.trigger.latitude == null
        ) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Please tap 'Select on Map' to choose the location for this automation."
            )
            return
        }

        val automation = AutomationProposalConverter.convertToAutomation(
            proposal = proposal,
            overrideLatitude = _uiState.value.resolvedLatitude,
            overrideLongitude = _uiState.value.resolvedLongitude,
            overrideRadiusMeters = _uiState.value.resolvedRadiusMeters,
            overrideContactName = _uiState.value.resolvedContactName,
            overridePhoneNumber = _uiState.value.resolvedPhoneNumber,
            overrideTransitionType = _uiState.value.resolvedTransitionType
        )

        viewModelScope.launch {
            val result = repository.saveFullAutomation(automation)
            if (result.isSuccess) {
                _uiState.value = _uiState.value.copy(isSaved = true)
            } else {
                _uiState.value = _uiState.value.copy(
                    errorMessage = result.exceptionOrNull()?.localizedMessage ?: "Failed to save automation locally."
                )
            }
        }
    }

    fun cancel() {
        _uiState.value = CreateWithAiUiState()
    }
}
