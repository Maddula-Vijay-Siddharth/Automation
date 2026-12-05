package com.example.automations.ui.screen

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.automations.domain.model.GeofenceTransitionType
import com.example.automations.domain.model.TriggerType
import com.example.automations.service.ai.AutomationProposal
import com.example.automations.ui.component.*
import com.example.automations.ui.theme.*
import com.example.automations.ui.viewmodel.CreateWithAiViewModel
import com.example.automations.util.ContactPickerHelper
import com.example.automations.util.PermissionHelper
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateWithAiScreen(
    viewModel: CreateWithAiViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToMap: (Double, Double, Float, String, String) -> Unit,
    onEditManually: ((AutomationProposal) -> Unit)? = null
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    var showManualContactDialog by remember { mutableStateOf(false) }
    var manualContactName by remember { mutableStateOf("") }
    var manualPhoneNumber by remember { mutableStateOf("") }

    // Standard Contact Picker Launcher
    val contactPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { contactUri: Uri? ->
        if (contactUri != null) {
            val (name, number) = ContactPickerHelper.resolveContactDetails(context, contactUri)
            viewModel.updateContact(name, number)
        }
    }

    // Permission launcher for READ_CONTACTS
    val requestContactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        contactPickerLauncher.launch(null)
    }

    val launchContactPicker = {
        if (!PermissionHelper.hasReadContacts(context)) {
            requestContactsPermissionLauncher.launch(android.Manifest.permission.READ_CONTACTS)
        } else {
            contactPickerLauncher.launch(null)
        }
    }

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) {
            onNavigateBack()
        }
    }

    // Manual Contact Dialog Fallback
    if (showManualContactDialog) {
        AlertDialog(
            onDismissRequest = { showManualContactDialog = false },
            title = { Text("Enter Contact Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Specify the contact name and phone number for the call button.")
                    OutlinedTextFieldWrapper(
                        value = manualContactName,
                        onValueChange = { manualContactName = it },
                        label = "Contact Name (e.g. Mom)",
                        singleLine = true
                    )
                    OutlinedTextFieldWrapper(
                        value = manualPhoneNumber,
                        onValueChange = { manualPhoneNumber = it },
                        label = "Phone Number (e.g. +1 555-0199)",
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateContact(
                            manualContactName.ifBlank { "Contact" },
                            manualPhoneNumber.ifBlank { null }
                        )
                        showManualContactDialog = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualContactDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            HudTopBar(
                title = if (uiState.proposal == null) "Create with AI" else "Review AI Automation",
                subtitle = if (uiState.proposal == null)
                    "Powered by Google Gemini"
                else "Check details before saving",
                onBackClick = onNavigateBack
            )
        }
    ) { padding ->
        HudBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
            // Error banner
            if (uiState.errorMessage != null) {
                InfoBanner(
                    message = uiState.errorMessage!!,
                    variant = BannerVariant.Error,
                    onDismiss = { viewModel.clearError() }
                )
            }

            if (uiState.proposal == null) {
                // ---------------------------------------------
                // PROMPT INPUT STATE
                // ---------------------------------------------
                TonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ShapeCard,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            IconBadge(
                                icon = Icons.Default.AutoAwesome,
                                size = 36.dp,
                                iconSize = 20.dp,
                                backgroundColor = MaterialTheme.colorScheme.primary,
                                iconColor = MaterialTheme.colorScheme.onPrimary,
                                shape = ShapeSmall
                            )
                            Text(
                                text = "What do you want your phone to do?",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "Describe your automation in plain words. Gemini will configure the trigger, conditions, and actions for you.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextFieldWrapper(
                    value = uiState.prompt,
                    onValueChange = { viewModel.updatePrompt(it) },
                    label = "Your automation request",
                    placeholder = "e.g. When I reach college, remind me to call Mom.",
                    minLines = 3,
                    maxLines = 5
                )

                Text(
                    text = "Try these examples:",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                val examplePrompts = listOf(
                    "When I reach college, remind me to call Mom.",
                    "Every weekday at 8 AM, show a notification reminding me to leave for college.",
                    "When I connect to my home Wi-Fi, set my phone to Ring.",
                    "When I leave Home, set my phone to Vibrate.",
                    "When my battery drops below 20%, notify me."
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    examplePrompts.forEach { example ->
                        TonalCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.updatePrompt(example) },
                            shape = ShapeMedium,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lightbulb,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = example,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                HudActionButton(
                    text = if (uiState.isLoading) "Synthesizing..." else "Generate Automation",
                    onClick = { viewModel.generateProposal() },
                    icon = Icons.Default.AutoAwesome,
                    enabled = !uiState.isLoading && uiState.prompt.isNotBlank(),
                    isLoading = uiState.isLoading,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                // ---------------------------------------------
                // PROPOSAL REVIEW STATE
                // ---------------------------------------------
                val proposal = uiState.proposal!!

                TonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ShapeCard,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = proposal.suggestedName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = proposal.explanation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Breakdown Card: WHEN -> ONLY IF -> THEN
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = 1.dp,
                    shape = ShapeCard
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // WHEN
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "WHEN",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val triggerText = when (proposal.trigger.type) {
                                TriggerType.GEOFENCE -> {
                                    val act = if (proposal.trigger.transition == GeofenceTransitionType.ENTER) "enter" else "leave"
                                    val loc = uiState.resolvedLocationName ?: proposal.trigger.locationName ?: "location"
                                    "You $act $loc (${uiState.resolvedRadiusMeters.toInt()}m radius)"
                                }
                                TriggerType.TIME -> {
                                    val timeStr = String.format(Locale.US, "%02d:%02d", proposal.trigger.hour ?: 8, proposal.trigger.minute ?: 0)
                                    "Time reaches $timeStr"
                                }
                                TriggerType.WIFI -> "You ${if (proposal.trigger.wifiConnected) "connect to" else "disconnect from"} Wi-Fi ${proposal.trigger.wifiSsid ?: ""}"
                                TriggerType.BLUETOOTH -> "You ${if (proposal.trigger.bluetoothConnected) "connect to" else "disconnect from"} Bluetooth ${proposal.trigger.bluetoothName ?: ""}"
                                TriggerType.BATTERY -> "Phone is ${if (proposal.trigger.batteryCharging == true) "plugged in" else "unplugged"}"
                                else -> "Trigger: ${proposal.trigger.type}"
                            }
                            Text(
                                text = triggerText,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        // ONLY IF (Conditions)
                        if (proposal.conditions.isNotEmpty()) {
                            SpacedDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "ONLY IF",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = proposal.conditions.joinToString(", ") { c ->
                                        when (c.type) {
                                            "DAY_OF_WEEK" -> "Only on specific days"
                                            "TIME_RANGE" -> "Between ${c.startHour}:${c.startMinute} and ${c.endHour}:${c.endMinute}"
                                            "CHARGING" -> "Phone is charging"
                                            "WIFI" -> "Connected to Wi-Fi"
                                            else -> c.type
                                        }
                                    },
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        // THEN (Actions)
                        SpacedDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "THEN",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            proposal.actions.forEach { action ->
                                when (action.type) {
                                    "NOTIFICATION" -> {
                                        Text(
                                            text = "Show notification: \"${action.notificationTitle ?: "Alert"}\"",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "\"${action.notificationMessage ?: ""}\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        if (!action.buttonLabel.isNullOrBlank()) {
                                            TonalCard(
                                                modifier = Modifier.padding(top = 4.dp),
                                                shape = ShapeMedium,
                                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                            ) {
                                                Column(modifier = Modifier.padding(8.dp)) {
                                                    Text(
                                                        text = "NOTIFICATION BUTTON: ${action.buttonLabel}",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    val contactDesc = uiState.resolvedContactName ?: action.contactName ?: "selected contact"
                                                    val phoneDesc = uiState.resolvedPhoneNumber ?: action.phoneNumber ?: ""
                                                    val displayContact = if (phoneDesc.isNotBlank()) "$contactDesc ($phoneDesc)" else contactDesc
                                                    Text(
                                                        text = "WHEN BUTTON IS TAPPED: Open phone app ready to call $displayContact",
                                                        style = MaterialTheme.typography.bodySmall
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    "SOUND_MODE" -> {
                                        Text(
                                            text = "Set sound mode to ${action.soundMode?.name ?: "VIBRATE"}",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    "DELAY" -> {
                                        Text(
                                            text = "Wait ${action.delaySeconds ?: 5} seconds",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------------------------------------------
                // CLARIFICATIONS & USER SELECTIONS
                // ---------------------------------------------
                val needsLocation = proposal.trigger.type == TriggerType.GEOFENCE
                val hasNotificationButton = proposal.actions.any { !it.buttonLabel.isNullOrBlank() }

                if (needsLocation || hasNotificationButton) {
                    SectionHeader(title = "Customize Details")
                }

                // Location Clarification Card
                if (needsLocation) {
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        elevation = 1.dp,
                        shape = ShapeCard,
                        containerColor = if (uiState.resolvedLatitude == null)
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)
                        else MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    IconBadge(
                                        icon = Icons.Default.LocationOn,
                                        size = 36.dp,
                                        iconSize = 18.dp,
                                        backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                                        iconColor = MaterialTheme.colorScheme.primary,
                                        shape = ShapeSmall
                                    )
                                    Column {
                                        Text(
                                            text = "Location: ${uiState.resolvedLocationName ?: proposal.trigger.locationName ?: "Place"}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (uiState.resolvedLatitude != null)
                                                "${String.format(Locale.US, "%.4f", uiState.resolvedLatitude)}, ${String.format(Locale.US, "%.4f", uiState.resolvedLongitude)} • ${uiState.resolvedRadiusMeters.toInt()}m"
                                            else "Location coordinates not selected yet",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        onNavigateToMap(
                                            uiState.resolvedLatitude ?: 12.9716,
                                            uiState.resolvedLongitude ?: 77.5946,
                                            uiState.resolvedRadiusMeters,
                                            proposal.trigger.transition.name,
                                            "${uiState.resolvedRadiusMeters.toInt()}m"
                                        )
                                    },
                                    shape = ShapeSmall
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Text(if (uiState.resolvedLatitude != null) "Change" else "Select on Map")
                                    }
                                }
                            }

                            // Radius Preset Chips
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(100f, 250f, 500f, 1000f).forEach { r ->
                                    FilterChip(
                                        selected = uiState.resolvedRadiusMeters == r,
                                        onClick = { viewModel.updateRadius(r) },
                                        label = { Text("${r.toInt()}m") }
                                    )
                                }
                            }
                        }
                    }
                }

                // Contact Clarification Card
                if (hasNotificationButton) {
                    val notifBtn = proposal.actions.firstOrNull { !it.buttonLabel.isNullOrBlank() }
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth(),
                        elevation = 1.dp,
                        shape = ShapeCard,
                        containerColor = if (uiState.resolvedPhoneNumber.isNullOrBlank())
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconBadge(
                                    icon = Icons.Default.Phone,
                                    size = 44.dp,
                                    iconSize = 22.dp,
                                    backgroundColor = MaterialTheme.colorScheme.primaryContainer,
                                    iconColor = MaterialTheme.colorScheme.primary,
                                    shape = ShapeMedium
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Notification Button: ${notifBtn?.buttonLabel ?: "Call"}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (!uiState.resolvedPhoneNumber.isNullOrBlank())
                                            "${uiState.resolvedContactName ?: "Contact"}: ${uiState.resolvedPhoneNumber}"
                                        else "No phone number selected yet",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (!uiState.resolvedPhoneNumber.isNullOrBlank()) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (!uiState.resolvedPhoneNumber.isNullOrBlank())
                                            MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.error
                                    )
                                }
                            }

                            // Action buttons row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { showManualContactDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp),
                                    shape = ShapeSmall
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text("Type Number")
                                    }
                                }

                                Button(
                                    onClick = { launchContactPicker() },
                                    modifier = Modifier
                                        .weight(1.3f)
                                        .height(44.dp),
                                    shape = ShapeSmall
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.ContactPhone,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text("Pick Contact")
                                    }
                                }
                            }
                        }
                    }
                }

                // Revision with AI Section
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = 1.dp,
                    shape = ShapeCard
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Ask AI to change something",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextFieldWrapper(
                                value = uiState.revisionPrompt,
                                onValueChange = { viewModel.updateRevisionPrompt(it) },
                                placeholder = "e.g. Only on weekdays, or change action to Vibrate",
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = { viewModel.reviseProposal() },
                                enabled = !uiState.isRevising && uiState.revisionPrompt.isNotBlank(),
                                shape = ShapeSmall
                            ) {
                                if (uiState.isRevising) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text("Revise")
                                }
                            }
                        }
                    }
                }

                // Final Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { viewModel.cancel() },
                        modifier = Modifier.weight(1f),
                        shape = ShapeSmall
                    ) {
                        Text("Start Over")
                    }

                    HudActionButton(
                        text = "Confirm & Create",
                        onClick = { viewModel.confirmAndSave() },
                        icon = Icons.Default.Check,
                        modifier = Modifier.weight(2f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}