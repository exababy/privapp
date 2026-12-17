package com.privapp.personel.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Her personelde bulunan sabit kutular. */
const val KEY_AD_SOYAD = "ad_soyad"
const val KEY_TELEFON = "telefon"

/** Ayarlardan eklenen kutuların SQL kolon adı ön eki. */
const val EK_PREFIX = "ek_"

data class Person(
    val id: Long = 0,
    val adSoyad: String = "",
    val telefon: String = "",
    /** Google Drive dosya kimliği (fotoğraf yoksa null). */
    val fotoId: String? = null,
    /** Ek kutuların değerleri: kolon adı -> değer. */
    val ekstra: Map<String, String> = emptyMap(),
    /** İşten ayrılma tarihi (`yyyy-AA-gg`); null ise hâlâ çalışıyor. */
    val ayrilmaTarihi: String? = null,
) {
    /** Hâlâ çalışıyor mu? */
    val aktif: Boolean get() = ayrilmaTarihi == null

    fun deger(key: String): String = when (key) {
        KEY_AD_SOYAD -> adSoyad
        KEY_TELEFON -> telefon
        else -> ekstra[key].orEmpty()
    }

    fun degistir(key: String, value: String): Person = when (key) {
        KEY_AD_SOYAD -> copy(adSoyad = value)
        KEY_TELEFON -> copy(telefon = value)
        else -> copy(ekstra = ekstra + (key to value))
    }

    /** Tüm metin kutuları: kolon adı -> değer. */
    fun tumDegerler(): Map<String, String> =
        ekstra + mapOf(KEY_AD_SOYAD to adSoyad, KEY_TELEFON to telefon)
}

/** `2026-12-17` biçimindeki tarihi `17.12.2026` olarak gösterir; tanınmayan metni olduğu gibi bırakır. */
fun tarihGoster(iso: String): String {
    val p = iso.trim().split('-')
    return if (p.size == 3 && p.all { part -> part.isNotEmpty() && part.all { it.isDigit() } }) "${p[2]}.${p[1]}.${p[0]}" else iso
}

enum class FieldType(val etiket: String) {
    METIN("Metin"),
    UZUN_METIN("Uzun metin"),
    SAYI("Sayı"),
    TELEFON("Telefon"),
    EPOSTA("E-posta"),
}

/** Bir kutunun tanımı. [key] aynı zamanda `personel` tablosundaki kolon adıdır. */
data class FieldDef(
    val key: String,
    val label: String,
    val type: FieldType = FieldType.METIN,
) {
    val sabit: Boolean get() = key == KEY_AD_SOYAD || key == KEY_TELEFON

    fun toJson(): JSONObject = JSONObject()
        .put("key", key)
        .put("label", label)
        .put("type", type.name)

    companion object {
        val AD_SOYAD = FieldDef(KEY_AD_SOYAD, "İsim Soyisim", FieldType.METIN)
        val TELEFON = FieldDef(KEY_TELEFON, "Telefon", FieldType.TELEFON)
        val SABITLER = listOf(AD_SOYAD, TELEFON)

        fun fromJson(o: JSONObject): FieldDef = FieldDef(
            key = o.getString("key"),
            label = o.optString("label", o.getString("key")),
            type = runCatching { FieldType.valueOf(o.optString("type")) }.getOrDefault(FieldType.METIN),
        )

        fun listToJson(list: List<FieldDef>): String =
            JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(text: String?): List<FieldDef> {
            if (text.isNullOrBlank()) return emptyList()
            val arr = JSONArray(text)
            return (0 until arr.length())
                .map { fromJson(arr.getJSONObject(it)) }
                .filter { isCustomKey(it.key) }
                .distinctBy { it.key }
        }
    }
}

/** Yanıttan [yol] ile seçilen değerin yazılacağı [hedef] kutusu. */
data class RuleTarget(
    /**
     * JSON yanıtından değer seçme yolu, örn. `data.items[0].ad`. Boşsa yanıtın tamamı.
     * Birden fazla alan `{data.ADI} / {data.SOYADI}` biçiminde bir şablonla aynı satırda birleştirilebilir.
     */
    val yol: String = "",
    /** Değerin yazılacağı kutunun anahtarı. */
    val hedef: String = "",
) {
    /** [yol] alanları `{...}` ile birleştiren bir şablon mu? */
    val sablon: Boolean get() = ALAN.containsMatchIn(yol)

    /** Bu hedefin yanıttan okuduğu alan yolları. */
    fun yollar(): List<String> =
        if (sablon) ALAN.findAll(yol).map { it.groupValues[1].trim() }.toList() else listOf(yol.trim())

    /** [alan] değerini mevcut değerin yanına, aynı satıra ekler: `{a} / {b}`. */
    fun yaninaEkle(alan: String): RuleTarget =
        copy(yol = (if (sablon) yol.trim() else "{${yol.trim()}}") + AYRAC + "{$alan}")

    /** [alan] yolunu bu hedeften çıkarır; yazılacak alan kalmazsa null döner. */
    fun cikar(alan: String): RuleTarget? {
        if (!sablon) return if (yol.trim() == alan) null else this
        fun icerir(parca: String) = ALAN.findAll(parca).any { it.groupValues[1].trim() == alan }
        val kalan = yol.lines().mapNotNull { satir ->
            if (!icerir(satir)) return@mapNotNull satir
            satir.split(AYRAC).filterNot(::icerir).joinToString(AYRAC).ifBlank { null }
        }.joinToString("\n").trim()
        val alanlar = ALAN.findAll(kalan).toList()
        return when {
            alanlar.isEmpty() -> null
            // Tek alan kaldıysa şablon yerine düz yol yazılır
            alanlar.size == 1 && alanlar[0].value == kalan -> copy(yol = alanlar[0].groupValues[1].trim())
            else -> copy(yol = kalan)
        }
    }

    companion object {
        /** Şablondaki `{alan.yolu}` yer tutucusu. */
        val ALAN = Regex("\\{([^{}]+)\\}")
        const val AYRAC = " / "
    }
}

