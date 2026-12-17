package com.privapp.personel.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privapp.personel.App
import com.privapp.personel.data.DeviceCode
import com.privapp.personel.data.PollResult
import com.privapp.personel.data.SqlConfig
import com.privapp.personel.data.SqlType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------------------------------------------------------------- Ayarlar menüsü

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onSql: () -> Unit,
    onDrive: () -> Unit,
    onFields: () -> Unit,
    onRules: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as App
    // Alt ekranlardan dönünce durum satırları yenilensin.
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    val sql = remember(tick) { app.settings.sqlConfig()?.takeIf { it.tamam } }
    val driveBagli = remember(tick) { app.drive.connected }
    val driveHesap = remember(tick) { app.settings.hesap }
    val scheme = MaterialTheme.colorScheme

    Scaffold(containerColor = scheme.background, topBar = { Baslik("Ayarlar", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BolumBasligi("Bağlantılar")
            MenuSatiri(
                icon = Simgeler.Veritabani,
                container = scheme.primaryContainer,
                content = scheme.onPrimaryContainer,
                title = "SQL Bağlantısı",
                subtitle = sql?.let { "${it.type.etiket} · ${it.host}" } ?: "Sunucu bilgileri girilmedi",
                ok = sql != null,
                onClick = onSql,
            )
            MenuSatiri(
                icon = Simgeler.Bulut,
                container = scheme.tertiaryContainer,
                content = scheme.onTertiaryContainer,
                title = "Google Drive",
                subtitle = if (driveBagli) driveHesap.ifBlank { "Bağlı" } else "Fotoğraflar için bağlanın",
                ok = driveBagli,
                onClick = onDrive,
            )
            BolumBasligi("Yönetim", Modifier.padding(top = 12.dp))
            MenuSatiri(
                icon = Simgeler.Kutular,
                container = AvatarTonlari[3].first,
                content = AvatarTonlari[3].second,
                title = "Kutular",
                subtitle = "Forma ek kutu ekleyin, sıralayın veya kaldırın",
                onClick = onFields,
            )
            MenuSatiri(
                icon = Simgeler.Degisim,
                container = AvatarTonlari[2].first,
                content = AvatarTonlari[2].second,
                title = "API Kuralları",
                subtitle = "Bir kutudaki veriyle API çağırıp yanıtı başka kutuya yazın",
                onClick = onRules,
            )
        }
    }
}

