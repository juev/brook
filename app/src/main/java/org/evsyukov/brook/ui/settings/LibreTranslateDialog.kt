package org.evsyukov.brook.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.launch
import okhttp3.HttpUrl
import org.evsyukov.brook.R
import org.evsyukov.brook.data.translation.TranslationPreferences
import org.evsyukov.brook.data.translation.libreTranslateServer
import org.evsyukov.brook.data.translation.validTranslationLanguage
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Locale

@Composable
internal fun LibreTranslateDialog(
    prefs: TranslationPreferences,
    onSave: suspend (HttpUrl?, String, String?, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(prefs.libre?.server?.toString().orEmpty()) }
    var language by remember { mutableStateOf(prefs.language.ifBlank { Locale.getDefault().language }) }
    var apiKey by remember { mutableStateOf("") }
    var discardKey by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val server = libreTranslateServer(address)
    val keepKey = !discardKey && server != null && server == prefs.libre?.server && prefs.libre.hasKey
    fun save(destination: HttpUrl?) {
        saving = true
        failed = false
        scope.launch {
            try {
                onSave(destination, Locale.forLanguageTag(language).toLanguageTag(), apiKey.trim().ifBlank { null }, keepKey && apiKey.isBlank())
                onDismiss()
            } catch (_: IOException) {
                failed = true
            } catch (_: GeneralSecurityException) {
                failed = true
            } finally {
                saving = false
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.translation_libre_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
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
                OutlinedTextField(
                    value = language,
                    onValueChange = { language = it },
                    label = { Text(stringResource(R.string.translation_language)) },
                    enabled = !saving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("libre-language"),
                )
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
                if (prefs.libre != null) {
                    TextButton(onClick = { save(null) }, enabled = !saving, modifier = Modifier.testTag("libre-disable")) {
                        Text(stringResource(R.string.translation_libre_disable))
                    }
                }
                if (failed) Text(stringResource(R.string.translation_libre_save_failed))
            }
        },
        confirmButton = {
            TextButton(
                onClick = { save(server) },
                enabled = !saving && server != null && validTranslationLanguage(language) && apiKey.length <= 4096,
                modifier = Modifier.testTag("libre-save"),
            ) { Text(stringResource(R.string.translation_libre_enable)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
