package com.example.automations.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.automations.data.repository.AutomationRepository
import com.example.automations.domain.engine.AutomationEngine
import com.example.automations.domain.model.Automation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class AutomationListUiState(
    val automations: List<Automation> = emptyList(),
    val isLoading: Boolean = true,
    val userMessage: String? = null
)

class AutomationListViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AutomationRepository.getInstance(application)
    private val engine = AutomationEngine.getInstance(application)

    private val _uiState = MutableStateFlow(AutomationListUiState())
    val uiState: StateFlow<AutomationListUiState> = _uiState.asStateFlow()

    init {
        observeAutomations()
    }

    private fun observeAutomations() {
        viewModelScope.launch {
            repository.getAllAutomationsFlow()
                .catch { e ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        userMessage = "Failed to load automations: ${e.message}"
                    )
                }
                .collect { list ->
                    _uiState.value = _uiState.value.copy(
                        automations = list,
                        isLoading = false
                    )
                }
        }
    }

    fun toggleEnabled(automation: Automation) {
        viewModelScope.launch {
            val newEnabled = !automation.isEnabled
            val result = repository.setEnabled(automation.id, newEnabled)
            if (result.isFailure) {
                _uiState.value = _uiState.value.copy(
                    userMessage = result.exceptionOrNull()?.message ?: "Failed to update state"
                )
            } else {
                val stateText = if (newEnabled) "enabled" else "disabled"
                _uiState.value = _uiState.value.copy(
                    userMessage = "'${automation.name}' $stateText"
                )
            }
        }
    }

    fun duplicateAutomation(automation: Automation) {
        viewModelScope.launch {
            val result = repository.duplicateAutomation(automation.id)
            if (result.isFailure) {
                _uiState.value = _uiState.value.copy(
                    userMessage = "Failed to duplicate: ${result.exceptionOrNull()?.message}"
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    userMessage = "Duplicated '${automation.name}'"
                )
            }
        }
    }

    fun deleteAutomation(automation: Automation) {
        viewModelScope.launch {
            val result = repository.deleteAutomation(automation.id)
            if (result.isFailure) {
                _uiState.value = _uiState.value.copy(
                    userMessage = "Failed to delete: ${result.exceptionOrNull()?.message}"
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    userMessage = "Deleted '${automation.name}'"
                )
            }
        }
    }

    fun runNow(automation: Automation) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(userMessage = "Running '${automation.name}'...")
            val report = engine.runNow(automation.id)
            val msg = if (report.isSuccess) {
                "Ran successfully: ${report.actionSummary}"
            } else {
                "Run failed: ${report.errorMessage ?: "Unknown error"}"
            }
            _uiState.value = _uiState.value.copy(userMessage = msg)
        }
    }

    fun clearUserMessage() {
        _uiState.value = _uiState.value.copy(userMessage = null)
    }
}