@Composable
private fun MenuSatiri(
    icon: ImageVector,
    container: Color,
    content: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    ok: Boolean? = null,
) {
    Kart(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SimgeRozeti(icon, container = container, content = content)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (ok != null) {
                        Box(
                            Modifier.size(8.dp).clip(CircleShape).background(
                                if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline
                            )
                        )
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Başarı ya da hata iletisi şeridi. */
@Composable
fun DurumSeridi(text: String, ok: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = if (ok) scheme.tertiaryContainer else scheme.errorContainer,
        contentColor = if (ok) scheme.onTertiaryContainer else scheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(if (ok) Icons.Default.CheckCircle else Icons.Default.Warning, contentDescription = null)
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Not(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

// ---------------------------------------------------------------- SQL

class SqlSettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph
    private val initial = g.settings.sqlConfig() ?: SqlConfig()

    var type by mutableStateOf(initial.type)
        private set
    var host by mutableStateOf(initial.host)
    var port by mutableStateOf(initial.port.toString())
    var database by mutableStateOf(initial.database)
    var user by mutableStateOf(initial.user)
    var password by mutableStateOf(initial.password)
    var ssl by mutableStateOf(initial.ssl)
    var busy by mutableStateOf(false)
        private set
    var result by mutableStateOf<String?>(null)
        private set
    var resultOk by mutableStateOf(false)
        private set

    fun changeType(t: SqlType) {
        // Port elle değiştirilmediyse yeni türün varsayılan portuna geç.
        if (port.isBlank() || port == type.varsayilanPort.toString()) port = t.varsayilanPort.toString()
        type = t
    }

    /** Bilgileri kaydeder, bağlanmayı dener ve tabloları hazırlar. */
    fun saveAndTest() {
        if (busy) return
        val p = port.trim().toIntOrNull()
        if (host.isBlank() || database.isBlank() || p == null || p !in 1..65535) {
            resultOk = false
            result = "Sunucu adresi, port ve veritabanı adı gerekli"
            return
        }
        busy = true
        result = null
        viewModelScope.launch {
            try {
                g.settings.saveSqlConfig(SqlConfig(type, host.trim(), p, database.trim(), user.trim(), password, ssl))
                g.db.close()
                g.repo.ensureSchema()
                resultOk = true
                result = "Kaydedildi. Bağlantı başarılı, tablolar hazır."
            } catch (e: Throwable) {
                resultOk = false
                result = "Kaydedildi fakat bağlanılamadı:\n${e.mesaj()}"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun SqlSettingsScreen(onBack: () -> Unit, vm: SqlSettingsViewModel = viewModel()) {
    val scroll = rememberScrollState()
    // Sonuç iletisi düğmenin altında çıkar; görünür olması için sona kaydır.
    LaunchedEffect(vm.result) {
        if (vm.result != null) {
            delay(150)
            scroll.animateScrollTo(scroll.maxValue)
        }
    }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, topBar = { Baslik("SQL Bağlantısı", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BolumBasligi("Sunucu")
            Kart(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Secim("Sunucu türü", SqlType.entries, vm.type, { it.etiket }, { vm.changeType(it) })
                    OutlinedTextField(
                        value = vm.host,
                        onValueChange = { vm.host = it },
                        label = { Text("Sunucu adresi") },
                        supportingText = {
                            Text(
                                if (vm.type == SqlType.MSSQL) "IP veya alan adı. Adlandırılmış örnek için: SUNUCU\\ORNEK"
                                else "IP veya alan adı"
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = vm.port,
                        onValueChange = { v -> vm.port = v.filter { it.isDigit() }.take(5) },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            BolumBasligi("Veritabanı", Modifier.padding(top = 8.dp))
            Kart(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = vm.database,
                        onValueChange = { vm.database = it },
                        label = { Text("Veritabanı adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = vm.user,
                        onValueChange = { vm.user = it },
                        label = { Text("Kullanıcı adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = vm.password,
                        onValueChange = { vm.password = it },
                        label = { Text("Parola") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Şifreli bağlantı (SSL/TLS)", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Sunucunuz destekliyorsa açın",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = vm.ssl, onCheckedChange = { vm.ssl = it })
                    }
                }
            }

            AnaDugme(
                "Kaydet ve bağlantıyı test et",
                onClick = { vm.saveAndTest() },
                loading = vm.busy,
                loadingText = "Bağlanılıyor…",
                modifier = Modifier.padding(top = 4.dp),
            )
            vm.result?.let { DurumSeridi(it, vm.resultOk) }
            Not(
                "Uygulama doğrudan SQL sunucunuza bağlanır; arada başka sunucu yoktur. Gerekli tablolar " +
                    "(personel, personel_ayar) ilk bağlantıda kendiliğinden oluşturulur. Sunucunun bu cihazdan " +
                    "erişilebilir olması (uzak bağlantı izni, güvenlik duvarı) gerekir."
            )
        }
    }
}

// ---------------------------------------------------------------- Google Drive

class DriveViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app.graph

    var clientId by mutableStateOf(g.settings.clientId)
    var clientSecret by mutableStateOf(g.settings.clientSecret)
    var connected by mutableStateOf(g.drive.connected)
        private set
    var hesap by mutableStateOf(g.settings.hesap)
        private set
    var code by mutableStateOf<DeviceCode?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var messageOk by mutableStateOf(true)
        private set
    private var pollJob: Job? = null

    init {
        // Kod alındıktan sonra uygulama kapandıysa bekleyen işlemi sürdür.
        g.settings.pendingDeviceCode?.takeIf { it.expiresAt > System.currentTimeMillis() && !connected }?.let {
            code = it
            startPolling(it)
        }
    }

    fun connect() {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                g.settings.clientId = clientId
                g.settings.clientSecret = clientSecret
                val c = withContext(Dispatchers.IO) { g.drive.startDeviceFlow() }
                g.settings.pendingDeviceCode = c
                code = c
                startPolling(c)
            } catch (e: Exception) {
                message = e.mesaj()
                messageOk = false
            } finally {
                busy = false
            }
        }
    }

    private fun startPolling(c: DeviceCode) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            var wait = c.interval * 1000L
            while (true) {
                delay(wait)
                val r = try {
                    withContext(Dispatchers.IO) { g.drive.pollOnce(c) }
                } catch (e: Exception) {
                    // Geçici ağ hatası: süre dolana kadar denemeyi sürdür.
                    if (System.currentTimeMillis() >= c.expiresAt) PollResult.Failed(e.mesaj()) else PollResult.Pending
                }
                when (r) {
                    PollResult.Pending -> {}
                    PollResult.SlowDown -> wait += 5000
                    PollResult.Success -> {
                        g.settings.pendingDeviceCode = null
                        code = null
                        connected = true
                        hesap = runCatching { withContext(Dispatchers.IO) { g.drive.account() } }.getOrDefault("")
                        message = "Google Drive bağlandı"
                        messageOk = true
                        return@launch
                    }
                    is PollResult.Failed -> {
                        g.settings.pendingDeviceCode = null
                        code = null
                        message = r.message
                        messageOk = false
                        return@launch
                    }
                }
            }
        }
    }

    fun cancel() {
        pollJob?.cancel()
        g.settings.pendingDeviceCode = null
        code = null
    }

    fun disconnect() {
        cancel()
        g.drive.disconnect()
        connected = false
        hesap = ""
        message = "Bağlantı kesildi"
        messageOk = true
    }

    fun test() {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                hesap = withContext(Dispatchers.IO) { g.drive.account() }
                message = "Bağlantı çalışıyor"
                messageOk = true
            } catch (e: Exception) {
                connected = g.drive.connected
                message = e.mesaj()
                messageOk = false
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun DriveSettingsScreen(onBack: () -> Unit, vm: DriveViewModel = viewModel()) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scroll = rememberScrollState()
    // Kod geldiğinde ya da durum değiştiğinde ilgili kart en üstte görünsün.
    LaunchedEffect(vm.code, vm.connected, vm.message) {
        delay(150)
        scroll.animateScrollTo(0)
    }
    Scaffold(containerColor = scheme.background, topBar = { Baslik("Google Drive", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val code = vm.code

            // Durum
            Kart(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SimgeRozeti(
                        Simgeler.Bulut,
                        container = if (vm.connected) scheme.tertiaryContainer else scheme.surfaceContainerHigh,
                        content = if (vm.connected) scheme.onTertiaryContainer else scheme.onSurfaceVariant,
                        size = 52.dp,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(if (vm.connected) "Bağlı" else "Bağlı değil", style = MaterialTheme.typography.titleMedium)
                        Text(
                            when {
                                vm.connected && vm.hesap.isNotBlank() -> vm.hesap
                                vm.connected -> "Fotoğraflar Drive'a yüklenir"
                                else -> "Fotoğraf yüklemek için bağlanın"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (vm.connected) {
                    Text(
                        "Fotoğraflar bu hesabın Drive'ında \"Personel Fotograflari\" klasörüne yüklenir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Row(
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(onClick = { vm.test() }, enabled = !vm.busy) { Text("Test et") }
                        TextButton(onClick = { vm.disconnect() }, enabled = !vm.busy) {
                            Text("Bağlantıyı kes", color = scheme.error)
                        }
                    }
                }
            }

            vm.message?.let { DurumSeridi(it, ok = vm.messageOk) }

            // Bağlanma kodu
            if (!vm.connected && code != null) {
                Kart(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Bu kodu Google'da girin", style = MaterialTheme.typography.titleMedium)
                        Surface(color = scheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                            SelectionContainer {
                                Text(
                                    code.userCode,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 28.sp,
                                    letterSpacing = 2.sp,
                                    color = scheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                                )
                            }
                        }
                        Text(
                            "Düğme kodu kopyalar ve ${code.verificationUrl} adresini açar. Kodu yapıştırıp " +
                                "hesabınızı seçin ve izin verin, sonra uygulamaya dönün.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        AnaDugme("Kodu kopyala ve Google'ı aç", onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Kod", code.userCode))
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUrl))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        })
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Onay bekleniyor…", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { vm.cancel() }) { Text("Vazgeç") }
                        }
                    }
                }
            }

            // İstemci bilgileri
            if (!vm.connected) {
                BolumBasligi("Google istemci bilgileri", Modifier.padding(top = 8.dp))
                Kart(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = vm.clientId,
                            onValueChange = { vm.clientId = it },
                            label = { Text("İstemci kimliği (Client ID)") },
                            singleLine = true,
                            enabled = code == null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = vm.clientSecret,
                            onValueChange = { vm.clientSecret = it },
                            label = { Text("Gizli anahtar (Client secret)") },
                            singleLine = true,
                            enabled = code == null,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (code == null) {
                    AnaDugme(
                        "Google hesabına bağlan",
                        onClick = { vm.connect() },
                        loading = vm.busy,
                        loadingText = "Kod alınıyor…",
                    )
                }
            }

            if (!vm.connected) {
                BolumBasligi("Kurulum (bir kez yapılır)", Modifier.padding(top = 8.dp))
                Kart(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Adim(1, "console.cloud.google.com adresinde bir proje oluşturun.")
                        Adim(2, "\"API'ler ve Hizmetler > Kitaplık\" bölümünden Google Drive API'yi etkinleştirin.")
                        Adim(
                            3,
                            "\"OAuth izin ekranı\"nı doldurun (kullanıcı türü: Harici) ve yayın durumunu " +
                                "\"Üretimde\" yapın. Test durumunda bırakırsanız bağlantı 7 günde bir kopar.",
                        )
                        Adim(
                            4,
                            "\"Kimlik bilgileri > Kimlik bilgisi oluştur > OAuth istemci kimliği\" adımında " +
                                "uygulama türü olarak \"TV'ler ve sınırlı girişli cihazlar\" seçin.",
                        )
                        Adim(5, "Oluşan istemci kimliğini ve gizli anahtarı yukarıya yazıp \"Google hesabına bağlan\" düğmesine dokunun.")
                    }
                }
                Not(
                    "Uygulama yalnızca kendi yüklediği dosyalara erişir (drive.file izni). Fotoğrafları birden " +
                        "çok cihazda görmek için tüm cihazlarda aynı istemci bilgileri ve aynı Google hesabı ile bağlanın."
                )
            }
        }
    }
}

@Composable
private fun Adim(no: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(
            Modifier.size(26.dp).clip(RoundedCornerShape(9.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                no.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
