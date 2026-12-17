package com.privapp.personel.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.privapp.personel.data.ApiRule
import com.privapp.personel.data.FieldDef
import com.privapp.personel.data.FieldType
import com.privapp.personel.data.KEY_AD_SOYAD
import com.privapp.personel.data.KEY_TELEFON
import com.privapp.personel.data.tarihGoster
import com.privapp.personel.data.Person
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate

class PersonViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val g = app.graph
    val id: Long = handle.get<Long>("id") ?: 0L
    val yeni: Boolean get() = id == 0L

    var loading by mutableStateOf(true)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var busyText by mutableStateOf("")
        private set
    var message by mutableStateOf<String?>(null)
    var done by mutableStateOf(false)
        private set

    var fields by mutableStateOf<List<FieldDef>>(emptyList())
        private set
    var rules by mutableStateOf<List<ApiRule>>(emptyList())
        private set
    val values = mutableStateMapOf<String, String>()

    /** İşten ayrılma tarihi (`yyyy-AA-gg`); null ise hâlâ çalışıyor. */
    var ayrilmaTarihi by mutableStateOf<String?>(null)
        private set

    /** Kayıtlı (Drive'daki) fotoğrafın kimliği. */
    private var savedFotoId: String? = null
    /** Yeni seçilen, henüz yüklenmemiş fotoğraf. */
    var pendingPhoto by mutableStateOf<ByteArray?>(null)
        private set
    var photoRemoved by mutableStateOf(false)
        private set

    /** Ekranda gösterilecek fotoğraf: yeni seçilen baytlar, kayıtlı Drive adresi ya da null. */
    val photoModel: Any?
        get() = pendingPhoto ?: savedFotoId?.takeIf { !photoRemoved }?.let { g.drive.photoUrl(it) }
    val hasPhoto: Boolean get() = photoModel != null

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
                if (!yeni) {
                    val p = g.repo.getPerson(id) ?: throw IllegalStateException("Kayıt bulunamadı (silinmiş olabilir)")
                    savedFotoId = p.fotoId
                    ayrilmaTarihi = p.ayrilmaTarihi
                    values.clear()
                    values.putAll(p.tumDegerler())
                }
            } catch (e: Exception) {
                loadError = e.mesaj()
            } finally {
                loading = false
            }
        }
    }

    fun setPhoto(bytes: ByteArray) {
        pendingPhoto = bytes
        photoRemoved = false
    }

    fun removePhoto() {
        pendingPhoto = null
        photoRemoved = true
    }

    fun label(key: String): String = fields.firstOrNull { it.key == key }?.label ?: key

    /** Kuralın kaynak ve hedef kutularının hepsi hâlâ tanımlı mı? */
    fun kullanilabilir(rule: ApiRule): Boolean =
        fields.any { it.key == rule.kaynak } && rule.hedefKutulari.all { h -> fields.any { it.key == h } }

    /** Bir API kuralını formdaki değerlerle çalıştırıp sonuçları hedef kutulara yazar. */
    fun runRule(rule: ApiRule) {
        if (busy) return
        if (values[rule.kaynak].isNullOrBlank()) {
            message = "Önce \"${label(rule.kaynak)}\" kutusunu doldurun"
            return
        }
        busy = true
        busyText = "${rule.ad} çalışıyor…"
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { g.api.run(rule, values.toMap()) }
            if (r.ok) {
                r.values.forEach { (k, v) -> values[k] = v }
                message = if (r.values.size == 1) {
                    "\"${label(r.values.keys.first())}\" kutusu dolduruldu"
                } else {
                    r.values.keys.joinToString(", ") { label(it) } + " kutuları dolduruldu"
                }
            } else {
                message = "${rule.ad}: ${r.error}"
            }
            busy = false
        }
    }

    fun save() {
        if (busy) return
        if (values[KEY_AD_SOYAD].isNullOrBlank()) {
            message = "İsim Soyisim boş olamaz"
            return
        }
        if (pendingPhoto != null && !g.drive.connected) {
            message = "Fotoğraf yüklemek için önce Ayarlar > Google Drive bölümünden bağlanın"
            return
        }
        busy = true
        busyText = ""
        viewModelScope.launch {
            try {
                // Otomatik kurallar: boş hedef kutusu varsa ve kaynak kutu doluysa çalışır; dolu kutulara dokunmaz.
                val warnings = ArrayList<String>()
                for (rule in rules.filter { it.otomatik && kullanilabilir(it) }) {
                    val bos = rule.hedefKutulari.filter { values[it].isNullOrBlank() }
                    if (bos.isEmpty() || values[rule.kaynak].isNullOrBlank()) continue
                    busyText = "${rule.ad} çalışıyor…"
                    val r = withContext(Dispatchers.IO) { g.api.run(rule, values.toMap()) }
                    if (r.ok) {
                        r.values.forEach { (k, v) -> if (k in bos) values[k] = v }
                    } else {
                        warnings.add("${rule.ad}: ${r.error}")
                    }
                }

                var fotoId = if (photoRemoved) null else savedFotoId
                val oldFotoId = savedFotoId
                pendingPhoto?.let { bytes ->
                    busyText = "Fotoğraf yükleniyor…"
                    val name = "personel_${System.currentTimeMillis()}.jpg"
                    fotoId = withContext(Dispatchers.IO) { g.drive.upload(bytes, name) }
                }

                busyText = "Kaydediliyor…"
                val person = Person(
                    id = id,
                    adSoyad = values[KEY_AD_SOYAD].orEmpty().trim(),
                    telefon = values[KEY_TELEFON].orEmpty().trim(),
                    fotoId = fotoId,
                    ekstra = fields.filter { !it.sabit }.associate { it.key to values[it.key].orEmpty().trim() },
                )
                try {
                    if (yeni) g.repo.insert(person) else g.repo.update(person)
                } catch (e: Exception) {
                    // Kayıt yazılamadıysa az önce yüklenen fotoğraf Drive'da sahipsiz kalmasın.
                    if (fotoId != null && fotoId != oldFotoId) deletePhotoQuietly(fotoId!!)
                    throw e
                }
                if (oldFotoId != null && oldFotoId != fotoId) deletePhotoQuietly(oldFotoId)
                if (warnings.isNotEmpty()) message = warnings.joinToString("\n")
                done = true
            } catch (e: Exception) {
                message = e.mesaj()
            } finally {
                busy = false
            }
        }
    }

    /** Personeli ayrılanlara taşır ya da yeniden çalışanlara alır. Formdaki diğer değişiklikleri kaydetmez. */
    fun setAyrildi(ayrildi: Boolean) {
        if (busy || yeni) return
        busy = true
        busyText = "Kaydediliyor…"
        viewModelScope.launch {
            try {
                val tarih = if (ayrildi) LocalDate.now().toString() else null
                g.repo.setAyrilma(id, tarih)
                ayrilmaTarihi = tarih
                message = if (ayrildi) "Ayrılanlar listesine taşındı" else "Çalışanlar listesine geri alındı"
            } catch (e: Exception) {
                message = e.mesaj()
            } finally {
                busy = false
            }
        }
    }

    fun delete() {
        if (busy || yeni) return
        busy = true
        busyText = "Siliniyor…"
        viewModelScope.launch {
            try {
                g.repo.delete(id)
                savedFotoId?.let { deletePhotoQuietly(it) }
                done = true
            } catch (e: Exception) {
                message = e.mesaj()
            } finally {
                busy = false
            }
        }
    }

    private suspend fun deletePhotoQuietly(fileId: String) = withContext(Dispatchers.IO) {
        runCatching { g.drive.delete(fileId) }
    }
}

