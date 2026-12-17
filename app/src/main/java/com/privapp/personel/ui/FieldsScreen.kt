package com.privapp.personel.ui

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privapp.personel.data.FieldDef
import com.privapp.personel.data.FieldType
import kotlinx.coroutines.launch

class FieldsViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph

    var fields by mutableStateOf<List<FieldDef>>(emptyList())
        private set
    var loading by mutableStateOf(true)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    init {
        load()
    }

    fun load() {
        loading = true
        loadError = null
        viewModelScope.launch {
            try {
                fields = g.repo.loadFields()
            } catch (e: Exception) {
                loadError = e.mesaj()
            } finally {
                loading = false
            }
        }
    }

    private fun change(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                block()
                fields = g.repo.loadFields()
            } catch (e: Exception) {
                message = e.mesaj()
            } finally {
                busy = false
            }
        }
    }

    fun add(label: String, type: FieldType) = change { g.repo.addField(label, type) }

    fun update(def: FieldDef) = change { g.repo.updateField(def) }

    fun delete(key: String) = change { g.repo.deleteField(key) }

    fun move(index: Int, delta: Int) {
        val target = index + delta
        if (target !in fields.indices) return
        val keys = fields.map { it.key }.toMutableList()
        keys.add(target, keys.removeAt(index))
        change { g.repo.saveFieldOrder(keys) }
    }
}

@Composable
fun FieldsScreen(onBack: () -> Unit, vm: FieldsViewModel = viewModel()) {
    val snackbar = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FieldDef?>(null) }
    var deleting by remember { mutableStateOf<FieldDef?>(null) }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    Scaffold(
        topBar = { Baslik("Kutular", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!vm.loading && vm.loadError == null) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text("Kutu ekle") },
                )
            }
        },
    ) { padding ->
        when {
            vm.loading -> Yukleniyor(Modifier.padding(padding))
            vm.loadError != null -> HataKutusu(vm.loadError!!, Modifier.padding(padding), onAction = { vm.load() })
            else -> LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                item {
                    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(
                        "Sabit kutular",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                    ListItem(
                        headlineContent = { Text("Fotoğraf") },
                        supportingContent = { Text("Google Drive'da saklanır") },
                        trailingContent = { Icon(Icons.Default.Lock, contentDescription = "Sabit") },
                    )
                    FieldDef.SABITLER.forEach { f ->
                        ListItem(
                            headlineContent = { Text(f.label) },
                            supportingContent = { Text(f.type.etiket) },
                            trailingContent = { Icon(Icons.Default.Lock, contentDescription = "Sabit") },
                        )
                    }
                    HorizontalDivider()
                    Text(
                        "Ek kutular",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                    if (vm.fields.isEmpty()) {
                        Text(
                            "Henüz ek kutu yok. Örneğin Departman, Görev, E-posta gibi kutular ekleyebilirsiniz.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                itemsIndexed(vm.fields, key = { _, f -> f.key }) { i, f ->
                    ListItem(
                        headlineContent = { Text(f.label) },
                        supportingContent = { Text("${f.type.etiket} · ${f.key}") },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { vm.move(i, -1) }, enabled = !vm.busy && i > 0) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Yukarı taşı")
                                }
                                IconButton(onClick = { vm.move(i, 1) }, enabled = !vm.busy && i < vm.fields.lastIndex) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Aşağı taşı")
                                }
                                IconButton(onClick = { editing = f }, enabled = !vm.busy) {
                                    Icon(Icons.Default.Edit, contentDescription = "Düzenle")
                                }
                                IconButton(onClick = { deleting = f }, enabled = !vm.busy) {
                                    Icon(Icons.Default.Delete, contentDescription = "Sil")
                                }
                            }
                        },
                    )
                    HorizontalDivider()
                }
                item { Column(Modifier.padding(bottom = 96.dp)) {} }
            }
        }
    }

    if (adding) {
        FieldDialog(
            title = "Kutu ekle",
            initial = null,
            onDismiss = { adding = false },
            onSave = { label, type ->
                adding = false
                vm.add(label, type)
            },
        )
    }
    editing?.let { f ->
        FieldDialog(
            title = "Kutuyu düzenle",
            initial = f,
            onDismiss = { editing = null },
            onSave = { label, type ->
                editing = null
                vm.update(f.copy(label = label, type = type))
            },
        )
    }
    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("\"${f.label}\" silinsin mi?") },
            text = { Text("Bu kutu ve tüm personeldeki bu kutuya yazılmış veriler kalıcı olarak silinir.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    vm.delete(f.key)
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Vazgeç") } },
        )
    }
}

@Composable
private fun FieldDialog(
    title: String,
    initial: FieldDef?,
    onDismiss: () -> Unit,
    onSave: (String, FieldType) -> Unit,
) {
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var type by remember { mutableStateOf(initial?.type ?: FieldType.METIN) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(60) },
                    label = { Text("Kutu adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Secim("Tür", FieldType.entries, type, { it.etiket }, { type = it })
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(label.trim(), type) }, enabled = label.isNotBlank()) { Text("Kaydet") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Vazgeç") } },
    )
}
