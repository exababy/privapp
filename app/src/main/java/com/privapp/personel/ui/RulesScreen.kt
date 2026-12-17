package com.privapp.personel.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privapp.personel.data.ApiResult
import com.privapp.personel.data.ApiRule
import com.privapp.personel.data.ApiRunner
import com.privapp.personel.data.FieldDef
import com.privapp.personel.data.KEY_TELEFON
import com.privapp.personel.data.RuleTarget
import com.privapp.personel.data.YanitAlani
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

    /** Kuralın yazdığı kutuların adları, virgülle. */
    fun hedefAdlari(rule: ApiRule): String = rule.hedefKutulari.joinToString(", ") { label(it) }

    fun startNew() {
        editing = ApiRule(id = UUID.randomUUID().toString(), kaynak = KEY_TELEFON)
        testResult = null
        testValue = ""
    }

    fun startEdit(rule: ApiRule) {
        editing = rule
        testResult = null
        testValue = ""
    }

    fun edit(change: (ApiRule) -> ApiRule) {
        val r = editing?.let(change) ?: return
        editing = r
        // Son deneme yanıtı duruyorsa yazılacak değerleri yeni hedeflere göre güncelle
        testResult = testResult?.let { t ->
            if (t.status !in 200..299) return@let t
            try {
                t.copy(ok = true, values = ApiRunner.hedefDegerleri(r, t.body), error = null)
            } catch (e: Exception) {
                t.copy(ok = false, values = emptyMap(), error = e.message ?: "Yanıt okunamadı")
            }
        }
    }

    /**
     * Deneme yanıtından seçilen [yol] alanını [hedef] kutusuna yazacak şekilde kuralı günceller.
     * [yanina] açıksa kutuya zaten yazılan alanların yanına, aynı satıra eklenir; değilse yerine geçer.
     */
    fun alanSec(yol: String, hedef: String, yanina: Boolean = false) = edit { r ->
        val list = r.hedefler.toMutableList()
        val mevcut = list.indexOfFirst { it.hedef == hedef }
        val bos = list.indexOfFirst { it.hedef.isBlank() && it.yol.isBlank() }
        when {
            mevcut >= 0 -> list[mevcut] =
                if (yanina && list[mevcut].yol.isNotBlank()) list[mevcut].yaninaEkle(yol) else RuleTarget(yol, hedef)
            bos >= 0 -> list[bos] = RuleTarget(yol, hedef)
            else -> list.add(RuleTarget(yol, hedef))
        }
        r.copy(hedefler = list)
    }

    /** [yol] alanını yazan hedefleri kuraldan çıkarır. */
    fun alanKaldir(yol: String) = edit { r ->
        r.copy(hedefler = r.hedefler.mapNotNull { it.cikar(yol) }.ifEmpty { listOf(RuleTarget()) })
    }

    fun cancelEdit() {
        editing = null
        testResult = null
    }

    fun saveEditing() {
        // Hiç doldurulmamış hedef satırları kaydedilmez
        val r = (editing ?: return).let { e ->
            e.copy(hedefler = e.hedefler.filterNot { it.hedef.isBlank() && it.yol.isBlank() }.ifEmpty { listOf(RuleTarget()) })
        }
        val error = when {
            r.ad.isBlank() -> "Kural adı gerekli"
            !r.url.trim().startsWith("http://") && !r.url.trim().startsWith("https://") -> "Adres http:// veya https:// ile başlamalı"
            fields.none { it.key == r.kaynak } -> "Kaynak kutuyu seçin"
            r.hedefler.isEmpty() || r.hedefKutulari.any { h -> fields.none { it.key == h } } -> "Hedef kutuyu seçin"
            r.hedefKutulari.distinct().size != r.hedefler.size -> "Aynı hedef kutu iki kez seçilemez"
            else -> null
        }
        if (error != null) {
            message = error
            return
        }
        val temiz = r.copy(hedefler = r.hedefler.map { it.copy(yol = it.yol.trim()) })
        val updated = if (rules.any { it.id == r.id }) rules.map { if (it.id == r.id) temiz else it } else rules + temiz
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

    /**
     * Kuralı tüm personele uygular. [overwrite] kapalıysa yalnızca boş hedef kutuları doldurulur;
     * tüm hedef kutuları dolu olan personel atlanır.
     */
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
                    val yazilacak = rule.hedefKutulari.filter { overwrite || p.deger(it).isBlank() }
                    d = if (source.isBlank() || yazilacak.isEmpty()) {
                        d.copy(atlanan = d.atlanan + 1)
                    } else {
                        val r = withContext(Dispatchers.IO) { g.api.run(rule, p.tumDegerler()) }
                        if (r.ok) {
                            for (k in yazilacak) g.repo.updateValue(p.id, k, r.values[k].orEmpty())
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
    val scheme = MaterialTheme.colorScheme

    Scaffold(
        containerColor = scheme.background,
        topBar = { Baslik("API Kuralları", onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!vm.loading && vm.loadError == null) {
                ExtendedFloatingActionButton(
                    onClick = { vm.startNew() },
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary,
                    icon = { Icon(Icons.Default.Add, contentDescription = "Kural ekle") },
                    text = { Text("Kural ekle") },
                )
            }
        },
    ) { padding ->
        when {
            vm.loading -> Yukleniyor(Modifier.padding(padding))
            vm.loadError != null -> HataKutusu(
                vm.loadError!!,
                Modifier.padding(padding),
                title = "Kurallar okunamadı",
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
                        // Kuralın ne yaptığını gösteren küçük şema
                        Surface(color = scheme.primaryContainer, shape = MaterialTheme.shapes.large) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    AkisKutusu("Kaynak kutu", Modifier.weight(1f))
                                    Ok()
                                    AkisKutusu("API", Modifier.weight(0.7f))
                                    Ok()
                                    AkisKutusu("Hedef kutu", Modifier.weight(1f))
                                }
                                Text(
                                    "Kural, seçtiğiniz kutudaki veriyi bir API adresine gönderir ve gelen yanıtı " +
                                        "seçtiğiniz bir ya da birden fazla kutuya yazar.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onPrimaryContainer,
                                )
                            }
                        }
                        if (vm.rules.isEmpty()) {
                            Kart(Modifier.fillMaxWidth()) {
                                Text(
                                    "Henüz kural yok. \"Kural ekle\" ile ilk kuralınızı oluşturun.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        } else {
                            BolumBasligi("Kurallar", Modifier.padding(top = 8.dp))
                        }
                    }
                }
                items(vm.rules, key = { it.id }) { rule ->
                    Kart(Modifier.fillMaxWidth(), onClick = { vm.startEdit(rule) }) {
                        Row(
                            Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SimgeRozeti(
                                Simgeler.Degisim,
                                container = scheme.tertiaryContainer,
                                content = scheme.onTertiaryContainer,
                                size = 40.dp,
                            )
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(rule.ad, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${vm.label(rule.kaynak)} → ${vm.hedefAdlari(rule)}" +
                                        if (rule.otomatik) " · otomatik" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { overwrite = false; bulk = rule }, enabled = !vm.busy) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Tüm personele uygula", tint = scheme.primary)
                            }
                            IconButton(onClick = { deleting = rule }, enabled = !vm.busy) {
                                Icon(Icons.Default.Delete, contentDescription = "Sil", tint = scheme.error)
                            }
                        }
                    }
                }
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
                }) { Text("Sil", color = scheme.error) }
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
                            "çalıştırılacak ve yanıt şu kutulara yazılacak: ${vm.hedefAdlari(rule)}."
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
                        Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall)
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
private fun AkisKutusu(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.small,
        modifier = modifier,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun Ok() {
    Icon(
        Icons.AutoMirrored.Filled.ArrowForward,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(16.dp),
    )
}

@Composable
private fun RuleEditor(vm: RulesViewModel, rule: ApiRule, snackbar: SnackbarHostState) {
    val scheme = MaterialTheme.colorScheme
    Scaffold(
        containerColor = scheme.background,
        topBar = { Baslik(if (vm.rules.any { it.id == rule.id }) "Kuralı düzenle" else "Yeni kural", { vm.cancelEdit() }) },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Surface(color = scheme.background) {
                AnaDugme(
                    "Kuralı kaydet",
                    onClick = { vm.saveEditing() },
                    loading = vm.busy,
                    loadingText = "Kaydediliyor…",
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Kart(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = rule.ad,
                    onValueChange = { v -> vm.edit { it.copy(ad = v) } },
                    label = { Text("Kural adı") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                )
            }

            Adim(1, "Hangi kutudaki veri kullanılacak?") {
                Secim(
                    label = "Kaynak kutu",
                    options = vm.fields,
                    selected = vm.fields.firstOrNull { it.key == rule.kaynak },
                    text = { it.label },
                    onSelect = { f -> vm.edit { it.copy(kaynak = f.key) } },
                    supportingText = "Bu kutunun değeri adreste {deger} yazan yere konur",
                )
            }

            Adim(2, "Hangi API çağrılacak?") {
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
                Surface(color = scheme.surfaceContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Kullanılabilir yer tutucular", style = MaterialTheme.typography.labelLarge)
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                YerTutucu("{deger}", "Kaynak kutunun değeri")
                                vm.fields.forEach { f -> YerTutucu("{${f.key}}", f.label) }
                            }
                        }
                    }
                }
            }

            Adim(3, "Yanıt hangi kutulara yazılacak?") {
                rule.hedefler.forEachIndexed { i, h ->
                    HedefSatiri(
                        no = i + 1,
                        hedef = h,
                        fields = vm.fields,
                        silinebilir = rule.hedefler.size > 1,
                        onChange = { yeni ->
                            vm.edit { r -> r.copy(hedefler = r.hedefler.toMutableList().also { it[i] = yeni }) }
                        },
                        onDelete = {
                            vm.edit { r -> r.copy(hedefler = r.hedefler.filterIndexed { j, _ -> j != i }) }
                        },
                    )
                }
                OutlinedButton(
                    onClick = { vm.edit { it.copy(hedefler = it.hedefler + RuleTarget()) } },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Kutu ekle", Modifier.padding(start = 8.dp))
                }
                Text(
                    "Tek istekle yanıtın farklı alanlarını farklı kutulara yazabilirsiniz. " +
                        "JSON yanıtı için alan örnekleri: data.ad, data[0].ad, sonuclar[0].deger. " +
                        "Yalnızca data yazarsanız içindeki tüm alanlar alt alta \"AD = değer\" olarak yazılır. " +
                        "Birkaç alanı aynı satırda birleştirmek için: {data.ADI} / {data.SOYADI}. " +
                        "Alan boş bırakılırsa yanıtın tamamı yazılır.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("Kaydederken otomatik çalıştır", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Personel kaydedilirken boş hedef kutusu varsa kural kendiliğinden çalışır; dolu kutulara dokunmaz",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = rule.otomatik, onCheckedChange = { v -> vm.edit { it.copy(otomatik = v) } })
                }
            }

            BolumBasligi("Deneme", Modifier.padding(top = 8.dp))
            Kart(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = vm.testValue,
                        onValueChange = { vm.testValue = it },
                        label = { Text("Deneme değeri (${vm.label(rule.kaynak)})") },
                        supportingText = { Text("Test ettikten sonra yanıttaki alanlara dokunarak yazılacağı kutuyu seçebilirsiniz") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FilledTonalButton(onClick = { vm.test() }, enabled = !vm.testing, modifier = Modifier.fillMaxWidth()) {
                        if (vm.testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Test et")
                    }
                    vm.testResult?.let { r -> TestSonucu(r, rule, vm) }
                }
            }
        }
    }
}