/** Seçilen görseli okur, EXIF yönünü düzeltir, en fazla [maxDim] piksele küçültüp JPEG'e çevirir. */
fun okuVeKucult(context: Context, uri: Uri, maxDim: Int = 1024): ByteArray {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalArgumentException("Görsel okunamadı")
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        ?: throw IllegalArgumentException("Görsel okunamadı")

    val orientation = runCatching {
        resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
    val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height))
    val m = Matrix()
    if (scale < 1f) m.postScale(scale, scale)
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
    }
    if (!m.isIdentity) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
}

private fun klavye(type: FieldType, key: String): KeyboardOptions = when {
    key == KEY_AD_SOYAD -> KeyboardOptions(capitalization = KeyboardCapitalization.Words)
    type == FieldType.TELEFON -> KeyboardOptions(keyboardType = KeyboardType.Phone)
    type == FieldType.SAYI -> KeyboardOptions(keyboardType = KeyboardType.Decimal)
    type == FieldType.EPOSTA -> KeyboardOptions(keyboardType = KeyboardType.Email)
    else -> KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
}

@Composable
fun PersonScreen(onBack: () -> Unit, vm: PersonViewModel = viewModel()) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var photoMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmAyril by remember { mutableStateOf(false) }
    var cameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    fun takeIn(uri: Uri) {
        try {
            vm.setPhoto(okuVeKucult(context, uri))
        } catch (e: Exception) {
            vm.message = "Fotoğraf okunamadı: ${e.mesaj()}"
        }
    }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) takeIn(uri)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = cameraUri
        if (ok && uri != null) takeIn(uri)
    }

    LaunchedEffect(vm.done) { if (vm.done) onBack() }
    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }

    val ready = !vm.loading && vm.loadError == null
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Baslik(if (vm.yeni) "Yeni personel" else "Personel", onBack) {
                if (!vm.yeni && ready) {
                    IconButton(onClick = { confirmDelete = true }, enabled = !vm.busy) {
                        Icon(Icons.Default.Delete, contentDescription = "Sil")
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (ready) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AnaDugme(
                        text = "Kaydet",
                        onClick = { vm.save() },
                        loading = vm.busy,
                        loadingText = vm.busyText.ifEmpty { "Kaydediliyor…" },
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        },
    ) { padding ->
        when {
            vm.loading -> Yukleniyor(Modifier.padding(padding))
            vm.loadError != null -> HataKutusu(
                vm.loadError!!,
                Modifier.padding(padding),
                title = "Kayıt açılamadı",
                icon = Icons.Default.Warning,
                onAction = { vm.load() },
            )
            else -> Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Fotoğraf
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Avatar(
                            vm.photoModel,
                            124.dp,
                            Modifier
                                .border(3.dp, MaterialTheme.colorScheme.surfaceContainerLowest, CircleShape)
                                .clickable(enabled = !vm.busy, onClickLabel = "Fotoğrafı değiştir") { photoMenu = true },
                            name = vm.values[KEY_AD_SOYAD].orEmpty(),
                        )
                        Surface(
                            onClick = { photoMenu = true },
                            enabled = !vm.busy,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            border = BorderStroke(3.dp, MaterialTheme.colorScheme.background),
                            modifier = Modifier.align(Alignment.BottomEnd).size(42.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Simgeler.Kamera,
                                    contentDescription = if (vm.hasPhoto) "Fotoğrafı değiştir" else "Fotoğraf ekle",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        DropdownMenu(expanded = photoMenu, onDismissRequest = { photoMenu = false }) {
                            DropdownMenuItem(text = { Text("Galeriden seç") }, onClick = {
                                photoMenu = false
                                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            })
                            DropdownMenuItem(text = { Text("Fotoğraf çek") }, onClick = {
                                photoMenu = false
                                try {
                                    val dir = File(context.cacheDir, "kamera").apply { mkdirs() }
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        context.packageName + ".files",
                                        File(dir, "cekim.jpg"),
                                    )
                                    cameraUri = uri
                                    takePhoto.launch(uri)
                                } catch (e: Exception) {
                                    vm.message = "Kamera açılamadı"
                                }
                            })
                            if (vm.hasPhoto) {
                                DropdownMenuItem(text = { Text("Fotoğrafı kaldır") }, onClick = {
                                    photoMenu = false
                                    vm.removePhoto()
                                })
                            }
                        }
                    }
                    vm.ayrilmaTarihi?.let { tarih ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            shape = CircleShape,
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            Text(
                                "İşten ayrıldı · ${tarihGoster(tarih)}",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (vm.pendingPhoto != null) {
                        Text(
                            "Yeni fotoğraf kaydedince Drive'a yüklenecek",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }

                // Kutular
                BolumBasligi("Bilgiler")
                Kart(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        vm.fields.forEach { f ->
                            val value = vm.values[f.key].orEmpty()
                            val leading: ImageVector? = when {
                                f.key == KEY_AD_SOYAD -> Icons.Default.Person
                                f.type == FieldType.TELEFON -> Icons.Default.Phone
                                f.type == FieldType.EPOSTA -> Icons.Default.Email
                                else -> null
                            }
                            OutlinedTextField(
                                value = value,
                                onValueChange = { vm.values[f.key] = it },
                                label = { Text(f.label) },
                                // Alt alta yazılmış (çok satırlı) değerler her kutu türünde tam görünsün
                                singleLine = f.type != FieldType.UZUN_METIN && '\n' !in value,
                                minLines = if (f.type == FieldType.UZUN_METIN) 3 else 1,
                                keyboardOptions = klavye(f.type, f.key),
                                enabled = !vm.busy,
                                leadingIcon = leading?.let { { Icon(it, contentDescription = null) } },
                                trailingIcon = if (f.type == FieldType.TELEFON && value.isNotBlank()) {
                                    {
                                        IconButton(onClick = { ara(context, value) }) {
                                            Icon(
                                                Icons.Default.Call,
                                                contentDescription = "Ara",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                } else null,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                // API kuralları
                val usable = vm.rules.filter { vm.kullanilabilir(it) }
                if (usable.isNotEmpty()) {
                    BolumBasligi("API işlemleri")
                    Kart(Modifier.fillMaxWidth()) {
                        usable.forEachIndexed { i, rule ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                Modifier.padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SimgeRozeti(
                                    Simgeler.Degisim,
                                    container = MaterialTheme.colorScheme.tertiaryContainer,
                                    content = MaterialTheme.colorScheme.onTertiaryContainer,
                                    size = 40.dp,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        rule.ad.ifBlank { "Kural" },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${vm.label(rule.kaynak)} → ${rule.hedefKutulari.joinToString(", ") { vm.label(it) }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                FilledTonalButton(onClick = { vm.runRule(rule) }, enabled = !vm.busy) {
                                    Text("Çalıştır")
                                }
                            }
                        }
                    }
                }
                // Çalışıyor / işten ayrıldı
                if (!vm.yeni) {
                    val ayrildi = vm.ayrilmaTarihi != null
                    BolumBasligi("Durum")
                    Kart(Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(if (ayrildi) "İşten ayrıldı" else "Çalışıyor", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (ayrildi) "Ayrılma tarihi: ${tarihGoster(vm.ayrilmaTarihi.orEmpty())}"
                                    else "İşten çıkarınca kayıt silinmez, Ayrılanlar listesine taşınır",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            FilledTonalButton(
                                onClick = { if (ayrildi) vm.setAyrildi(false) else confirmAyril = true },
                                enabled = !vm.busy,
                            ) {
                                Text(if (ayrildi) "Geri al" else "İşten çıkar")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    if (confirmAyril) {
        AlertDialog(
            onDismissRequest = { confirmAyril = false },
            title = { Text("İşten çıkarılsın mı?") },
            text = {
                Text(
                    "${vm.values[KEY_AD_SOYAD].orEmpty()} Ayrılanlar listesine taşınacak. Kaydı ve fotoğrafı silinmez; " +
                        "istediğiniz zaman geri alabilirsiniz."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmAyril = false
                    vm.setAyrildi(true)
                }) { Text("İşten çıkar") }
            },
            dismissButton = { TextButton(onClick = { confirmAyril = false }) { Text("Vazgeç") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Personel silinsin mi?") },
            text = { Text("${vm.values[KEY_AD_SOYAD].orEmpty()} kaydı ve fotoğrafı kalıcı olarak silinecek.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.delete()
                }) { Text("Sil", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } },
        )
    }
}
