package com.ghostlock.manager.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ghostlock.manager.AppProfileRules
import com.ghostlock.manager.ManagerRepository
import com.ghostlock.manager.ManagerStrings
import com.ghostlock.manager.ProfileTemplate
import com.ghostlock.manager.R
import com.ghostlock.manager.SaveResult
import com.ghostlock.manager.profile.Capabilities
import com.ghostlock.manager.profile.Groups
import kotlinx.coroutines.launch
import me.weishu.kernelsu.Natives

/** Which app the screen is editing. */
data class ProfileTarget(val packageName: String, val label: String, val uid: Int)

/**
 * Per-app root profile: grant, root mode (default / template / custom), the
 * custom credentials and the package's SELinux rules.
 *
 * The limits come from [AppProfileRules] because `setAppProfile` only answers
 * `false` when they are exceeded, and a template is expanded into the profile
 * before saving (the kernel stores `template_name` but never resolves it).
 */
@Composable
fun AppProfileScreen(
    repository: ManagerRepository,
    strings: ManagerStrings,
    target: ProfileTarget,
    onBack: () -> Unit,
    onOpenTemplates: () -> Unit,
    modifier: Modifier = Modifier,
) {
    MaterialTheme {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var profile by remember { mutableStateOf<Natives.Profile?>(null) }
            var templateIds by remember { mutableStateOf<List<String>>(emptyList()) }
            var rules by remember { mutableStateOf("") }
            var message by remember { mutableStateOf<String?>(null) }
            var busy by remember { mutableStateOf(false) }
            var mode by remember { mutableStateOf(Mode.Default) }
            var picker by remember { mutableStateOf<Picker?>(null) }
            var offeredTemplate by remember { mutableStateOf<String?>(null) }
            var identity by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()

            LaunchedEffect(target.packageName) {
                val loaded = repository.appProfile(target.packageName, target.uid)
                profile = loaded
                rules = repository.sepolicy(target.packageName)
                templateIds = repository.templates()
                mode = when {
                    loaded == null || !loaded.allowSu -> Mode.Default
                    loaded.rootUseDefault -> Mode.Default
                    loaded.rootTemplate != null -> Mode.Template
                    else -> Mode.Custom
                }
            }

            fun save() {
                val current = profile ?: return
                val edited = when (mode) {
                    Mode.Default -> current.copy(rootUseDefault = true, rootTemplate = null)
                    Mode.Template -> current.copy(rootUseDefault = false)
                    Mode.Custom -> current.copy(rootUseDefault = false, rootTemplate = null)
                }
                scope.launch {
                    busy = true
                    message = when (val result = repository.saveAppProfile(edited)) {
                        SaveResult.Ok -> {
                            profile = AppProfileRules.normalize(edited)
                            repository.setSepolicy(target.packageName, rules) ?: strings.saved
                        }

                        is SaveResult.Invalid -> problemText(result.problem, strings)
                        is SaveResult.Failed -> result.message
                    }
                    busy = false
                }
            }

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
                    Column(Modifier.weight(1f)) {
                        Text(strings.appProfile, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${target.label}  ${target.packageName}  uid ${target.uid}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    TextButton(
                        onClick = {
                            scope.launch { identity = repository.suIdentity() }
                        },
                        enabled = !busy,
                    ) { Text(strings.testRoot) }
                    TextButton(onClick = ::save, enabled = profile != null && !busy) {
                        Text(strings.save)
                    }
                }
                Text(
                    strings.applyModeHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                identity?.let { text ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { identity = null }) { Text(strings.cancel) }
                    }
                }
                message?.let { text ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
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

                val current = profile
                if (current == null) {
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

                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Card(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                strings.grantRoot,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = current.allowSu,
                                onCheckedChange = { granted ->
                                    profile = current.copy(allowSu = granted)
                                    mode = Mode.Default
                                },
                            )
                        }
                        Hint(
                            if (AppProfileRules.canEverEscape(target.uid)) {
                                strings.sharedUidNote
                            } else {
                                strings.systemUidNote
                            },
                        )
                    }

                    if (current.allowSu) {
                        SectionTitle(strings.modeLabel)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Mode.entries.forEach { candidate ->
                                FilterChip(
                                    selected = mode == candidate,
                                    onClick = {
                                        mode = candidate
                                        if (candidate != Mode.Template) {
                                            profile = current.copy(rootTemplate = null)
                                        }
                                    },
                                    label = { Text(modeText(candidate, strings)) },
                                )
                            }
                        }

                        when (mode) {
                            Mode.Default -> Unit
                            Mode.Template -> TemplateSection(
                                strings = strings,
                                templateIds = templateIds,
                                selected = current.rootTemplate,
                                onRefreshTemplates = {
                                    scope.launch { templateIds = repository.templates() }
                                },
                                onManage = onOpenTemplates,
                                onSelect = { offeredTemplate = it },
                            )

                            Mode.Custom -> CustomSection(
                                strings = strings,
                                profile = current,
                                onProfileChange = { profile = it },
                                onPickGroups = { picker = Picker.Groups },
                                onPickCapabilities = { picker = Picker.Capabilities },
                            )
                        }

                        SectionTitle(strings.sepolicy)
                        OutlinedTextField(
                            value = rules,
                            onValueChange = { rules = it },
                            label = { Text(strings.sepolicyHint) },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        )
                    } else {
                        SectionTitle(strings.nonRootLabel)
                        Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    strings.umountModules,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                Switch(
                                    checked = current.umountModules,
                                    onCheckedChange = { profile = current.copy(umountModules = it) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(24.dp))
                }
            }

            when (picker) {
                Picker.Groups -> MultiPickerDialog(
                    title = strings.pickGroups,
                    summary = "${profile?.groups?.size ?: 0} / ${AppProfileRules.MAX_GROUPS}",
                    strings = strings,
                    rows = remember {
                        Groups.all.map {
                            PickerRow(it.key, it.display, "${it.gid}  ${it.description}")
                        }
                    },
                    selectedKeys = remember(profile?.groups) {
                        profile?.groups?.mapNotNull { Groups.of(it)?.key }?.toSet().orEmpty()
                    },
                    onDismiss = { picker = null },
                    onToggle = { key, checked ->
                        val group = Groups.find(key)
                        val current = profile
                        if (group != null && current != null) {
                            val groups = current.groups.toMutableList()
                            if (checked) {
                                if (groups.size < AppProfileRules.MAX_GROUPS) groups += group.gid
                            } else {
                                groups -= group.gid
                            }
                            profile = current.copy(groups = groups)
                        }
                    },
                )

                Picker.Capabilities -> MultiPickerDialog(
                    title = strings.pickCapabilities,
                    summary = strings.capabilityNote,
                    strings = strings,
                    rows = remember {
                        Capabilities.all.map { PickerRow(it.key, it.display, it.description) }
                    },
                    selectedKeys = remember(profile?.capabilities) {
                        profile?.capabilities?.mapNotNull { Capabilities.of(it)?.key }?.toSet().orEmpty()
                    },
                    onDismiss = { picker = null },
                    onToggle = { key, checked ->
                        val capability = Capabilities.find(key)
                        val current = profile
                        if (capability != null && current != null) {
                            val caps = current.capabilities.toMutableList()
                            if (checked) caps += capability.bit else caps -= capability.bit
                            profile = current.copy(capabilities = caps.distinct().sorted())
                        }
                    },
                )

                null -> Unit
            }

            offeredTemplate?.let { id ->
                AlertDialog(
                    onDismissRequest = { offeredTemplate = null },
                    title = { Text(strings.applyTemplate) },
                    text = { Text(id, fontFamily = FontFamily.Monospace) },
                    confirmButton = {
                        TextButton(onClick = {
                            offeredTemplate = null
                            scope.launch {
                                val current = profile ?: return@launch
                                val template = repository.templateText(id)
                                    ?.let { ProfileTemplate.fromJson(it) }
                                if (template == null) {
                                    message = "${strings.error}: $id"
                                } else {
                                    profile = template.toProfile(current)
                                    if (template.rules.isNotEmpty()) rules = template.rulesText
                                    mode = Mode.Template
                                }
                            }
                        }) { Text(strings.applyTemplate) }
                    },
                    dismissButton = {
                        TextButton(onClick = { offeredTemplate = null }) { Text(strings.cancel) }
                    },
                )
            }
        }
    }
}

