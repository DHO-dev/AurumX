package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.AurumUiState
import com.example.ui.theme.LocalMarketColors

@Composable
fun SettingsAiKeySection(
    uiState: AurumUiState,
    draftApiKey: String,
    onDraftApiKeyChange: (String) -> Unit,
    showApiKey: Boolean,
    onToggleShowApiKey: () -> Unit,
    savedFeedback: Boolean,
    onSavedFeedbackChange: (Boolean) -> Unit,
    onSaveGeminiApiKey: (String) -> Unit
) {
    val marketColors = LocalMarketColors.current
    val focusManager = LocalFocusManager.current
    val hasAppKey = uiState.settings.geminiApiKey.isNotBlank()
    val statusColor = when {
        hasAppKey -> marketColors.bullish
        uiState.isUsingBuildConfigKey -> marketColors.goldAccent
        else -> marketColors.bearish
    }
    val statusLabel = when {
        hasAppKey -> "Clé personnelle active (stockée sur l'appareil)"
        uiState.isUsingBuildConfigKey -> "Clé intégrée au build active"
        else -> "Aucune clé configurée — analyse IA désactivée"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                width = 1.dp,
                color = if (uiState.isGeminiKeyConfigured) {
                    marketColors.goldAccent.copy(alpha = 0.4f)
                } else {
                    marketColors.bearish.copy(alpha = 0.55f)
                }
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = "Clé API Gemini",
                        tint = marketColors.goldAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "CLÉ API GEMINI (SANS EXPIRATION)",
                        style = MaterialTheme.typography.labelMedium,
                        color = marketColors.goldAccent
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor
                    )
                }

                Text(
                    text = "Créez votre clé gratuite sur aistudio.google.com/apikey et collez-la ci-dessous. Elle reste stockée localement sur votre téléphone sans jeton expirant.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = draftApiKey,
                    onValueChange = {
                        onDraftApiKeyChange(it)
                        onSavedFeedbackChange(false)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("gemini_api_key_input"),
                    label = { Text("Clé API Gemini (AIza...)") },
                    placeholder = { Text("AIzaSy...") },
                    singleLine = true,
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            onSaveGeminiApiKey(draftApiKey)
                            onSavedFeedbackChange(true)
                        }
                    ),
                    trailingIcon = {
                        IconButton(
                            onClick = onToggleShowApiKey,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("toggle_api_key_visibility_button")
                        ) {
                            Icon(
                                imageVector = if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showApiKey) "Masquer la clé API" else "Afficher la clé API"
                            )
                        }
                    }
                )

                if (savedFeedback) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = marketColors.bullish,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Clé enregistrée. Synchronisation et analyse IA lancées.",
                            style = MaterialTheme.typography.labelSmall,
                            color = marketColors.bullish
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onSaveGeminiApiKey(draftApiKey)
                            onSavedFeedbackChange(draftApiKey.trim().isNotEmpty())
                        },
                        enabled = draftApiKey.trim().isNotEmpty(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_gemini_api_key_button"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = marketColors.goldAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = "Enregistrer & Analyser",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    if (draftApiKey.isNotEmpty() || hasAppKey) {
                        OutlinedButton(
                            onClick = {
                                focusManager.clearFocus()
                                onDraftApiKeyChange("")
                                onSavedFeedbackChange(false)
                                onSaveGeminiApiKey("")
                            },
                            modifier = Modifier.testTag("clear_gemini_api_key_button")
                        ) {
                            Text(
                                text = "Effacer",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }

        // Legal & Risk disclaimer
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = marketColors.warningContainer.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, marketColors.warning.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = null,
                    tint = marketColors.warning
                )
                Text(
                    text = stringResource(R.string.disclaimer_full),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
