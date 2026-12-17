package com.privapp.personel.ui

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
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
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    Scaffold(
        containerColor = scheme.background,
        topBar = { Baslik("Kutular", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!vm.loading && vm.loadError == null) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    // Metin erişilebilirlik ağacına aktarılmadığı için açıklama simgeye verilir.
                    icon = { Icon(Icons.Default.Add, contentDescription = "Kutu ekle") },
                    text = { Text("Kutu ekle") },
                )
            }
        },
    ) { padding ->
        when {
            vm.loading -> Yukleniyor(Modifier.padding(padding))
            vm.loadError != null -> HataKutusu(
                vm.loadError!!,
                Modifier.padding(padding),
                title = "Kutular okunamadı",
                icon = Icons.Default.Warning,
                onAction = { vm.load() },
            )
            else -> LazyColumn(
                Modifier.padding(padding).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        BolumBasligi("Sabit kutular")
                        Kart(Modifier.fillMaxWidth()) {
                            SabitSatir("Fotoğraf", "Google Drive'da saklanır")
                            FieldDef.SABITLER.forEach { f ->
                                HorizontalDivider(color = scheme.outlineVariant)
                                SabitSatir(f.label, f.type.etiket)
                            }
                        }
                        BolumBasligi("Ek kutular", Modifier.padding(top = 12.dp))
                        if (vm.fields.isEmpty()) {
                            Kart(Modifier.fillMaxWidth()) {
                                Text(
                                    "Henüz ek kutu yok. Departman, Görev, E-posta gibi kutular ekleyebilirsiniz.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }
                }
                itemsIndexed(vm.fields, key = { _, f -> f.key }) { i, f ->
                    Kart(Modifier.fillMaxWidth(), onClick = { if (!vm.busy) editing = f }) {
                        Row(
                            Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(f.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${f.type.etiket} · ${f.key}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { vm.move(i, -1) }, enabled = !vm.busy && i > 0) {
                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Yukarı taşı")
                            }
                            IconButton(onClick = { vm.move(i, 1) }, enabled = !vm.busy && i < vm.fields.lastIndex) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Aşağı taşı")
                            }
                            IconButton(onClick = { deleting = f }, enabled = !vm.busy) {
                                Icon(Icons.Default.Delete, contentDescription = "Sil", tint = scheme.error)
                            }
                        }
                    }
                }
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
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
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

@Composable
private fun SabitSatir(title: String, subtitle: String) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.Default.Lock,
            contentDescription = "Sabit",
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp),
        )
    }
}