/** Yanıttan alınacak alan ile yazılacağı kutuyu seçtiren satır. */
@Composable
private fun HedefSatiri(
    no: Int,
    hedef: RuleTarget,
    fields: List<FieldDef>,
    silinebilir: Boolean,
    onChange: (RuleTarget) -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(color = scheme.surfaceContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$no. kutu", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                // Silme düğmesi yokken de satır yüksekliği aynı kalsın
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    if (silinebilir) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, contentDescription = "$no. kutuyu kaldır", tint = scheme.error)
                        }
                    }
                }
            }
            OutlinedTextField(
                value = hedef.yol,
                onValueChange = { onChange(hedef.copy(yol = it)) },
                label = { Text("Yanıttan alınacak alan (isteğe bağlı)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            Secim(
                label = "Hedef kutu",
                options = fields,
                selected = fields.firstOrNull { it.key == hedef.hedef },
                text = { it.label },
                onSelect = { onChange(hedef.copy(hedef = it.key)) },
            )
        }
    }
}

/** Numaralı adım kartı. */
@Composable
private fun Adim(no: Int, title: String, content: @Composable ColumnScope.() -> Unit) {
    Kart(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(no.toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun YerTutucu(code: String, label: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(code, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TestSonucu(r: ApiResult, rule: ApiRule, vm: RulesViewModel) {
    val scheme = MaterialTheme.colorScheme
    val alanlar = remember(r.body) { ApiRunner.alanlar(r.body) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectionContainer {
            if (!r.ok) {
                DurumSeridi("Hata: ${r.error}", ok = false)
            } else if (r.values.isEmpty()) {
                DurumSeridi(
                    if (alanlar.isEmpty()) "Yanıt geldi. 3. adımda yazılacağı kutuyu seçin."
                    else "Yanıt geldi. Aşağıdaki alanlardan birine dokunup yazılacağı kutuyu seçin.",
                    ok = true,
                )
            } else {
                Surface(color = scheme.tertiaryContainer, contentColor = scheme.onTertiaryContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        r.values.forEach { (k, v) ->
                            Column {
                                Text(
                                    if (k.isBlank()) "Kutu seçilmedi" else "\"${vm.label(k)}\" kutusuna yazılacak",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                                Text(v.ifEmpty { "(boş)" }.take(500), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
            }
        }
        if (alanlar.isNotEmpty()) YanitAlanlari(alanlar, r.body, rule, vm)
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (r.url.isNotEmpty()) {
                    Text("İstek: ${r.url}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                if (r.status != 0) {
                    Text("Durum kodu: ${r.status}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                if (r.body.isNotEmpty()) {
                    Surface(color = scheme.surfaceContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            r.body.take(2000),
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

/** Deneme yanıtındaki alanlar; birine dokununca yazılacağı kutu seçilir. */
@Composable
private fun YanitAlanlari(alanlar: List<YanitAlani>, body: String, rule: ApiRule, vm: RulesViewModel) {
    val scheme = MaterialTheme.colorScheme
    var secilen by remember { mutableStateOf<String?>(null) }
    // Seçilen kutu doluysa "yanına ekle / yerine yaz" sorusu için tutulur
    var doluKutu by remember { mutableStateOf<FieldDef?>(null) }
    fun bagliKutular(yol: String): List<String> = rule.hedefler.filter { yol in it.yollar() && it.hedef.isNotBlank() }.map { it.hedef }
    fun kapat() {
        secilen = null
        doluKutu = null
    }
    fun onizle(sablon: String): String = runCatching { ApiRunner.extract(body, sablon) }.getOrDefault("").ifEmpty { "(boş)" }.take(300)

    Text("Yanıttaki alanlar", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 4.dp))
    Text(
        "Bir alana dokunun, hangi kutuya yazılacağını seçin. Dolu bir kutuyu seçerseniz yanına " +
            "(aynı satıra) ekleyebilirsiniz. \"Tüm alanlar\" yazan satır, içindeki her şeyi tek kutuya " +
            "alt alta \"AD = değer\" olarak yazar.",
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
    )
    Surface(color = scheme.surfaceContainer, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column {
            alanlar.forEachIndexed { i, alan ->
                val yol = alan.yol
                val deger = alan.deger
                if (i > 0) HorizontalDivider(color = scheme.outlineVariant)
                val bagli = bagliKutular(yol)
                Row(
                    Modifier.fillMaxWidth().clickable { secilen = yol }.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (alan.grup) "$yol  ·  Tüm alanlar" else yol,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = scheme.primary,
                        )
                        Text(
                            deger.ifEmpty { "(boş)" }.take(400),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = if (alan.grup) 6 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (bagli.isNotEmpty()) {
                            Text(
                                "→ " + bagli.joinToString(", ") { vm.label(it) },
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.tertiary,
                            )
                        }
                    }
                    Icon(
                        if (bagli.isEmpty()) Icons.Default.Add else Icons.Default.Check,
                        contentDescription = if (bagli.isEmpty()) "Kutuya yaz" else "Kutuyu değiştir",
                        tint = if (bagli.isEmpty()) scheme.onSurfaceVariant else scheme.tertiary,
                    )
                }
            }
        }
    }

    val kutu = doluKutu
    val yol = secilen
    if (yol != null && kutu != null) {
        // İkinci adım: kutuda zaten başka alan var
        val mevcut = rule.hedefler.firstOrNull { it.hedef == kutu.key }
        if (mevcut == null) {
            kapat()
        } else {
            AlertDialog(
                onDismissRequest = { kapat() },
                title = { Text("\"${kutu.label}\" kutusu dolu") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Bu kutuya şu an yazılan: ${onizle(mevcut.yol)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        SecenekSatiri("Yanına ekle", onizle(mevcut.yaninaEkle(yol).yol)) {
                            vm.alanSec(yol, kutu.key, yanina = true)
                            kapat()
                        }
                        SecenekSatiri("Yerine yaz", onizle(yol)) {
                            vm.alanSec(yol, kutu.key)
                            kapat()
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { kapat() }) { Text("Vazgeç") } },
            )
        }
    } else if (yol != null) {
        val bagli = bagliKutular(yol)
        AlertDialog(
            onDismissRequest = { kapat() },
            title = { Text("Hangi kutuya yazılsın?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        yol,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = scheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    vm.fields.forEach { f ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable {
                                    val mevcut = rule.hedefler.firstOrNull { it.hedef == f.key }
                                    when {
                                        // Bu alan zaten bu kutuya yazılıyor
                                        mevcut != null && yol in mevcut.yollar() -> kapat()
                                        mevcut == null || mevcut.yol.isBlank() -> {
                                            vm.alanSec(yol, f.key)
                                            kapat()
                                        }
                                        else -> doluKutu = f
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(f.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            if (f.key in bagli) Icon(Icons.Default.Check, contentDescription = "Seçili", tint = scheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { kapat() }) { Text("Vazgeç") } },
            dismissButton = if (bagli.isEmpty()) null else {
                {
                    TextButton(onClick = {
                        vm.alanKaldir(yol)
                        kapat()
                    }) { Text("Bu alanı yazma", color = scheme.error) }
                }
            },
        )
    }
}

/** Başlığı ve altında sonucun önizlemesi olan, dokunulabilir seçenek. */
@Composable
private fun SecenekSatiri(title: String, preview: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = scheme.primary)
            Text(preview, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}