/**
 * Bir API kuralı: [kaynak] kutusundaki değerle istek atılır, yanıttan seçilen değerler
 * [hedefler] içindeki kutulara yazılır. Tek istekle birden fazla kutu doldurulabilir.
 */
data class ApiRule(
    val id: String,
    val ad: String = "",
    /** Değeri isteğe `{deger}` olarak konacak kutunun anahtarı. */
    val kaynak: String = KEY_TELEFON,
    val metot: String = "GET",
    val url: String = "",
    /** Her satır `Başlık: değer` biçiminde. */
    val basliklar: String = "",
    val govde: String = "",
    /** Yanıtın hangi alanının hangi kutuya yazılacağı; en az bir satır. */
    val hedefler: List<RuleTarget> = listOf(RuleTarget()),
    /** Kayıt sırasında, boş hedef kutusu varsa kendiliğinden çalışsın. */
    val otomatik: Boolean = false,
) {
    /** Yazılacak kutuların anahtarları. */
    val hedefKutulari: List<String> get() = hedefler.map { it.hedef }

    fun toJson(): JSONObject {
        val ilk = hedefler.firstOrNull() ?: RuleTarget()
        return JSONObject()
            .put("id", id)
            .put("ad", ad)
            .put("kaynak", kaynak)
            .put("metot", metot)
            .put("url", url)
            .put("basliklar", basliklar)
            .put("govde", govde)
            .put("hedefler", JSONArray().apply {
                hedefler.forEach { put(JSONObject().put("yol", it.yol).put("hedef", it.hedef)) }
            })
            // Tek hedefli eski sürümler kuralı okuyabilsin diye ilk hedef ayrıca yazılır.
            .put("yanitYolu", ilk.yol)
            .put("hedef", ilk.hedef)
            .put("otomatik", otomatik)
    }

    companion object {
        val METOTLAR = listOf("GET", "POST", "PUT", "PATCH")

        fun fromJson(o: JSONObject): ApiRule {
            val arr = o.optJSONArray("hedefler")
            val hedefler = if (arr != null && arr.length() > 0) {
                (0 until arr.length()).map {
                    val h = arr.getJSONObject(it)
                    RuleTarget(h.optString("yol"), h.optString("hedef"))
                }
            } else {
                // Tek hedefli eski kayıt biçimi
                listOf(RuleTarget(o.optString("yanitYolu"), o.optString("hedef")))
            }
            return ApiRule(
                id = o.getString("id"),
                ad = o.optString("ad"),
                kaynak = o.optString("kaynak", KEY_TELEFON),
                metot = o.optString("metot", "GET"),
                url = o.optString("url"),
                basliklar = o.optString("basliklar"),
                govde = o.optString("govde"),
                hedefler = hedefler,
                otomatik = o.optBoolean("otomatik", false),
            )
        }

        fun listToJson(list: List<ApiRule>): String =
            JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(text: String?): List<ApiRule> {
            if (text.isNullOrBlank()) return emptyList()
            val arr = JSONArray(text)
            return (0 until arr.length()).map { fromJson(arr.getJSONObject(it)) }
        }
    }
}

private val CUSTOM_KEY = Regex("^ek_[a-z0-9_]{1,48}$")

/** Kolon adı SQL'e doğrudan yazıldığı için yalnızca bu kalıba uyan anahtarlar kabul edilir. */
fun isCustomKey(key: String): Boolean = CUSTOM_KEY.matches(key)

/** Kutu adından güvenli ve benzersiz bir kolon adı üretir: "Doğum Yeri" -> "ek_dogum_yeri". */
fun yeniAlanAnahtari(label: String, mevcut: Collection<String>): String {
    val ascii = buildString {
        for (c in label.trim()) {
            append(
                when (c) {
                    'ç', 'Ç' -> 'c'
                    'ğ', 'Ğ' -> 'g'
                    'ı', 'I', 'İ' -> 'i'
                    'ö', 'Ö' -> 'o'
                    'ş', 'Ş' -> 's'
                    'ü', 'Ü' -> 'u'
                    else -> c
                }
            )
        }
    }.lowercase(Locale.ROOT)
    val slug = ascii.replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40).trim('_').ifEmpty { "alan" }
    val taban = EK_PREFIX + slug
    if (taban !in mevcut) return taban
    var n = 2
    while ("${taban}_$n" in mevcut) n++
    return "${taban}_$n"
}
