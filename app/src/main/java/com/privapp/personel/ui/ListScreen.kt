package com.privapp.personel.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privapp.personel.data.Person
import com.privapp.personel.data.tarihGoster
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

    /** Açık sekme: false = çalışanlar, true = işten ayrılanlar. */
    var ayrilanlar by mutableStateOf(false)

    val aktifSayisi: Int get() = persons.count { it.aktif }
    val ayrilanSayisi: Int get() = persons.size - aktifSayisi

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

    /** Açık sekmedeki, aramayla eşleşen personel. */
    fun filtered(): List<Person> = eslesenler().filter { it.aktif != ayrilanlar }

    /** Aramayla eşleşip diğer sekmede kalan personel sayısı. */
    fun digerSekmedeEslesen(): Int = eslesenler().count { it.aktif == ayrilanlar }

    private fun eslesenler(): List<Person> {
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Personel", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        when {
                            !vm.loaded -> "Liste"
                            vm.persons.isEmpty() -> "Henüz kayıt yok"
                            vm.ayrilanSayisi == 0 -> "${vm.aktifSayisi} çalışan"
                            else -> "${vm.aktifSayisi} çalışan · ${vm.ayrilanSayisi} ayrılan"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                FilledTonalIconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Ayarlar")
                }
            }
        },
        floatingActionButton = {
            if (vm.sqlAyarli && vm.loaded) {
                ExtendedFloatingActionButton(
                    onClick = onAdd,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Default.Add, contentDescription = "Personel ekle") },
                    text = { Text("Personel ekle") },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            when {
                !vm.sqlAyarli -> HataKutusu(
                    "Personel listesi kendi SQL sunucunuzda tutulur. Başlamak için bağlantı bilgilerini girin.",
                    title = "Önce SQL bağlantısı",
                    icon = Simgeler.Veritabani,
                    actionLabel = "Ayarları aç",
                    onAction = onSettings,
                )

                vm.error != null && !vm.loaded -> HataKutusu(
                    vm.error!!,
                    title = "Listeye ulaşılamadı",
                    icon = Icons.Default.Warning,
                    onAction = { vm.load() },
                    secondaryLabel = "Ayarları aç",
                    onSecondary = onSettings,
                )

                !vm.loaded -> Yukleniyor()

                else -> {
                    if (vm.persons.isNotEmpty()) {
                        TextField(
                            value = vm.query,
                            onValueChange = { vm.query = it },
                            placeholder = { Text("İsim veya telefon ara") },
                            singleLine = true,
                            shape = CircleShape,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                            ),
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            trailingIcon = {
                                if (vm.query.isNotEmpty()) {
                                    IconButton(onClick = { vm.query = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Temizle")
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    }
                    if (vm.persons.isNotEmpty()) {
                        SingleChoiceSegmentedButtonRow(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            SegmentedButton(
                                selected = !vm.ayrilanlar,
                                onClick = { vm.ayrilanlar = false },
                                shape = SegmentedButtonDefaults.itemShape(0, 2),
                            ) { Text("Çalışanlar (${vm.aktifSayisi})", maxLines = 1) }
                            SegmentedButton(
                                selected = vm.ayrilanlar,
                                onClick = { vm.ayrilanlar = true },
                                shape = SegmentedButtonDefaults.itemShape(1, 2),
                            ) { Text("Ayrılanlar (${vm.ayrilanSayisi})", maxLines = 1) }
                        }
                    }
                    vm.error?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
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
                                        if (vm.persons.isEmpty()) {
                                            HataKutusu(
                                                "İlk kaydı eklemek için aşağıdaki \"Personel ekle\" düğmesine dokunun.",
                                                title = "Henüz personel yok",
                                                icon = Simgeler.Kisiler,
                                            )
                                        } else if (vm.query.isBlank()) {
                                            if (vm.ayrilanlar) {
                                                HataKutusu(
                                                    "Bir personeli buraya taşımak için kaydını açıp \"İşten çıkar\" düğmesine dokunun.",
                                                    title = "İşten ayrılan yok",
                                                    icon = Simgeler.Kisiler,
                                                )
                                            } else {
                                                HataKutusu(
                                                    "Tüm kayıtlar Ayrılanlar sekmesinde. Yeni kayıt için \"Personel ekle\" düğmesine dokunun.",
                                                    title = "Çalışan personel yok",
                                                    icon = Simgeler.Kisiler,
                                                )
                                            }
                                        } else {
                                            val diger = vm.digerSekmedeEslesen()
                                            HataKutusu(
                                                "\"${vm.query.trim()}\" ile eşleşen personel bu sekmede bulunamadı." +
                                                    if (diger > 0) {
                                                        " ${if (vm.ayrilanlar) "Çalışanlar" else "Ayrılanlar"} sekmesinde $diger eşleşme var."
                                                    } else {
                                                        ""
                                                    },
                                                title = "Sonuç yok",
                                                icon = Icons.Default.Search,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(list, key = { it.id }) { p ->
                                    Kart(Modifier.fillMaxWidth(), onClick = { onOpen(p.id) }) {
                                        Row(
                                            Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        ) {
                                            Avatar(vm.photoUrl(p), 52.dp, name = p.adSoyad)
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    p.adSoyad,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    p.telefon.ifBlank { "Telefon yok" },
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                                p.ayrilmaTarihi?.let {
                                                    Text(
                                                        "Ayrıldı: ${tarihGoster(it)}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.error,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                            if (p.telefon.isNotBlank()) {
                                                FilledTonalIconButton(onClick = { ara(context, p.telefon) }) {
                                                    Icon(Icons.Default.Call, contentDescription = "Ara")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
