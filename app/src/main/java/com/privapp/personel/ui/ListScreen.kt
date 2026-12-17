package com.privapp.personel.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privapp.personel.data.Person
import kotlinx.coroutines.launch
import java.util.Locale

class ListViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph

    var persons by mutableStateOf<List<Person>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var loaded by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var query by mutableStateOf("")

    val sqlAyarli: Boolean get() = g.settings.sqlConfig()?.tamam == true

    fun photoUrl(p: Person): String? = p.fotoId?.let { g.drive.photoUrl(it) }

    fun load() {
        if (loading) return
        if (!sqlAyarli) {
            persons = emptyList()
            loaded = false
            error = null
            return
        }
        loading = true
        viewModelScope.launch {
            try {
                persons = g.repo.listPersons()
                error = null
                loaded = true
            } catch (e: Exception) {
                error = e.mesaj()
            } finally {
                loading = false
            }
        }
    }

    fun filtered(): List<Person> {
        val q = query.trim().lowercase(TR)
        if (q.isEmpty()) return persons
        val digits = q.filter { it.isDigit() }
        return persons.filter { p ->
            p.adSoyad.lowercase(TR).contains(q) ||
                (digits.length >= 2 && p.telefon.filter { it.isDigit() }.contains(digits)) ||
                p.telefon.contains(q) ||
                p.ekstra.values.any { it.lowercase(TR).contains(q) }
        }
    }

    private companion object {
        val TR: Locale = Locale.forLanguageTag("tr-TR")
    }
}

fun ara(context: Context, telefon: String) {
    val number = telefon.filter { it.isDigit() || it == '+' }
    if (number.isEmpty()) return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    vm: ListViewModel = viewModel(),
) {
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.load() }

    Scaffold(
        topBar = {
            Baslik("Personel Listesi") {
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, contentDescription = "Ayarlar") }
            }
        },
        floatingActionButton = {
            if (vm.sqlAyarli) {
                FloatingActionButton(onClick = onAdd) { Icon(Icons.Default.Add, contentDescription = "Personel ekle") }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when {
                !vm.sqlAyarli -> HataKutusu(
                    "Başlamak için SQL sunucu bilgilerini girin.",
                    actionLabel = "Ayarları aç",
                    onAction = onSettings,
                )

                vm.error != null && !vm.loaded -> HataKutusu(
                    vm.error!!,
                    onAction = { vm.load() },
                    secondaryLabel = "Ayarları aç",
                    onSecondary = onSettings,
                )

                !vm.loaded -> Yukleniyor()

                else -> {
                    OutlinedTextField(
                        value = vm.query,
                        onValueChange = { vm.query = it },
                        placeholder = { Text("Ara") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (vm.query.isNotEmpty()) {
                                IconButton(onClick = { vm.query = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Temizle")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    vm.error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    PullToRefreshBox(
                        isRefreshing = vm.loading,
                        onRefresh = { vm.load() },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val list = vm.filtered()
                        if (list.isEmpty()) {
                            // Kaydırılabilir olması için boş durumda da liste kullanılır (aşağı çekip yenileme çalışsın).
                            LazyColumn(Modifier.fillMaxSize()) {
                                item {
                                    Box(Modifier.fillParentMaxSize()) {
                                        HataKutusu(
                                            if (vm.persons.isEmpty()) "Henüz personel yok. Eklemek için + düğmesine dokunun."
                                            else "Aramayla eşleşen personel yok.",
                                        )
                                    }
                                }
                            }
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(list, key = { it.id }) { p ->
                                    ListItem(
                                        leadingContent = { Avatar(vm.photoUrl(p), 48.dp) },
                                        headlineContent = {
                                            Text(p.adSoyad, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        },
                                        supportingContent = {
                                            if (p.telefon.isNotBlank()) Text(p.telefon, maxLines = 1)
                                        },
                                        trailingContent = {
                                            if (p.telefon.isNotBlank()) {
                                                IconButton(onClick = { ara(context, p.telefon) }) {
                                                    Icon(Icons.Default.Call, contentDescription = "Ara")
                                                }
                                            }
                                        },
                                        modifier = Modifier.clickable { onOpen(p.id) },
                                    )
                                    HorizontalDivider()
                                }
                                item { Box(Modifier.padding(bottom = 88.dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}
