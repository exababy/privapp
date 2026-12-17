package com.privapp.personel.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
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
    Scaffold(topBar = { Baslik("Ayarlar", onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            MenuSatiri("SQL Bağlantısı", "Sunucu adresi, veritabanı, kullanıcı ve parola", onSql)
            MenuSatiri("Google Drive", "Fotoğrafların saklanacağı Drive hesabı", onDrive)
            MenuSatiri("Kutular", "Personel formuna ek kutu ekleyin veya kaldırın", onFields)
            MenuSatiri("API Kuralları", "Bir kutudaki veriyle API çağırıp yanıtı başka kutuya yazın", onRules)
        }
    }
}

@Composable
private fun MenuSatiri(title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider()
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
    Scaffold(topBar = { Baslik("SQL Bağlantısı", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Secim("Sunucu türü", SqlType.entries, vm.type, { it.etiket }, { vm.changeType(it) })
            OutlinedTextField(
                value = vm.host,
                onValueChange = { vm.host = it },
                label = { Text("Sunucu adresi") },
                supportingText = {
                    Text(if (vm.type == SqlType.MSSQL) "IP veya alan adı. Adlandırılmış örnek için: SUNUCU\\ORNEK" else "IP veya alan adı")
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
                    Text("Şifreli bağlantı (SSL/TLS)")
                    Text(
                        "Sunucunuz destekliyorsa açın",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = vm.ssl, onCheckedChange = { vm.ssl = it })
            }
            Button(onClick = { vm.saveAndTest() }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                if (vm.busy) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Kaydet ve bağlantıyı test et")
                }
            }
            vm.result?.let {
                Text(it, color = if (vm.resultOk) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error)
            }
            Text(
                "Uygulama doğrudan SQL sunucunuza bağlanır; arada başka sunucu yoktur. Gerekli tablolar " +
                    "(personel, personel_ayar) ilk bağlantıda kendiliğinden oluşturulur. Sunucunun bu cihazdan " +
                    "erişilebilir olması (uzak bağlantı izni, güvenlik duvarı) gerekir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                        return@launch
                    }
                    is PollResult.Failed -> {
                        g.settings.pendingDeviceCode = null
                        code = null
                        message = r.message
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
    }

    fun test() {
        if (busy) return
        busy = true
        message = null
        viewModelScope.launch {
            try {
                hesap = withContext(Dispatchers.IO) { g.drive.account() }
                message = "Bağlantı çalışıyor"
            } catch (e: Exception) {
                connected = g.drive.connected
                message = e.mesaj()
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun DriveSettingsScreen(onBack: () -> Unit, vm: DriveViewModel = viewModel()) {
    val context = LocalContext.current
    Scaffold(topBar = { Baslik("Google Drive", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val code = vm.code
            when {
                vm.connected -> {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Bağlı", style = MaterialTheme.typography.titleMedium)
                            if (vm.hesap.isNotBlank()) Text(vm.hesap)
                            Text(
                                "Fotoğraflar bu hesabın Drive'ında \"Personel Fotograflari\" klasörüne yüklenir.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { vm.test() }, enabled = !vm.busy) { Text("Test et") }
                                TextButton(onClick = { vm.disconnect() }, enabled = !vm.busy) { Text("Bağlantıyı kes") }
                            }
                        }
                    }
                }

                code != null -> {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Bu kodu Google'da girin", style = MaterialTheme.typography.titleMedium)
                            SelectionContainer {
                                Text(
                                    code.userCode,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            Text(
                                "Aşağıdaki düğme kodu kopyalar ve ${code.verificationUrl} adresini açar. " +
                                    "Kodu yapıştırıp hesabınızı seçin ve izin verin, sonra uygulamaya dönün.",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Button(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Kod", code.userCode))
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(code.verificationUrl))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }) { Text("Kodu kopyala ve Google'ı aç") }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text("Onay bekleniyor…", Modifier.weight(1f))
                                TextButton(onClick = { vm.cancel() }) { Text("Vazgeç") }
                            }
                        }
                    }
                }
            }

            if (!vm.connected) {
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
                    label = { Text("İstemci gizli anahtarı (Client secret)") },
                    singleLine = true,
                    enabled = code == null,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (code == null) {
                    Button(onClick = { vm.connect() }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                        if (vm.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text("Google hesabına bağlan")
                    }
                }
            }

            vm.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

            if (!vm.connected) {
                Text("Kurulum (bir kez yapılır)", style = MaterialTheme.typography.titleSmall)
                Text(
                    "1. console.cloud.google.com adresinde bir proje oluşturun.\n" +
                        "2. \"API'ler ve Hizmetler > Kitaplık\" bölümünden Google Drive API'yi etkinleştirin.\n" +
                        "3. \"OAuth izin ekranı\"nı doldurun (kullanıcı türü: Harici) ve yayın durumunu " +
                        "\"Üretimde\" yapın. Test durumunda bırakırsanız bağlantı 7 günde bir kopar.\n" +
                        "4. \"Kimlik bilgileri > Kimlik bilgisi oluştur > OAuth istemci kimliği\" adımında " +
                        "uygulama türü olarak \"TV'ler ve sınırlı girişli cihazlar\" seçin.\n" +
                        "5. Oluşan istemci kimliğini ve gizli anahtarı yukarıdaki kutulara yazın, " +
                        "\"Google hesabına bağlan\" düğmesine dokunun.\n\n" +
                        "Uygulama yalnızca kendi yüklediği dosyalara erişir (drive.file izni). Fotoğrafları " +
                        "birden çok cihazda görmek için tüm cihazlarda aynı istemci bilgileri ve aynı Google " +
                        "hesabı ile bağlanın.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
