package com.privapp.personel.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privapp.personel.data.ApiResult
import com.privapp.personel.data.ApiRule
import com.privapp.personel.data.FieldDef
import com.privapp.personel.data.KEY_TELEFON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Toplu çalıştırmanın anlık durumu. */
data class TopluDurum(
    val kural: ApiRule,
    val toplam: Int = 0,
    val islenen: Int = 0,
    val guncellenen: Int = 0,
    val atlanan: Int = 0,
    val hatali: Int = 0,
    val sonHata: String? = null,
    val bitti: Boolean = false,
)

class RulesViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph

    var rules by mutableStateOf<List<ApiRule>>(emptyList())
        private set
    var fields by mutableStateOf<List<FieldDef>>(FieldDef.SABITLER)
        private set
    var loading by mutableStateOf(true)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)

    /** Düzenlenmekte olan kural (null ise liste gösterilir). */
    var editing by mutableStateOf<ApiRule?>(null)
        private set
    var testValue by mutableStateOf("")
    var testing by mutableStateOf(false)
        private set
    var testResult by mutableStateOf<ApiResult?>(null)
        private set

    var toplu by mutableStateOf<TopluDurum?>(null)
        private set
    private var topluJob: Job? = null

    init {
        load()
    }

    fun load() {
        loading = true
        loadError = null
        viewModelScope.launch {
            try {
                fields = FieldDef.SABITLER + g.repo.loadFields()
                rules = g.repo.loadRules()
            } catch (e: Exception) {
                loadError = e.mesaj()
            } finally {
                loading = false
            }
        }
    }

    fun label(key: String): String = fields.firstOrNull { it.key == key }?.label ?: "?"

    fun startNew() {
        editing = ApiRule(id = UUID.randomUUID().toString(), kaynak = KEY_TELEFON, hedef = "")
        testResult = null
        testValue = ""
    }

    fun startEdit(rule: ApiRule) {
        editing = rule
        testResult = null
        testValue = ""
    }

    fun edit(change: (ApiRule) -> ApiRule) {
        editing = editing?.let(change)
    }

    fun cancelEdit() {
        editing = null
        testResult = null
    }

    fun saveEditing() {
        val r = editing ?: return
        val error = when {
            r.ad.isBlank() -> "Kural adı gerekli"
            !r.url.trim().startsWith("http://") && !r.url.trim().startsWith("https://") -> "Adres http:// veya https:// ile başlamalı"
            fields.none { it.key == r.kaynak } -> "Kaynak kutuyu seçin"
            fields.none { it.key == r.hedef } -> "Hedef kutuyu seçin"
            else -> null
        }
        if (error != null) {
            message = error
            return
        }
        val updated = if (rules.any { it.id == r.id }) rules.map { if (it.id == r.id) r else it } else rules + r
        persist(updated) { editing = null }
    }

    fun delete(rule: ApiRule) = persist(rules.filter { it.id != rule.id }) {}

    private fun persist(updated: List<ApiRule>, onDone: () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                g.repo.saveRules(updated)
                rules = updated
                onDone()
            } catch (e: Exception) {
                message = e.mesaj()
            } finally {
                busy = false
            }
        }
    }

    /** Düzenlenen kuralı kaydetmeden, girilen deneme değeri ile çalıştırır. */
    fun test() {
        val r = editing ?: return
        if (testing) return
        testing = true
        testResult = null
        viewModelScope.launch {
            val values = fields.associate { it.key to "" } + (r.kaynak to testValue)
            testResult = withContext(Dispatchers.IO) { g.api.run(r, values) }
            testing = false
        }
    }

    /** Kuralı tüm personele uygular. [overwrite] kapalıysa hedef kutusu dolu olanlar atlanır. */
    fun runForAll(rule: ApiRule, overwrite: Boolean) {
        if (toplu?.bitti == false) return
        toplu = TopluDurum(rule)
        topluJob = viewModelScope.launch {
            try {
                val persons = g.repo.listPersons()
                var d = TopluDurum(rule, toplam = persons.size)
                toplu = d
                for (p in persons) {
                    ensureActive()
                    val source = p.deger(rule.kaynak)
                    d = if (source.isBlank() || (!overwrite && p.deger(rule.hedef).isNotBlank())) {
                        d.copy(atlanan = d.atlanan + 1)
                    } else {
                        val r = withContext(Dispatchers.IO) { g.api.run(rule, p.tumDegerler()) }
                        if (r.ok) {
                            g.repo.updateValue(p.id, rule.hedef, r.value.orEmpty())
                            d.copy(guncellenen = d.guncellenen + 1)
                        } else {
                            d.copy(hatali = d.hatali + 1, sonHata = "${p.adSoyad}: ${r.error}")
                        }
                    }
                    d = d.copy(islenen = d.islenen + 1)
                    toplu = d
                }
                toplu = d.copy(bitti = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                toplu = toplu?.copy(bitti = true)
                throw e
            } catch (e: Exception) {
                toplu = toplu?.copy(bitti = true, sonHata = e.mesaj())
            }
        }
    }

    fun stopOrCloseToplu() {
        val t = toplu ?: return
        if (t.bitti) toplu = null else topluJob?.cancel()
    }
}

