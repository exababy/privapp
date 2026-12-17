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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
import com.privapp.personel.data.Person
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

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

    /** Bir API kuralını formdaki değerlerle çalıştırıp sonucu hedef kutuya yazar. */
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
                values[rule.hedef] = r.value.orEmpty()
                message = "\"${label(rule.hedef)}\" kutusu dolduruldu"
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
                // Otomatik kurallar: hedef kutu boş, kaynak kutu doluysa çalışır.
                val warnings = ArrayList<String>()
                for (rule in rules.filter { it.otomatik }) {
                    if (!values[rule.hedef].isNullOrBlank() || values[rule.kaynak].isNullOrBlank()) continue
                    busyText = "${rule.ad} çalışıyor…"
                    val r = withContext(Dispatchers.IO) { g.api.run(rule, values.toMap()) }
                    if (r.ok) values[rule.hedef] = r.value.orEmpty() else warnings.add("${rule.ad}: ${r.error}")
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

    Scaffold(
        topBar = {
            Baslik(if (vm.yeni) "Yeni Personel" else "Personel", onBack) {
                if (!vm.yeni && !vm.loading && vm.loadError == null) {
                    IconButton(onClick = { confirmDelete = true }, enabled = !vm.busy) {
                        Icon(Icons.Default.Delete, contentDescription = "Sil")
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        when {
            vm.loading -> Yukleniyor(Modifier.padding(padding))
            vm.loadError != null -> HataKutusu(vm.loadError!!, Modifier.padding(padding), onAction = { vm.load() })
            else -> Column(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(vm.photoModel, 128.dp, Modifier.clickable(enabled = !vm.busy) { photoMenu = true })
                        TextButton(onClick = { photoMenu = true }, enabled = !vm.busy) {
                            Text(if (vm.hasPhoto) "Fotoğrafı değiştir" else "Fotoğraf ekle")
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
                }

                vm.fields.forEach { f ->
                    val value = vm.values[f.key].orEmpty()
                    OutlinedTextField(
                        value = value,
                        onValueChange = { vm.values[f.key] = it },
                        label = { Text(f.label) },
                        singleLine = f.type != FieldType.UZUN_METIN,
                        minLines = if (f.type == FieldType.UZUN_METIN) 3 else 1,
                        keyboardOptions = klavye(f.type, f.key),
                        enabled = !vm.busy,
                        trailingIcon = if (f.type == FieldType.TELEFON && value.isNotBlank()) {
                            {
                                IconButton(onClick = { ara(context, value) }) {
                                    Icon(Icons.Default.Call, contentDescription = "Ara")
                                }
                            }
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val usable = vm.rules.filter { r -> vm.fields.any { it.key == r.hedef } && vm.fields.any { it.key == r.kaynak } }
                if (usable.isNotEmpty()) {
                    Text("API işlemleri", style = MaterialTheme.typography.titleSmall)
                    usable.forEach { rule ->
                        OutlinedButton(onClick = { vm.runRule(rule) }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                            Text("${rule.ad.ifBlank { "Kural" }}  (${vm.label(rule.kaynak)} → ${vm.label(rule.hedef)})")
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Button(onClick = { vm.save() }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                    if (vm.busy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(vm.busyText.ifEmpty { "Kaydediliyor…" })
                        }
                    } else {
                        Text("Kaydet")
                    }
                }
            }
        }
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
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Vazgeç") } },
        )
    }
}