private enum class Mode { Default, Template, Custom }

private enum class Picker { Groups, Capabilities }

private data class PickerRow(val key: String, val title: String, val summary: String)

private fun modeText(mode: Mode, strings: ManagerStrings): String = when (mode) {
    Mode.Default -> strings.modeDefault
    Mode.Template -> strings.modeTemplate
    Mode.Custom -> strings.modeCustom
}

private fun problemText(problem: AppProfileRules.Problem, strings: ManagerStrings): String = when (problem) {
    AppProfileRules.Problem.GROUPS_TOO_MANY -> strings.problemGroups
    AppProfileRules.Problem.DOMAIN_BLANK -> strings.problemDomainBlank
    AppProfileRules.Problem.DOMAIN_TOO_LONG -> strings.problemDomainLong
    AppProfileRules.Problem.CAPABILITY_OUT_OF_RANGE -> strings.problemCapability
    AppProfileRules.Problem.NAMESPACE_OUT_OF_RANGE -> strings.problemNamespace
    AppProfileRules.Problem.NOT_GRANTED -> strings.grantRoot
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun TemplateSection(
    strings: ManagerStrings,
    templateIds: List<String>,
    selected: String?,
    onRefreshTemplates: () -> Unit,
    onManage: () -> Unit,
    onSelect: (String) -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(12.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                strings.templates,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRefreshTemplates) { Text(strings.refresh) }
            TextButton(onClick = onManage) { Text(strings.templates) }
        }
        if (templateIds.isEmpty()) {
            Hint(strings.noTemplates)
        }
        templateIds.forEach { id ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable { onSelect(id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    id,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.weight(1f),
                )
                if (id == selected) {
                    Text(
                        strings.modeTemplate,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun CustomSection(
    strings: ManagerStrings,
    profile: Natives.Profile,
    onProfileChange: (Natives.Profile) -> Unit,
    onPickGroups: () -> Unit,
    onPickCapabilities: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(
                label = strings.uidLabel,
                value = profile.uid,
                onChange = { onProfileChange(profile.copy(uid = it)) },
                modifier = Modifier.weight(1f),
            )
            NumberField(
                label = strings.gidLabel,
                value = profile.gid,
                onChange = { onProfileChange(profile.copy(gid = it)) },
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${strings.groupsLabel}  ${profile.groups.size} / ${AppProfileRules.MAX_GROUPS}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onPickGroups) { Text(strings.pickGroups) }
        }
        Text(
            profile.groups.joinToString(" ") { gid -> Groups.of(gid)?.display ?: gid.toString() },
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${strings.capabilitiesLabel}  ${profile.capabilities.size}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onPickCapabilities) { Text(strings.pickCapabilities) }
        }
        Text(
            profile.capabilities.joinToString(" ") { bit ->
                Capabilities.of(bit)?.display ?: bit.toString()
            },
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Hint(strings.capabilityNote)
        OutlinedTextField(
            value = profile.context,
            onValueChange = { onProfileChange(profile.copy(context = it)) },
            label = { Text(strings.domainLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        )
        Text(strings.namespaceLabel, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Natives.Namespace.INHERITED to strings.namespaceInherited,
                Natives.Namespace.GLOBAL to strings.namespaceGlobal,
                Natives.Namespace.INDIVIDUAL to strings.namespaceIndividual,
            ).forEach { (namespace, label) ->
                FilterChip(
                    selected = profile.namespace == namespace.ordinal,
                    onClick = { onProfileChange(profile.copy(namespace = namespace.ordinal)) },
                    label = { Text(label) },
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                strings.noNewPrivs,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = profile.flags and AppProfileRules.FLAG_NO_NEW_PRIVS != 0L,
                onCheckedChange = { checked ->
                    onProfileChange(
                        profile.copy(
                            flags = if (checked) AppProfileRules.FLAG_NO_NEW_PRIVS else 0L,
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun NumberField(
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { text -> text.toIntOrNull()?.let(onChange) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun MultiPickerDialog(
    title: String,
    summary: String,
    strings: ManagerStrings,
    rows: List<PickerRow>,
    selectedKeys: Set<String>,
    onDismiss: () -> Unit,
    onToggle: (String, Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val visible = rows.filter {
        query.isBlank() || it.title.contains(query, true) || it.key.contains(query, true)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 480.dp)) {
                Text(summary, style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(strings.search) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.fillMaxWidth()) {
                    items(visible, key = { it.key }) { row ->
                        val checked = selectedKeys.contains(row.key)
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable { onToggle(row.key, !checked) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggle(row.key, it) },
                            )
                            Column(Modifier.weight(1f)) {
                                Text(row.title, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    row.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } },
    )
}
