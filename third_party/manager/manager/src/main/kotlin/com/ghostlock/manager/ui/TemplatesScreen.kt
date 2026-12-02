package com.ghostlock.manager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.ghostlock.manager.ManagerRepository
import com.ghostlock.manager.ManagerStrings
import com.ghostlock.manager.ProfileTemplate
import com.ghostlock.manager.R
import kotlinx.coroutines.launch
import me.weishu.kernelsu.Natives

/**
 * Template library: ids in `/data/adb/ksu/profile/templates/`, edited as raw JSON.
 *
 * A form editor for templates would duplicate the app-profile form, so the editor
 * is the file itself: `ksud profile set-template` stores whatever it is given and
 * [ProfileTemplate] parses it for the app screen, which keeps unknown/forward
 * compatible keys visible instead of silently dropping them.
 */
@Composable
fun TemplatesScreen(
    repository: ManagerRepository,
    strings: ManagerStrings,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MaterialTheme {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var ids by remember { mutableStateOf<List<String>?>(null) }
            var editing by remember { mutableStateOf<Editing?>(null) }
            var deleting by remember { mutableStateOf<String?>(null) }
            var message by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()

            suspend fun reload() {
                ids = repository.templates()
            }

            LaunchedEffect(Unit) { reload() }

            Column(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.manager_arrow_back),
                            contentDescription = strings.back,
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        strings.templates,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        editing = Editing(id = "", text = skeleton(), existing = false)
                    }) { Text(strings.newTemplate) }
                }
                message?.let { text ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { message = null }) { Text(strings.cancel) }
                    }
                }

                val list = ids
                if (list == null) {
                    Row(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.width(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(strings.loading, style = MaterialTheme.typography.bodyMedium)
                    }
                    return@Column
                }
                if (list.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) { Text(strings.noTemplates) }
                    return@Column
                }
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    list.forEach { id ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    scope.launch {
                                        val text = repository.templateText(id)
                                        if (text == null) {
                                            message = "${strings.error}: $id"
                                        } else {
                                            editing = Editing(id = id, text = text, existing = true)
                                        }
                                    }
                                }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                id,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { deleting = id }) { Text(strings.delete) }
                        }
                        HorizontalDivider()
                    }
                }
            }

            deleting?.let { id ->
                AlertDialog(
                    onDismissRequest = { deleting = null },
                    title = { Text(strings.confirmDeleteTemplate) },
                    text = { Text(id, fontFamily = FontFamily.Monospace) },
                    confirmButton = {
                        TextButton(onClick = {
                            deleting = null
                            scope.launch {
                                repository.deleteTemplate(id)?.let { message = it }
                                reload()
                            }
                        }) { Text(strings.delete) }
                    },
                    dismissButton = {
                        TextButton(onClick = { deleting = null }) { Text(strings.cancel) }
                    },
                )
            }

            editing?.let { state ->
                TemplateEditor(
                    strings = strings,
                    state = state,
                    onDismiss = { editing = null },
                    onSave = { id, text ->
                        scope.launch {
                            val problem = ProfileTemplate.fromJson(text)
                            if (problem == null) {
                                message = "${strings.error}: ${strings.templateJson}"
                                return@launch
                            }
                            val error = repository.saveTemplateText(id, text)
                            if (error != null) {
                                message = error
                            } else {
                                editing = null
                                reload()
                            }
                        }
                    },
                )
            }
        }
    }
}

private data class Editing(val id: String, val text: String, val existing: Boolean)

@Composable
private fun TemplateEditor(
    strings: ManagerStrings,
    state: Editing,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var id by remember { mutableStateOf(state.id) }
    var text by remember { mutableStateOf(state.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (state.existing) state.id else strings.newTemplate) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = id,
                    onValueChange = { id = it.trim() },
                    label = { Text(strings.templateId) },
                    singleLine = true,
                    enabled = !state.existing,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(strings.templateJson) },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(id, text) }, enabled = id.isNotBlank()) {
                Text(strings.save)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } },
    )
}

/** A template edited through [ProfileTemplate] would lose unknown keys, so the skeleton is literal. */
private fun skeleton(): String = """
    {
      "id": "my-template",
      "name": "My template",
      "description": "what this profile is for",
      "namespace": "INHERITED",
      "uid": ${Natives.ROOT_UID},
      "gid": ${Natives.ROOT_GID},
      "groups": ["SYSTEM"],
      "capabilities": ["CAP_DAC_OVERRIDE","CAP_DAC_READ_SEARCH","CAP_NET_RAW","CAP_SYS_RAWIO","CAP_SYS_PTRACE","CAP_SYS_PACCT","CAP_SYS_ADMIN","CAP_SYS_NICE"],
      "context": "u:r:ksu:s0",
      "rules": [],
      "flags": ["NO_NEW_PRIVS"]
    }
""".trimIndent()
