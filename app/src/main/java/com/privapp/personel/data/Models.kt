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
) {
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

/**
 * Bir API kuralı: [kaynak] kutusundaki değerle istek atılır, yanıttan [yanitYolu] ile
 * seçilen değer [hedef] kutusuna yazılır.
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
    /** JSON yanıtından değer seçme yolu, örn. `data.items[0].ad`. Boşsa yanıtın tamamı. */
    val yanitYolu: String = "",
    /** Yanıtın yazılacağı kutunun anahtarı. */
    val hedef: String = "",
    /** Kayıt sırasında, hedef kutu boşsa kendiliğinden çalışsın. */
    val otomatik: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("ad", ad)
        .put("kaynak", kaynak)
        .put("metot", metot)
        .put("url", url)
        .put("basliklar", basliklar)
        .put("govde", govde)
        .put("yanitYolu", yanitYolu)
        .put("hedef", hedef)
        .put("otomatik", otomatik)

    companion object {
        val METOTLAR = listOf("GET", "POST", "PUT", "PATCH")

        fun fromJson(o: JSONObject): ApiRule = ApiRule(
            id = o.getString("id"),
            ad = o.optString("ad"),
            kaynak = o.optString("kaynak", KEY_TELEFON),
            metot = o.optString("metot", "GET"),
            url = o.optString("url"),
            basliklar = o.optString("basliklar"),
            govde = o.optString("govde"),
            yanitYolu = o.optString("yanitYolu"),
            hedef = o.optString("hedef"),
            otomatik = o.optBoolean("otomatik", false),
        )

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
