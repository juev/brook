package org.evsyukov.brook.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import org.evsyukov.brook.R
import org.evsyukov.brook.data.translation.TranslationPreferences
import org.evsyukov.brook.data.translation.TranslationProvider
import org.evsyukov.brook.data.translation.libreTranslateServer
import org.evsyukov.brook.data.translation.offlineModels
import org.evsyukov.brook.data.translation.validTranslationLanguage
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Locale

@Composable
internal fun TranslationSettingsDialog(
    prefs: TranslationPreferences,
    onSave: suspend (TranslationProvider, String, Boolean, HttpUrl?, String?, Boolean) -> Unit,
    onClear: suspend () -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(prefs.provider) }
    var address by remember { mutableStateOf(prefs.libre?.server?.toString().orEmpty()) }
    var language by remember { mutableStateOf(prefs.language.ifBlank { Locale.getDefault().language }) }
    var offlineLanguage by remember { mutableStateOf(prefs.offlineLanguage) }
    var consent by remember { mutableStateOf(prefs.consent) }
    var apiKey by remember { mutableStateOf("") }
    var discardKey by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<Int?>(null) }
    var cacheCleared by remember { mutableStateOf(false) }
    val server = libreTranslateServer(address)
    val keepKey = !discardKey && server != null && server == prefs.libre?.server && prefs.libre.hasKey
    val validLanguage = validTranslationLanguage(language)
    val canSave = when (provider) {
        TranslationProvider.FRESHGO -> validLanguage
        TranslationProvider.LIBRE_TRANSLATE -> validLanguage && server != null && apiKey.length <= 4096
        TranslationProvider.ON_DEVICE -> true
    }

    fun submit(error: Int, action: suspend () -> Unit) {
        saving = true
        failure = null
        cacheCleared = false
        scope.launch {
            try {
                action()
            } catch (_: IOException) {
                failure = error
            } catch (_: GeneralSecurityException) {
                failure = error
            } finally {
                saving = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.translation_settings_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.selectableGroup()) {
                    for (choice in TranslationProvider.entries) {
                        val (label, tag) = when (choice) {
                            TranslationProvider.FRESHGO -> R.string.translation_provider_freshgo to "freshgo"
                            TranslationProvider.LIBRE_TRANSLATE -> R.string.translation_libre_settings to "libre"
                            TranslationProvider.ON_DEVICE -> R.string.translation_provider_device to "device"
                        }
                        val selected = provider == choice
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected, enabled = !saving, role = Role.RadioButton, onClick = { provider = choice })
                                .testTag("translation-provider-$tag"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null, enabled = !saving)
                            Text(stringResource(label))
                        }
                    }
                }
                when (provider) {
                    TranslationProvider.FRESHGO -> {
                        Text(stringResource(R.string.translation_disclosure))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(consent, enabled = !saving, role = Role.Checkbox, onValueChange = { consent = it })
                                .testTag("translation-consent"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Checkbox(checked = consent, onCheckedChange = null, enabled = !saving)
                            Text(stringResource(R.string.translation_consent))
                        }
                    }
                    TranslationProvider.LIBRE_TRANSLATE -> {
                        Text(stringResource(R.string.translation_libre_setup))
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text(stringResource(R.string.translation_libre_url)) },
                            isError = address.isNotBlank() && server == null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            enabled = !saving,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("libre-url"),
                        )
                    }
                    TranslationProvider.ON_DEVICE -> {
                        var expanded by remember { mutableStateOf(false) }
                        val locale = LocalConfiguration.current.locales[0]
                        fun label(code: String) = Locale.forLanguageTag(code).getDisplayLanguage(locale)
                            .replaceFirstChar { it.titlecase(locale) }
                        Box {
                            TextButton(
                                onClick = { expanded = true },
                                enabled = !saving,
                                modifier = Modifier.testTag("translation-offline-language"),
                            ) { Text(stringResource(R.string.translation_device_language, label(offlineLanguage))) }
                            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                                for (code in offlineModels.keys) {
                                    DropdownMenuItem(
                                        text = { Text(label(code)) },
                                        onClick = { offlineLanguage = code; expanded = false },
                                        modifier = Modifier.testTag("translation-offline-$code"),
                                    )
                                }
                            }
                        }
                        val bytes = offlineModels.getValue(offlineLanguage).sumOf { it.size }
                        Text(stringResource(R.string.translation_device_setup, (bytes + 500_000) / 1_000_000))
                    }
                }
                if (provider != TranslationProvider.ON_DEVICE) {
                    OutlinedTextField(
                        value = language,
                        onValueChange = { language = it },
                        label = { Text(stringResource(R.string.translation_language)) },
                        isError = !validLanguage,
                        enabled = !saving,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("translation-language"),
                    )
                }
                if (provider == TranslationProvider.LIBRE_TRANSLATE) {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(stringResource(R.string.translation_libre_key)) },
                        supportingText = if (keepKey) ({ Text(stringResource(R.string.translation_libre_key_saved)) }) else null,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = !saving,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("libre-key"),
                    )
                    if (keepKey) {
                        TextButton(onClick = { discardKey = true; apiKey = "" }, enabled = !saving) {
                            Text(stringResource(R.string.translation_libre_remove_key))
                        }
                    }
                }
                TextButton(
                    onClick = {
                        submit(R.string.translation_clear_failed) {
                            onClear()
                            cacheCleared = true
                        }
                    },
                    enabled = !saving,
                    modifier = Modifier.testTag("translation-clear"),
                ) { Text(stringResource(R.string.translation_clear)) }
                failure?.let { Text(stringResource(it)) }
                if (cacheCleared) Text(stringResource(R.string.translation_cache_cleared))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    submit(R.string.translation_settings_save_failed) {
                        val usesLibre = provider == TranslationProvider.LIBRE_TRANSLATE
                        onSave(
                            provider,
                            if (provider == TranslationProvider.ON_DEVICE) offlineLanguage else Locale.forLanguageTag(language).toLanguageTag(),
                            consent,
                            server.takeIf { usesLibre },
                            apiKey.trim().takeIf { usesLibre && it.isNotEmpty() },
                            usesLibre && keepKey && apiKey.isBlank(),
                        )
                        onDismiss()
                    }
                },
                enabled = !saving && canSave,
                modifier = Modifier.testTag("translation-save"),
            ) { Text(stringResource(R.string.translation_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
