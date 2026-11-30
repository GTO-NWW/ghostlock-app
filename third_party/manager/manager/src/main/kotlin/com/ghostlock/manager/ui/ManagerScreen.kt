package com.ghostlock.manager.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ghostlock.manager.KsuStatus
import com.ghostlock.manager.ManagerRepository
import com.ghostlock.manager.ManagerStrings
import com.ghostlock.manager.ModuleEntry
import com.ghostlock.manager.R
import com.ghostlock.manager.SuEntry
import kotlinx.coroutines.launch

/**
 * The management surface: status, superuser grants and modules.
 *
 * State is local (`remember`) instead of a ViewModel because the screen is a
 * full-screen route owned by the host app and reloads everything on refresh.
 */
@Composable
fun ManagerScreen(
    repository: ManagerRepository,
    strings: ManagerStrings,
    onBack: () -> Unit,
    onOpenProfile: (SuEntry) -> Unit = {},
    onOpenTemplates: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    MaterialTheme {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var tab by rememberSaveable { mutableIntStateOf(0) }
            var refreshKey by remember { mutableIntStateOf(0) }
            var status by remember { mutableStateOf<KsuStatus?>(null) }
            var modules by remember { mutableStateOf<List<ModuleEntry>?>(null) }
            var superusers by remember { mutableStateOf<List<SuEntry>?>(null) }
            var includeSystem by rememberSaveable { mutableStateOf(false) }
            var query by rememberSaveable { mutableStateOf("") }
            var message by remember { mutableStateOf<String?>(null) }
            var pendingUninstall by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()

            fun reload() {
                refreshKey++
            }

            LaunchedEffect(refreshKey) {
                status = null
                status = runCatching { repository.status() }
                    .getOrElse { KsuStatus(error = it::class.simpleName + ": " + it.message) }
                modules = runCatching { repository.modules() }.getOrElse { error ->
                    message = error.message
                    emptyList()
                }
            }
            LaunchedEffect(tab, includeSystem, refreshKey) {
                if (tab != 1) return@LaunchedEffect
                superusers = null
                superusers = runCatching { repository.superusers(includeSystem) }.getOrElse { error ->
                    message = error.message
                    emptyList()
                }
            }

            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    scope.launch {
                        message = repository.installModule(uri)
                        reload()
                    }
                }
            }

            Column(
                Modifier
                    .fillMaxSize()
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
                        text = strings.title,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenTemplates) { Text(strings.templates) }
                    TextButton(onClick = ::reload) { Text(strings.refresh) }
                }
                PrimaryTabRow(selectedTabIndex = tab) {
                    listOf(strings.tabStatus, strings.tabSuperuser, strings.tabModules)
                        .forEachIndexed { index, label ->
                            Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
                        }
                }
                message?.let { text ->
                    Row(
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = text,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { message = null }) { Text(strings.cancel) }
                    }
                }
                when (tab) {
                    0 -> StatusTab(status, strings)
                    1 -> SuperuserTab(
                        entries = superusers,
                        strings = strings,
                        includeSystem = includeSystem,
                        query = query,
                        onQueryChange = { query = it },
                        onIncludeSystemChange = { includeSystem = it; reload() },
                        onToggle = { entry, allowed ->
                            scope.launch {
                                message = repository.setSuAllowed(entry, allowed)
                                reload()
                            }
                        },
                        onOpenProfile = onOpenProfile,
                    )

                    else -> ModulesTab(
                        modules = modules,
                        strings = strings,
                        pendingUninstall = pendingUninstall,
                        onInstall = { picker.launch(arrayOf("application/zip", "application/octet-stream")) },
                        onToggle = { module, enabled ->
                            scope.launch {
                                message = repository.setModuleEnabled(module.id, enabled)
                                reload()
                            }
                        },
                        onAction = { module ->
                            scope.launch { message = repository.runModuleAction(module.id) }
                        },
                        onAskUninstall = { pendingUninstall = it },
                        onConfirmUninstall = { id ->
                            pendingUninstall = null
                            scope.launch {
                                message = repository.uninstallModule(id)
                                reload()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusTab(status: KsuStatus?, strings: ManagerStrings) {
    if (status == null) {
        Loading(strings)
        return
    }
    if (!status.moduleLoaded) {
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.TopStart) {
            Text(strings.moduleNotLoaded, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Text(
                text = if (status.manager) strings.managerYes else strings.managerNo,
                color = if (status.manager) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        status.error?.let { error ->
            item { Text("${strings.error}: $error", color = MaterialTheme.colorScheme.error) }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    InfoRow(strings.kernel, status.kernelRelease)
                    InfoRow(strings.uapi, "${status.kernelUapi} / ${status.managerUapi}")
                    InfoRow(strings.selinux, status.selinux)
                    InfoRow(strings.safeMode, status.safeMode.toString())
                    InfoRow(strings.lateLoad, status.lateLoadMode.toString())
                    InfoRow(strings.lkm, status.lkmMode.toString())
                    InfoRow(strings.superuserCount, status.superuserCount.toString())
                    InfoRow(strings.moduleCount, status.moduleCount?.toString() ?: "—")
                    InfoRow(strings.suCompat, status.suEnabled.toString())
                    InfoRow(strings.umount, status.umountEnabled.toString())
                    InfoRow(strings.hideSelinux, status.selinuxHideEnabled.toString())
                }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
        )
    }
}

@Composable
private fun SuperuserTab(
    entries: List<SuEntry>?,
    strings: ManagerStrings,
    includeSystem: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
    onIncludeSystemChange: (Boolean) -> Unit,
    onToggle: (SuEntry, Boolean) -> Unit,
    onOpenProfile: (SuEntry) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                label = { Text(strings.search) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(strings.showSystem, style = MaterialTheme.typography.bodySmall)
            Switch(checked = includeSystem, onCheckedChange = onIncludeSystemChange)
        }
        if (entries == null) {
            Loading(strings)
            return
        }
        val visible = entries.filter {
            query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true)
        }
        if (visible.isEmpty()) {
            Empty(strings)
            return
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(visible, key = { it.packageName + it.uid }) { entry ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onOpenProfile(entry) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${entry.packageName}  uid ${entry.uid}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    Text(
                        if (entry.allowSu) strings.granted else strings.denied,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (entry.allowSu) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = entry.allowSu, onCheckedChange = { onToggle(entry, it) })
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ModulesTab(
    modules: List<ModuleEntry>?,
    strings: ManagerStrings,
    pendingUninstall: String?,
    onInstall: () -> Unit,
    onToggle: (ModuleEntry, Boolean) -> Unit,
    onAction: (ModuleEntry) -> Unit,
    onAskUninstall: (String) -> Unit,
    onConfirmUninstall: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onInstall) { Text(strings.install) }
            Spacer(Modifier.weight(1f))
            Text(
                strings.rebootHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        pendingUninstall?.let { id ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${strings.confirmUninstall} ($id)", modifier = Modifier.weight(1f))
                TextButton(onClick = { onConfirmUninstall(id) }) { Text(strings.uninstall) }
            }
        }
        if (modules == null) {
            Loading(strings)
            return
        }
        if (modules.isEmpty()) {
            Empty(strings, strings.noModules)
            return
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(modules, key = { it.id }) { module ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = module.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            "${module.id}  ${module.version}".trim(),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                        if (module.description.isNotBlank()) {
                            Text(
                                module.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (module.hasAction) {
                        TextButton(onClick = { onAction(module) }) { Text(strings.action) }
                    }
                    Text(
                        module.id,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.width(0.dp).clickable { onAskUninstall(module.id) },
                    )
                    Switch(checked = module.enabled, onCheckedChange = { onToggle(module, it) })
                    TextButton(onClick = { onAskUninstall(module.id) }) { Text(strings.uninstall) }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun Loading(strings: ManagerStrings) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(strings.loading, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Empty(strings: ManagerStrings, text: String = strings.empty) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