@Composable
fun RulesScreen(onBack: () -> Unit, vm: RulesViewModel = viewModel()) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }
    val editing = vm.editing
    if (editing != null) {
        BackHandler { vm.cancelEdit() }
        RuleEditor(vm, editing, snackbar)
    } else {
        RuleList(vm, onBack, snackbar)
    }
}

@Composable
private fun RuleList(vm: RulesViewModel, onBack: () -> Unit, snackbar: SnackbarHostState) {
    var deleting by remember { mutableStateOf<ApiRule?>(null) }
    var bulk by remember { mutableStateOf<ApiRule?>(null) }
    var overwrite by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { Baslik("API Kuralları", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!vm.loading && vm.loadError == null) {
                ExtendedFloatingActionButton(
                    onClick = { vm.startNew() },
                    icon = { Icon(Icons.Default.Add, contentDescription = "Kural ekle") },
                    text = { Text("Kural ekle") },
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
                        "Bir kural, seçtiğiniz kutudaki veriyi bir API adresine gönderir ve gelen yanıtı " +
                            "seçtiğiniz başka bir kutuya yazar. Kurallar personel formunda düğme olarak görünür.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                    HorizontalDivider()
                }
                items(vm.rules, key = { it.id }) { rule ->
                    ListItem(
                        headlineContent = { Text(rule.ad) },
                        supportingContent = {
                            Text(
                                "${vm.label(rule.kaynak)} → ${vm.label(rule.hedef)}" +
                                    if (rule.otomatik) " · otomatik" else ""
                            )
                        },
                        trailingContent = {
                            Row {
                                IconButton(onClick = { overwrite = false; bulk = rule }, enabled = !vm.busy) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Tüm personele uygula")
                                }
                                IconButton(onClick = { deleting = rule }, enabled = !vm.busy) {
                                    Icon(Icons.Default.Delete, contentDescription = "Sil")
                                }
                            }
                        },
                        modifier = Modifier.clickable { vm.startEdit(rule) },
                    )
                    HorizontalDivider()
                }
                item { Column(Modifier.padding(bottom = 96.dp)) {} }
            }
        }
    }

    deleting?.let { rule ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("\"${rule.ad}\" silinsin mi?") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    vm.delete(rule)
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Vazgeç") } },
        )
    }

    bulk?.let { rule ->
        AlertDialog(
            onDismissRequest = { bulk = null },
            title = { Text("Tüm personele uygula") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "\"${rule.ad}\" kuralı, \"${vm.label(rule.kaynak)}\" kutusu dolu olan her personel için " +
                            "çalıştırılacak ve yanıt \"${vm.label(rule.hedef)}\" kutusuna yazılacak."
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { overwrite = !overwrite },
                    ) {
                        Checkbox(checked = overwrite, onCheckedChange = { overwrite = it })
                        Text("Dolu olan hedef kutuların üzerine yaz")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    bulk = null
                    vm.runForAll(rule, overwrite)
                }) { Text("Başlat") }
            },
            dismissButton = { TextButton(onClick = { bulk = null }) { Text("Vazgeç") } },
        )
    }

    vm.toplu?.let { t ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(if (t.bitti) "Tamamlandı" else "Çalışıyor…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!t.bitti) {
                        if (t.toplam > 0) {
                            LinearProgressIndicator(
                                progress = { t.islenen.toFloat() / t.toplam },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        }
                    }
                    Text("${t.islenen} / ${t.toplam} personel işlendi")
                    Text("Güncellenen: ${t.guncellenen}   Atlanan: ${t.atlanan}   Hatalı: ${t.hatali}")
                    t.sonHata?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.stopOrCloseToplu() }) { Text(if (t.bitti) "Kapat" else "Durdur") }
            },
        )
    }
}

@Composable
private fun RuleEditor(vm: RulesViewModel, rule: ApiRule, snackbar: SnackbarHostState) {
    Scaffold(
        topBar = { Baslik(if (vm.rules.any { it.id == rule.id }) "Kuralı düzenle" else "Yeni kural", { vm.cancelEdit() }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = rule.ad,
                onValueChange = { v -> vm.edit { it.copy(ad = v) } },
                label = { Text("Kural adı") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Bolum("1. Hangi kutudaki veri kullanılacak?")
            Secim(
                label = "Kaynak kutu",
                options = vm.fields,
                selected = vm.fields.firstOrNull { it.key == rule.kaynak },
                text = { it.label },
                onSelect = { f -> vm.edit { it.copy(kaynak = f.key) } },
                supportingText = "Bu kutunun değeri adreste {deger} yazan yere konur",
            )

            Bolum("2. Hangi API çağrılacak?")
            Secim(
                label = "Metot",
                options = ApiRule.METOTLAR,
                selected = rule.metot,
                text = { it },
                onSelect = { m -> vm.edit { it.copy(metot = m) } },
            )
            OutlinedTextField(
                value = rule.url,
                onValueChange = { v -> vm.edit { it.copy(url = v) } },
                label = { Text("Adres (URL)") },
                supportingText = { Text("Örnek: https://api.ornek.com/sorgu?tel={deger}") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = rule.basliklar,
                onValueChange = { v -> vm.edit { it.copy(basliklar = v) } },
                label = { Text("Başlıklar (isteğe bağlı)") },
                supportingText = { Text("Her satıra bir başlık. Örnek: Authorization: Bearer ANAHTAR") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            if (rule.metot != "GET") {
                OutlinedTextField(
                    value = rule.govde,
                    onValueChange = { v -> vm.edit { it.copy(govde = v) } },
                    label = { Text("Gövde (isteğe bağlı)") },
                    supportingText = { Text("Örnek: {\"telefon\": \"{deger}\"}") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Kullanılabilir yer tutucular", style = MaterialTheme.typography.labelLarge)
                    SelectionContainer {
                        Column {
                            Text("{deger}  →  Kaynak kutunun değeri", style = MaterialTheme.typography.bodySmall)
                            vm.fields.forEach { f ->
                                Text("{${f.key}}  →  ${f.label}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }

            Bolum("3. Yanıt hangi kutuya yazılacak?")
            OutlinedTextField(
                value = rule.yanitYolu,
                onValueChange = { v -> vm.edit { it.copy(yanitYolu = v) } },
                label = { Text("Yanıttan alınacak alan (isteğe bağlı)") },
                supportingText = { Text("JSON yanıtı için örnek: data.ad veya sonuclar[0].deger. Boşsa yanıtın tamamı yazılır.") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Secim(
                label = "Hedef kutu",
                options = vm.fields,
                selected = vm.fields.firstOrNull { it.key == rule.hedef },
                text = { it.label },
                onSelect = { f -> vm.edit { it.copy(hedef = f.key) } },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Kaydederken otomatik çalıştır")
                    Text(
                        "Personel kaydedilirken hedef kutu boşsa kural kendiliğinden çalışır",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = rule.otomatik, onCheckedChange = { v -> vm.edit { it.copy(otomatik = v) } })
            }

            Bolum("Deneme")
            OutlinedTextField(
                value = vm.testValue,
                onValueChange = { vm.testValue = it },
                label = { Text("Deneme değeri (${vm.label(rule.kaynak)})") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedButton(onClick = { vm.test() }, enabled = !vm.testing, modifier = Modifier.fillMaxWidth()) {
                if (vm.testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Test et")
            }
            vm.testResult?.let { r -> TestSonucu(r) }

            Button(onClick = { vm.saveEditing() }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Kuralı kaydet")
            }
        }
    }
}

@Composable
private fun Bolum(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun TestSonucu(r: ApiResult) {
    Card(Modifier.fillMaxWidth()) {
        SelectionContainer {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (r.ok) {
                    Text("Kutuya yazılacak değer", style = MaterialTheme.typography.labelLarge)
                    Text(r.value.orEmpty().ifEmpty { "(boş)" }.take(500))
                } else {
                    Text("Hata: ${r.error}", color = MaterialTheme.colorScheme.error)
                }
                if (r.url.isNotEmpty()) {
                    Text("İstek: ${r.url}", style = MaterialTheme.typography.bodySmall)
                }
                if (r.status != 0) {
                    Text("Durum kodu: ${r.status}", style = MaterialTheme.typography.bodySmall)
                }
                if (r.body.isNotEmpty()) {
                    Text("Yanıt", style = MaterialTheme.typography.labelLarge)
                    Text(
                        r.body.take(2000),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }
    }
}
