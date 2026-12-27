package com.bykyo.sparknote

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min

enum class SummaryStyle {
    SHORT,
    BULLETS,
    DETAILED
}

data class SummaryResult(
    val text: String,
    val keywords: List<String>,
    val wordCount: Int,
    val sentenceCount: Int,
    val openTasks: Int,
    val readingMinutes: Int
)

enum class SpellIssueKind {
    SPELLING,
    DIACRITIC,
    SPACING,
    DUPLICATE,
    CAPITALIZATION
}

data class SpellIssue(
    val start: Int,
    val end: Int,
    val original: String,
    val suggestion: String,
    val kind: SpellIssueKind,
    val reasonTr: String,
    val reasonEn: String
)

/**
 * 100% on-device offline text intelligence for SparkNote.
 * Zero model downloads, zero network calls, zero PC dependency.
 */
object OfflineAi {
    private val TR = Locale.forLanguageTag("tr-TR")
    private val EN = Locale.ENGLISH

    private val trStopWords = setOf(
        "ve", "veya", "ile", "bir", "bu", "şu", "o", "da", "de", "ki", "mi", "mı", "mu", "mü",
        "için", "gibi", "daha", "en", "çok", "az", "ama", "fakat", "ancak", "çünkü", "olarak",
        "olan", "var", "yok", "her", "tüm", "bütün", "sonra", "önce", "kadar", "göre", "ise",
        "ne", "nasıl", "neden", "niçin", "kim", "nerede", "hangi", "ben", "sen", "biz", "siz",
        "onlar", "bunu", "şunu", "onu", "buna", "şuna", "ona", "bana", "sana", "değil", "etmek",
        "olmak", "yapmak", "diye", "üzere", "üzerine", "hakkında", "karşı", "doğru", "sadece",
        "yalnız", "hem", "ya", "hiç", "bazı", "birçok", "birkaç", "aynı", "diğer", "kendi",
        "şimdi", "burada", "orada", "artık", "hala", "hâlâ", "zaten", "bile", "belki", "evet", "hayır"
    )

    private val enStopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "were", "have", "has",
        "had", "not", "but", "you", "your", "our", "their", "they", "them", "will", "would",
        "can", "could", "should", "into", "about", "after", "before", "over", "under", "more",
        "most", "some", "such", "only", "also", "very", "just", "than", "then", "when", "where",
        "which", "what", "who", "why", "how", "all", "any", "both", "each", "few", "other", "its"
    )

    private val cueWords = setOf(
        "önemli", "sonuç", "karar", "özet", "hedef", "gerekli", "aksiyon", "kritik", "sınav",
        "dikkat", "teslim", "plan", "çözüm", "amaç", "öncelik", "not",
        "important", "conclusion", "decision", "summary", "goal", "action", "critical", "deadline", "solution"
    )

    private val trSuffixes = listOf(
        "larından", "lerinden", "larımız", "lerimiz", "larınız", "leriniz",
        "lardan", "lerden", "larında", "lerinde", "larını", "lerini",
        "ların", "lerin", "larda", "lerde", "larla", "lerle",
        "sından", "sinden", "sında", "sinde", "sına", "sine",
        "ndan", "nden", "ında", "inde", "unda", "ünde",
        "dan", "den", "tan", "ten", "lar", "ler", "lık", "lik", "luk", "lük",
        "nın", "nin", "nun", "nün", "yla", "yle", "sız", "siz", "suz", "süz",
        "da", "de", "ta", "te", "ın", "in", "un", "ün"
    )

    // Common Turkish misspellings & ASCII-to-Turkish diacritic corrections
    private val trDirectFixes: Map<String, Pair<String, SpellIssueKind>> = mapOf(
        // Classic Turkish spelling mistakes
        "yalnış" to ("yanlış" to SpellIssueKind.SPELLING),
        "yalnis" to ("yanlış" to SpellIssueKind.SPELLING),
        "yanlız" to ("yalnız" to SpellIssueKind.SPELLING),
        "yanliz" to ("yalnız" to SpellIssueKind.SPELLING),
        "herkez" to ("herkes" to SpellIssueKind.SPELLING),
        "herşey" to ("her şey" to SpellIssueKind.SPACING),
        "hersey" to ("her şey" to SpellIssueKind.DIACRITIC),
        "birşey" to ("bir şey" to SpellIssueKind.SPACING),
        "birsey" to ("bir şey" to SpellIssueKind.DIACRITIC),
        "bişey" to ("bir şey" to SpellIssueKind.SPELLING),
        "hiçbirşey" to ("hiçbir şey" to SpellIssueKind.SPACING),
        "hicbirsey" to ("hiçbir şey" to SpellIssueKind.DIACRITIC),
        "şarz" to ("şarj" to SpellIssueKind.SPELLING),
        "sarz" to ("şarj" to SpellIssueKind.SPELLING),
        "kiprik" to ("kirpik" to SpellIssueKind.SPELLING),
        "eşortman" to ("eşofman" to SpellIssueKind.SPELLING),
        "entellektüel" to ("entelektüel" to SpellIssueKind.SPELLING),
        "orjinal" to ("orijinal" to SpellIssueKind.SPELLING),
        "makina" to ("makine" to SpellIssueKind.SPELLING),
        "süpriz" to ("sürpriz" to SpellIssueKind.SPELLING),
        "supriz" to ("sürpriz" to SpellIssueKind.SPELLING),
        "taktir" to ("takdir" to SpellIssueKind.SPELLING),
        "şöför" to ("şoför" to SpellIssueKind.SPELLING),
        "sofor" to ("şoför" to SpellIssueKind.DIACRITIC),
        "traş" to ("tıraş" to SpellIssueKind.SPELLING),
        "antreman" to ("antrenman" to SpellIssueKind.SPELLING),
        "farketmek" to ("fark etmek" to SpellIssueKind.SPACING),
        "terketmek" to ("terk etmek" to SpellIssueKind.SPACING),
        "haketmek" to ("hak etmek" to SpellIssueKind.SPACING),
        "hakkaten" to ("hakikaten" to SpellIssueKind.SPELLING),
        "pekçok" to ("pek çok" to SpellIssueKind.SPACING),
        "haftasonu" to ("hafta sonu" to SpellIssueKind.SPACING),
        "haftaiçi" to ("hafta içi" to SpellIssueKind.SPACING),
        "haftaici" to ("hafta içi" to SpellIssueKind.DIACRITIC),
        "yada" to ("ya da" to SpellIssueKind.SPACING),
        "yinede" to ("yine de" to SpellIssueKind.SPACING),
        "bencede" to ("bence de" to SpellIssueKind.SPACING),
        "sencede" to ("sence de" to SpellIssueKind.SPACING),
        "değilmi" to ("değil mi" to SpellIssueKind.SPACING),
        "degilmi" to ("değil mi" to SpellIssueKind.DIACRITIC),
        "öylemi" to ("öyle mi" to SpellIssueKind.SPACING),
        "varmı" to ("var mı" to SpellIssueKind.SPACING),
        "yokmu" to ("yok mu" to SpellIssueKind.SPACING),
        "olurmu" to ("olur mu" to SpellIssueKind.SPACING),
        "geldimi" to ("geldi mi" to SpellIssueKind.SPACING),
        "gittimi" to ("gitti mi" to SpellIssueKind.SPACING),
        "yapıcam" to ("yapacağım" to SpellIssueKind.SPELLING),
        "yapicam" to ("yapacağım" to SpellIssueKind.SPELLING),
        "edicem" to ("edeceğim" to SpellIssueKind.SPELLING),
        "gelicem" to ("geleceğim" to SpellIssueKind.SPELLING),
        "gidicem" to ("gideceğim" to SpellIssueKind.SPELLING),
        "gelicek" to ("gelecek" to SpellIssueKind.SPELLING),
        "gidicek" to ("gidecek" to SpellIssueKind.SPELLING),
        "alıcam" to ("alacağım" to SpellIssueKind.SPELLING),
        "vericem" to ("vereceğim" to SpellIssueKind.SPELLING),
        "yazıcam" to ("yazacağım" to SpellIssueKind.SPELLING),
        "okuycam" to ("okuyacağım" to SpellIssueKind.SPELLING),
        "çalışıcam" to ("çalışacağım" to SpellIssueKind.SPELLING),
        "calisicam" to ("çalışacağım" to SpellIssueKind.SPELLING),
        "bişeyler" to ("bir şeyler" to SpellIssueKind.SPELLING),
        "döküman" to ("doküman" to SpellIssueKind.SPELLING),
        "dokuman" to ("doküman" to SpellIssueKind.DIACRITIC),
        "proğram" to ("program" to SpellIssueKind.SPELLING),
        "matamatik" to ("matematik" to SpellIssueKind.SPELLING),
        "üniverste" to ("üniversite" to SpellIssueKind.SPELLING),
        "universte" to ("üniversite" to SpellIssueKind.SPELLING),
        "mühendiz" to ("mühendis" to SpellIssueKind.SPELLING),
        "muhendis" to ("mühendis" to SpellIssueKind.DIACRITIC),
        "labaratuvar" to ("laboratuvar" to SpellIssueKind.SPELLING),
        "labaratuar" to ("laboratuvar" to SpellIssueKind.SPELLING),
        "stajer" to ("stajyer" to SpellIssueKind.SPELLING),
        "insiyatif" to ("inisiyatif" to SpellIssueKind.SPELLING),
        "kontürol" to ("kontrol" to SpellIssueKind.SPELLING),
        "espiri" to ("espri" to SpellIssueKind.SPELLING),
        "klavuz" to ("kılavuz" to SpellIssueKind.SPELLING),
        "kılavuz" to ("kılavuz" to SpellIssueKind.SPELLING),
        "şefkat" to ("şefkat" to SpellIssueKind.SPELLING),
        "şevkat" to ("şefkat" to SpellIssueKind.SPELLING),
        "tesbit" to ("tespit" to SpellIssueKind.SPELLING),
        "meyva" to ("meyve" to SpellIssueKind.SPELLING),
        "komidin" to ("komodin" to SpellIssueKind.SPELLING),
        "parantez" to ("parantez" to SpellIssueKind.SPELLING),
        "parantex" to ("parantez" to SpellIssueKind.SPELLING),
        "egzersiz" to ("egzersiz" to SpellIssueKind.SPELLING),
        "ekzersiz" to ("egzersiz" to SpellIssueKind.SPELLING),
        "hoşçakal" to ("hoşça kal" to SpellIssueKind.SPACING),
        "hoscakal" to ("hoşça kal" to SpellIssueKind.DIACRITIC),
        "sağol" to ("sağ ol" to SpellIssueKind.SPACING),
        "sagol" to ("sağ ol" to SpellIssueKind.DIACRITIC),
        "eyvallah" to ("eyvallah" to SpellIssueKind.SPELLING),
        "peşpeşe" to ("peş peşe" to SpellIssueKind.SPACING),
        "yanyana" to ("yan yana" to SpellIssueKind.SPACING),
        "ardarda" to ("art arda" to SpellIssueKind.SPELLING),
        "birarada" to ("bir arada" to SpellIssueKind.SPACING),
        "şuanda" to ("şu anda" to SpellIssueKind.SPACING),
        "suanda" to ("şu anda" to SpellIssueKind.DIACRITIC),
        "bugünki" to ("bugünkü" to SpellIssueKind.SPELLING),
        "dünki" to ("dünkü" to SpellIssueKind.SPELLING),

        // High-frequency ASCII -> Turkish diacritic fixes
        "tesekkur" to ("teşekkür" to SpellIssueKind.DIACRITIC),
        "tesekkurler" to ("teşekkürler" to SpellIssueKind.DIACRITIC),
        "gunaydin" to ("günaydın" to SpellIssueKind.DIACRITIC),
        "toplanti" to ("toplantı" to SpellIssueKind.DIACRITIC),
        "toplantisi" to ("toplantısı" to SpellIssueKind.DIACRITIC),
        "calisma" to ("çalışma" to SpellIssueKind.DIACRITIC),
        "calismasi" to ("çalışması" to SpellIssueKind.DIACRITIC),
        "ogrenci" to ("öğrenci" to SpellIssueKind.DIACRITIC),
        "ogretmen" to ("öğretmen" to SpellIssueKind.DIACRITIC),
        "universite" to ("üniversite" to SpellIssueKind.DIACRITIC),
        "kutuphane" to ("kütüphane" to SpellIssueKind.DIACRITIC),
        "notlarim" to ("notlarım" to SpellIssueKind.DIACRITIC),
        "hatirlatici" to ("hatırlatıcı" to SpellIssueKind.DIACRITIC),
        "onemli" to ("önemli" to SpellIssueKind.DIACRITIC),
        "ozet" to ("özet" to SpellIssueKind.DIACRITIC),
        "ozeti" to ("özeti" to SpellIssueKind.DIACRITIC),
        "baslik" to ("başlık" to SpellIssueKind.DIACRITIC),
        "gorev" to ("görev" to SpellIssueKind.DIACRITIC),
        "gorevler" to ("görevler" to SpellIssueKind.DIACRITIC),
        "sonuc" to ("sonuç" to SpellIssueKind.DIACRITIC),
        "cozum" to ("çözüm" to SpellIssueKind.DIACRITIC),
        "duzenle" to ("düzenle" to SpellIssueKind.DIACRITIC),
        "duzenleme" to ("düzenleme" to SpellIssueKind.DIACRITIC),
        "guncelle" to ("güncelle" to SpellIssueKind.DIACRITIC),
        "guncelleme" to ("güncelleme" to SpellIssueKind.DIACRITIC),
        "basari" to ("başarı" to SpellIssueKind.DIACRITIC),
        "gelistirme" to ("geliştirme" to SpellIssueKind.DIACRITIC),
        "degerlendirme" to ("değerlendirme" to SpellIssueKind.DIACRITIC),
        "arastirma" to ("araştırma" to SpellIssueKind.DIACRITIC),
        "hazirlik" to ("hazırlık" to SpellIssueKind.DIACRITIC),
        "islem" to ("işlem" to SpellIssueKind.DIACRITIC),
        "surec" to ("süreç" to SpellIssueKind.DIACRITIC),
        "musteri" to ("müşteri" to SpellIssueKind.DIACRITIC),
        "urun" to ("ürün" to SpellIssueKind.DIACRITIC),
        "guvenlik" to ("güvenlik" to SpellIssueKind.DIACRITIC),
        "baglanti" to ("bağlantı" to SpellIssueKind.DIACRITIC),
        "sablon" to ("şablon" to SpellIssueKind.DIACRITIC),
        "sinav" to ("sınav" to SpellIssueKind.DIACRITIC),
        "odev" to ("ödev" to SpellIssueKind.DIACRITIC),
        "bolum" to ("bölüm" to SpellIssueKind.DIACRITIC),
        "klasor" to ("klasör" to SpellIssueKind.DIACRITIC),
        "cikti" to ("çıktı" to SpellIssueKind.DIACRITIC),
        "ornek" to ("örnek" to SpellIssueKind.DIACRITIC),
        "aciklama" to ("açıklama" to SpellIssueKind.DIACRITIC),
        "duzeltme" to ("düzeltme" to SpellIssueKind.DIACRITIC),
        "goruntu" to ("görüntü" to SpellIssueKind.DIACRITIC),
        "kayit" to ("kayıt" to SpellIssueKind.DIACRITIC),
        "muzik" to ("müzik" to SpellIssueKind.DIACRITIC),
        "fotograf" to ("fotoğraf" to SpellIssueKind.DIACRITIC),
        "bugun" to ("bugün" to SpellIssueKind.DIACRITIC),
        "yarin" to ("yarın" to SpellIssueKind.DIACRITIC),
        "carsamba" to ("çarşamba" to SpellIssueKind.DIACRITIC),
        "persembe" to ("perşembe" to SpellIssueKind.DIACRITIC),
        "agustos" to ("ağustos" to SpellIssueKind.DIACRITIC),
        "eylul" to ("eylül" to SpellIssueKind.DIACRITIC),
        "subat" to ("şubat" to SpellIssueKind.DIACRITIC),
        "mayis" to ("mayıs" to SpellIssueKind.DIACRITIC),
        "aralik" to ("aralık" to SpellIssueKind.DIACRITIC),
        "kasim" to ("kasım" to SpellIssueKind.DIACRITIC),
        "turkce" to ("Türkçe" to SpellIssueKind.DIACRITIC),
        "ingilizce" to ("İngilizce" to SpellIssueKind.DIACRITIC),
        "turkiye" to ("Türkiye" to SpellIssueKind.DIACRITIC),
        "istanbul" to ("İstanbul" to SpellIssueKind.DIACRITIC),
        "gorusme" to ("görüşme" to SpellIssueKind.DIACRITIC),
        "gundem" to ("gündem" to SpellIssueKind.DIACRITIC),
        "ozellik" to ("özellik" to SpellIssueKind.DIACRITIC),
        "ozellikler" to ("özellikler" to SpellIssueKind.DIACRITIC),
        "yapilacak" to ("yapılacak" to SpellIssueKind.DIACRITIC),
        "yapilacaklar" to ("yapılacaklar" to SpellIssueKind.DIACRITIC),
        "bitis" to ("bitiş" to SpellIssueKind.DIACRITIC),
        "baslangic" to ("başlangıç" to SpellIssueKind.DIACRITIC),
        "degisiklik" to ("değişiklik" to SpellIssueKind.DIACRITIC),
        "gercek" to ("gerçek" to SpellIssueKind.DIACRITIC),
        "cunku" to ("çünkü" to SpellIssueKind.DIACRITIC),
        "cok" to ("çok" to SpellIssueKind.DIACRITIC),
        "icin" to ("için" to SpellIssueKind.DIACRITIC),
        "degil" to ("değil" to SpellIssueKind.DIACRITIC),
        "simdi" to ("şimdi" to SpellIssueKind.DIACRITIC),
        "boyle" to ("böyle" to SpellIssueKind.DIACRITIC),
        "soyle" to ("şöyle" to SpellIssueKind.DIACRITIC),
        "oyle" to ("öyle" to SpellIssueKind.DIACRITIC),
        "butun" to ("bütün" to SpellIssueKind.DIACRITIC),
        "tum" to ("tüm" to SpellIssueKind.DIACRITIC),
        "hic" to ("hiç" to SpellIssueKind.DIACRITIC),
        "hicbir" to ("hiçbir" to SpellIssueKind.DIACRITIC),
        "birkac" to ("birkaç" to SpellIssueKind.DIACRITIC),
        "bircok" to ("birçok" to SpellIssueKind.DIACRITIC),
        "lutfen" to ("lütfen" to SpellIssueKind.DIACRITIC),
        "ozur" to ("özür" to SpellIssueKind.DIACRITIC)
    ).filter { (k, v) -> k != v.first }

    // Common English misspellings
    private val enDirectFixes: Map<String, Pair<String, SpellIssueKind>> = mapOf(
        "teh" to ("the" to SpellIssueKind.SPELLING),
        "recieve" to ("receive" to SpellIssueKind.SPELLING),
        "seperate" to ("separate" to SpellIssueKind.SPELLING),
        "definately" to ("definitely" to SpellIssueKind.SPELLING),
        "occured" to ("occurred" to SpellIssueKind.SPELLING),
        "untill" to ("until" to SpellIssueKind.SPELLING),
        "wich" to ("which" to SpellIssueKind.SPELLING),
        "becuase" to ("because" to SpellIssueKind.SPELLING),
        "thier" to ("their" to SpellIssueKind.SPELLING),
        "tommorow" to ("tomorrow" to SpellIssueKind.SPELLING),
        "calender" to ("calendar" to SpellIssueKind.SPELLING),
        "meetting" to ("meeting" to SpellIssueKind.SPELLING),
        "sumary" to ("summary" to SpellIssueKind.SPELLING),
        "flascard" to ("flashcard" to SpellIssueKind.SPELLING),
        "documnet" to ("document" to SpellIssueKind.SPELLING),
        "importnat" to ("important" to SpellIssueKind.SPELLING),
        "proejct" to ("project" to SpellIssueKind.SPELLING),
        "notebok" to ("notebook" to SpellIssueKind.SPELLING),
        "acheive" to ("achieve" to SpellIssueKind.SPELLING),
        "beleive" to ("believe" to SpellIssueKind.SPELLING),
        "commitee" to ("committee" to SpellIssueKind.SPELLING),
        "enviroment" to ("environment" to SpellIssueKind.SPELLING),
        "goverment" to ("government" to SpellIssueKind.SPELLING),
        "independant" to ("independent" to SpellIssueKind.SPELLING),
        "knowlege" to ("knowledge" to SpellIssueKind.SPELLING),
        "langauge" to ("language" to SpellIssueKind.SPELLING),
        "neccessary" to ("necessary" to SpellIssueKind.SPELLING),
        "recomend" to ("recommend" to SpellIssueKind.SPELLING),
        "refrence" to ("reference" to SpellIssueKind.SPELLING),
        "shedule" to ("schedule" to SpellIssueKind.SPELLING),
        "succesful" to ("successful" to SpellIssueKind.SPELLING),
        "writting" to ("writing" to SpellIssueKind.SPELLING)
    )

    // High-frequency vocabulary for distance-1 typo detection
    private val coreVocabTr = setOf(
        "toplantı", "çalışma", "program", "ajanda", "notlar", "başlık", "görev", "hedef", "planlama",
        "özet", "karar", "sonuç", "çözüm", "sorun", "proje", "sistem", "uygulama", "kullanıcı",
        "tasarım", "geliştirme", "araştırma", "değerlendirme", "hazırlık", "sınav", "ödev", "ders",
        "öğrenci", "öğretmen", "üniversite", "kütüphane", "doküman", "bağlantı", "şablon", "takvim",
        "hatırlatıcı", "güvenlik", "performans", "özellik", "güncelleme", "düzenleme", "açıklama",
        "örnek", "bölüm", "sayfa", "dosya", "klasör", "yedek", "ekran", "görüntü", "kayıt",
        "fotoğraf", "dakika", "saniye", "hafta", "bugün", "yarın", "pazartesi", "çarşamba",
        "perşembe", "cumartesi", "pazar", "önemli", "gerekli", "öncelik", "aksiyon", "katılımcı",
        "gündem", "müşteri", "hizmet", "kalite", "süreç", "rapor", "analiz", "strateji", "fikir",
        "teşekkür", "merhaba", "günaydın", "tekrar", "kartlar", "kelime", "cümle", "yazım"
    )

    private val coreVocabEn = setOf(
        "meeting", "agenda", "timetable", "schedule", "summary", "flashcard", "template", "project",
        "important", "decision", "action", "priority", "document", "notebook", "reminder", "calendar",
        "student", "lecture", "research", "analysis", "solution", "problem", "feature", "update",
        "review", "checkpoint", "deadline", "milestone", "objective", "question", "answer", "concept"
    )

    // Intentional Turkish reduplications that must NOT be flagged as duplicate words
    private val validReduplications = setOf(
        "yavaş", "adım", "güzel", "tek", "az", "sık", "ara", "zaman", "yer", "gün",
        "ayrı", "büyük", "küçük", "uzun", "kısa", "yeni", "eski", "parça", "satır",
        "madde", "kat", "renk", "çeşit", "türlü", "boş", "dolu", "hızlı", "sessiz"
    )

    private val phraseFixes = listOf(
        Regex("""\b(her)\s+(hangi)\b""", RegexOption.IGNORE_CASE) to ("herhangi" to SpellIssueKind.SPACING),
        Regex("""\b(hiç)\s+(bir)\b""", RegexOption.IGNORE_CASE) to ("hiçbir" to SpellIssueKind.SPACING),
        Regex("""\b(bir)\s+(çok)\b""", RegexOption.IGNORE_CASE) to ("birçok" to SpellIssueKind.SPACING),
        Regex("""\b(bir)\s+(kaç)\b""", RegexOption.IGNORE_CASE) to ("birkaç" to SpellIssueKind.SPACING),
        Regex("""\b(bir)\s+(takım)\b""", RegexOption.IGNORE_CASE) to ("birtakım" to SpellIssueKind.SPACING)
    )

    private val wordRegex = Regex("""[\p{L}][\p{L}'’\-]*""")
    private val skipTokenRegex = Regex("""https?://\S+|\[\[[^\]\n]+]]|`[^`\n]+`|#[\p{L}\p{N}_/]+""")

    private fun stem(word: String, en: Boolean): String {
        val w = word.lowercase(if (en) EN else TR)
        if (en || w.length < 5) return w
        for (suf in trSuffixes) {
            if (w.endsWith(suf) && w.length - suf.length >= 3) {
                return w.dropLast(suf.length)
            }
        }
        return w
    }

    private fun splitSentences(body: String): List<String> {
        val abbrevProtected = body
            .replace(Regex("""\b(Dr|Prof|Doç|Yrd|Av|Müh|vb|vs|ör|bkz|dk|sa|sn|No|Mr|Mrs|Ms|St)\.""", RegexOption.IGNORE_CASE)) {
                "${it.groupValues[1]}\u0000"
            }
            .replace(Regex("""(\d)\.(\d)"""), "$1\u0000$2")

        val out = ArrayList<String>()
        for (rawLine in abbrevProtected.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#") && line.length <= 80) continue
            val clean = line
                .trimStart('•', '-', '*', '☐', '☑', '→', '▸', '>', ' ')
                .replace(" | ", ": ")
                .trim()
            if (clean.length < 12) continue
            val parts = clean.split(Regex("""(?<=[.!?])\s+"""))
            for (p in parts) {
                val restored = p.replace('\u0000', '.').trim()
                if (restored.length >= 12) out.add(restored)
            }
        }
        return out
    }

    fun summarize(title: String, body: String, style: SummaryStyle, en: Boolean): SummaryResult {
        val locale = if (en) EN else TR
        val words = wordRegex.findAll(body).map { it.value }.toList()
        val wordCount = words.size
        val openTasks = body.lines().count { it.trimStart().startsWith("☐ ") }
        val readingMinutes = ceil(wordCount / 190.0).toInt().coerceAtLeast(if (wordCount > 0) 1 else 0)
        val sentences = splitSentences(body)

        if (sentences.isEmpty()) {
            val fallback = body.trim().take(240).ifBlank {
                if (en) "Note is too short to summarize yet." else "Özetlemek için notta yeterli metin yok."
            }
            return SummaryResult(
                text = fallback,
                keywords = emptyList(),
                wordCount = wordCount,
                sentenceCount = 0,
                openTasks = openTasks,
                readingMinutes = readingMinutes
            )
        }

        val stopWords = if (en) enStopWords else trStopWords + enStopWords
        val titleStems = wordRegex.findAll(title)
            .map { stem(it.value, en) }
            .filter { it.length >= 3 && it !in stopWords }
            .toSet()

        // Term frequency across note
        val freq = HashMap<String, Int>()
        val displayForm = HashMap<String, String>()
        for (w in words) {
            val lower = w.lowercase(locale)
            if (lower.length < 3 || lower in stopWords) continue
            val st = stem(lower, en)
            freq[st] = (freq[st] ?: 0) + 1
            if (st !in displayForm || lower.length < displayForm[st]!!.length) {
                displayForm[st] = lower
            }
        }
        val maxFreq = (freq.values.maxOrNull() ?: 1).toFloat()

        val keywords = freq.entries
            .sortedByDescending { it.value }
            .take(6)
            .map { displayForm[it.key] ?: it.key }

        // Score every sentence
        data class ScoredSentence(
            val index: Int,
            val text: String,
            val score: Float,
            val stems: Set<String>
        )

        val scored = sentences.mapIndexed { idx, s ->
            val tokens = wordRegex.findAll(s).map { it.value.lowercase(locale) }.toList()
            val stems = tokens.filter { it.length >= 3 && it !in stopWords }.map { stem(it, en) }.toSet()
            var score = 0f
            for (st in stems) {
                score += (freq[st] ?: 0) / maxFreq
                if (st in titleStems) score += 1.4f
            }
            if (stems.isNotEmpty()) score /= (stems.size.toFloat() * 0.45f + 0.55f)
            // Cue phrase boost
            if (tokens.any { it in cueWords }) score += 0.9f
            // Numeric / concrete info boost
            if (s.any(Char::isDigit)) score += 0.3f
            // Position boost (opening & closing sentences)
            if (idx == 0) score += 0.7f
            if (idx == sentences.lastIndex && sentences.size > 2) score += 0.35f
            // Penalize overly long or very short fragments
            if (s.length > 260) score *= 0.8f
            ScoredSentence(idx, s, score, stems)
        }

        val targetCount = when (style) {
            SummaryStyle.SHORT -> min(3, maxOf(1, ceil(sentences.size * 0.3).toInt()))
            SummaryStyle.BULLETS -> min(5, maxOf(2, ceil(sentences.size * 0.45).toInt()))
            SummaryStyle.DETAILED -> min(6, maxOf(3, ceil(sentences.size * 0.55).toInt()))
        }.coerceAtMost(sentences.size)

        // MMR selection to avoid redundant sentences
        val selected = ArrayList<ScoredSentence>(targetCount)
        val remaining = scored.toMutableList()
        while (selected.size < targetCount && remaining.isNotEmpty()) {
            val best = remaining.maxByOrNull { cand ->
                val maxSim = selected.maxOfOrNull { chosen ->
                    val inter = cand.stems.intersect(chosen.stems).size
                    val union = cand.stems.union(chosen.stems).size
                    if (union == 0) 0f else inter.toFloat() / union.toFloat()
                } ?: 0f
                cand.score - 0.85f * maxSim
            } ?: break
            selected.add(best)
            remaining.remove(best)
        }
        selected.sortBy { it.index }

        val summaryText = when (style) {
            SummaryStyle.SHORT -> selected.joinToString(" ") { it.text }
            SummaryStyle.BULLETS -> selected.joinToString("\n") { "• ${it.text}" }
            SummaryStyle.DETAILED -> buildString {
                if (keywords.isNotEmpty()) {
                    appendLine(
                        if (en) "Keywords: ${keywords.joinToString(", ")}"
                        else "Anahtar Kavramlar: ${keywords.joinToString(", ")}"
                    )
                    appendLine()
                }
                selected.forEach { appendLine("• ${it.text}") }
                val pendingTasks = body.lines().map { it.trim() }.filter { it.startsWith("☐ ") }.take(4)
                if (pendingTasks.isNotEmpty()) {
                    appendLine()
                    appendLine(if (en) "Open Tasks:" else "Açık Görevler:")
                    pendingTasks.forEach { appendLine(it) }
                }
            }.trim()
        }

        return SummaryResult(
            text = summaryText,
            keywords = keywords,
            wordCount = wordCount,
            sentenceCount = sentences.size,
            openTasks = openTasks,
            readingMinutes = readingMinutes
        )
    }

    private fun preserveCase(original: String, replacement: String, locale: Locale): String {
        if (original.isEmpty() || replacement.isEmpty()) return replacement
        // Keep proper-noun capitalization if replacement already starts uppercase (e.g. "Türkçe", "İstanbul")
        if (replacement[0].isUpperCase()) {
            return if (original.all { !it.isLetter() || it.isUpperCase() } && original.length > 1) {
                replacement.uppercase(locale)
            } else {
                replacement
            }
        }
        return when {
            original.length > 1 && original.all { !it.isLetter() || it.isUpperCase() } ->
                replacement.uppercase(locale)
            original[0].isUpperCase() ->
                replacement.replaceFirstChar { it.titlecase(locale) }
            else -> replacement
        }
    }

    private fun isProtectedRange(start: Int, end: Int, protectedRanges: List<IntRange>): Boolean =
        protectedRanges.any { start <= it.last && end > it.first }

    private fun damerauLevenshteinMax1(a: String, b: String): Boolean {
        val lenA = a.length
        val lenB = b.length
        if (kotlin.math.abs(lenA - lenB) > 1) return false
        if (a == b) return false
        var i = 0
        var j = 0
        var edits = 0
        while (i < lenA && j < lenB) {
            if (a[i] == b[j]) {
                i++
                j++
            } else {
                edits++
                if (edits > 1) return false
                if (lenA == lenB) {
                    // Check adjacent transposition
                    if (i + 1 < lenA && a[i] == b[j + 1] && a[i + 1] == b[j]) {
                        i += 2
                        j += 2
                    } else {
                        i++
                        j++
                    }
                } else if (lenA > lenB) {
                    i++
                } else {
                    j++
                }
            }
        }
        if (i < lenA || j < lenB) edits++
        return edits == 1
    }

    fun checkSpelling(text: String, en: Boolean): List<SpellIssue> {
        if (text.isBlank()) return emptyList()
        val locale = if (en) EN else TR
        val issues = ArrayList<SpellIssue>()
        val protectedRanges = skipTokenRegex.findAll(text).map { it.range }.toList()
        val directMap = if (en) enDirectFixes + trDirectFixes else trDirectFixes + enDirectFixes
        val vocab = if (en) coreVocabEn else coreVocabTr

        // 1. Multi-word phrase fixes (Turkish compound words)
        if (!en) {
            for ((regex, fixPair) in phraseFixes) {
                regex.findAll(text).forEach { m ->
                    if (!isProtectedRange(m.range.first, m.range.last + 1, protectedRanges)) {
                        val fixed = preserveCase(m.value, fixPair.first, locale)
                        if (fixed != m.value) {
                            issues.add(
                                SpellIssue(
                                    start = m.range.first,
                                    end = m.range.last + 1,
                                    original = m.value,
                                    suggestion = fixed,
                                    kind = fixPair.second,
                                    reasonTr = "Bitişik yazılmalı",
                                    reasonEn = "Should be written as one word"
                                )
                            )
                        }
                    }
                }
            }
        }

        // 2. Word-level dictionary + fuzzy distance-1 check
        var prevWord: String? = null
        var prevRangeEnd = -1
        wordRegex.findAll(text).forEach { match ->
            val start = match.range.first
            val end = match.range.last + 1
            val word = match.value
            if (isProtectedRange(start, end, protectedRanges)) {
                prevWord = null
                return@forEach
            }
            val lower = word.lowercase(locale)

            // Duplicate consecutive word check (skip valid Turkish reduplications)
            if (prevWord != null &&
                prevWord == lower &&
                lower.length >= 2 &&
                lower !in validReduplications &&
                text.substring(prevRangeEnd, start).all { it == ' ' }
            ) {
                issues.add(
                    SpellIssue(
                        start = prevRangeEnd,
                        end = end,
                        original = text.substring(prevRangeEnd, end),
                        suggestion = "",
                        kind = SpellIssueKind.DUPLICATE,
                        reasonTr = "Yinelenen kelime: \"$word\"",
                        reasonEn = "Repeated word: \"$word\""
                    )
                )
                prevWord = lower
                prevRangeEnd = end
                return@forEach
            }
            prevWord = lower
            prevRangeEnd = end

            val direct = directMap[lower]
            if (direct != null) {
                val fixed = preserveCase(word, direct.first, locale)
                if (fixed != word) {
                    val (rTr, rEn) = when (direct.second) {
                        SpellIssueKind.DIACRITIC -> "Türkçe karakter düzeltmesi" to "Turkish character fix"
                        SpellIssueKind.SPACING -> "Ayrı / bitişik yazım" to "Word spacing fix"
                        else -> "Yazım düzeltmesi" to "Spelling fix"
                    }
                    issues.add(SpellIssue(start, end, word, fixed, direct.second, rTr, rEn))
                }
                return@forEach
            }

            // Fuzzy distance-1 check for medium/long lowercase words (avoids proper nouns & short words)
            if (word.length >= 5 && !word[0].isUpperCase() && lower !in vocab && !word.contains('\'') && !word.contains('-')) {
                val candidate = vocab.firstOrNull { target -> damerauLevenshteinMax1(lower, target) }
                if (candidate != null) {
                    val fixed = preserveCase(word, candidate, locale)
                    issues.add(
                        SpellIssue(
                            start = start,
                            end = end,
                            original = word,
                            suggestion = fixed,
                            kind = SpellIssueKind.SPELLING,
                            reasonTr = "Olası harf hatası",
                            reasonEn = "Possible typo"
                        )
                    )
                }
            }
        }

        // 3. Multiple spaces (inline, not indentation)
        Regex("""(?<=[^\s]) {2,}(?=[^\s])""").findAll(text).forEach { m ->
            if (!isProtectedRange(m.range.first, m.range.last + 1, protectedRanges)) {
                issues.add(
                    SpellIssue(
                        start = m.range.first,
                        end = m.range.last + 1,
                        original = m.value,
                        suggestion = " ",
                        kind = SpellIssueKind.SPACING,
                        reasonTr = "Fazla boşluk",
                        reasonEn = "Extra spaces"
                    )
                )
            }
        }

        // 4. Space before punctuation (e.g. "merhaba ,")
        Regex(""" +([,.;!?])""").findAll(text).forEach { m ->
            if (!isProtectedRange(m.range.first, m.range.last + 1, protectedRanges)) {
                issues.add(
                    SpellIssue(
                        start = m.range.first,
                        end = m.range.last + 1,
                        original = m.value,
                        suggestion = m.groupValues[1],
                        kind = SpellIssueKind.SPACING,
                        reasonTr = "Noktalama öncesi fazla boşluk",
                        reasonEn = "Space before punctuation"
                    )
                )
            }
        }

        // 5. Missing space after comma / semicolon between letters (ignores numbers like 3,5)
        Regex("""([\p{L}])([,;])([\p{L}])""").findAll(text).forEach { m ->
            if (!isProtectedRange(m.range.first, m.range.last + 1, protectedRanges)) {
                issues.add(
                    SpellIssue(
                        start = m.range.first,
                        end = m.range.last + 1,
                        original = m.value,
                        suggestion = "${m.groupValues[1]}${m.groupValues[2]} ${m.groupValues[3]}",
                        kind = SpellIssueKind.SPACING,
                        reasonTr = "Noktalamadan sonra boşluk eksik",
                        reasonEn = "Missing space after punctuation"
                    )
                )
            }
        }

        // 6. Lowercase letter right after sentence-ending punctuation
        Regex("""([.!?]\s+)([\p{Ll}])""").findAll(text).forEach { m ->
            val letterStart = m.range.last
            if (!isProtectedRange(letterStart, letterStart + 1, protectedRanges)) {
                val ch = m.groupValues[2]
                val upper = ch.uppercase(locale)
                if (upper != ch) {
                    issues.add(
                        SpellIssue(
                            start = letterStart,
                            end = letterStart + 1,
                            original = ch,
                            suggestion = upper,
                            kind = SpellIssueKind.CAPITALIZATION,
                            reasonTr = "Cümle başı büyük harf olmalı",
                            reasonEn = "Sentence should start with uppercase"
                        )
                    )
                }
            }
        }

        // Deduplicate overlapping spans (keep earliest / highest priority)
        val sorted = issues.sortedWith(compareBy<SpellIssue> { it.start }.thenByDescending { it.end - it.start })
        val nonOverlapping = ArrayList<SpellIssue>(sorted.size)
        var lastEnd = -1
        for (item in sorted) {
            if (item.start >= lastEnd) {
                nonOverlapping.add(item)
                lastEnd = item.end
            }
        }
        return nonOverlapping
    }

    fun applyCorrections(text: String, issues: List<SpellIssue>): String {
        if (issues.isEmpty()) return text
        val sorted = issues.sortedByDescending { it.start }
        val sb = StringBuilder(text)
        var minStart = Int.MAX_VALUE
        for (issue in sorted) {
            if (issue.end <= minStart && issue.start >= 0 && issue.end <= sb.length) {
                sb.replace(issue.start, issue.end, issue.suggestion)
                minStart = issue.start
            }
        }
        return sb.toString()
    }
}

@Composable
fun Library.OfflineAiControls(
    note: Note,
    readOnly: Boolean,
    change: (Note) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Action(
        icon = Icons.Rounded.AutoAwesome,
        hint = t("Çevrimdışı YZ (Özet & Yazım)", "Offline AI (Summarize & Spell)"),
        tint = Gold
    ) {
        open = true
    }
    if (open) {
        OfflineAiDialog(
            note = note,
            readOnly = readOnly,
            change = change,
            onDismiss = { open = false }
        )
    }
}

@Composable
fun Library.OfflineAiDialog(
    note: Note,
    readOnly: Boolean,
    change: (Note) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableIntStateOf(0) } // 0: Summarize, 1: Spellcheck
    var style by remember { mutableStateOf(SummaryStyle.BULLETS) }

    val summary = remember(note.title, note.body, style, en) {
        OfflineAi.summarize(note.title, note.body, style, en)
    }
    val issues = remember(note.body, en) {
        OfflineAi.checkSpelling(note.body, en)
    }

    fun copyToClipboard(content: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("SparkNote", content))
        toast(t("Özet panoya kopyalandı", "Summary copied to clipboard"))
    }

    fun issueTag(kind: SpellIssueKind): String = when (kind) {
        SpellIssueKind.SPELLING -> t("Yazım", "Spelling")
        SpellIssueKind.DIACRITIC -> t("Türkçe Karakter", "Diacritic")
        SpellIssueKind.SPACING -> t("Boşluk", "Spacing")
        SpellIssueKind.DUPLICATE -> t("Tekrar", "Duplicate")
        SpellIssueKind.CAPITALIZATION -> t("Büyük Harf", "Case")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .clip(Round)
                    .background(CardBg)
                    .border(1.dp, Line, Round)
                    .padding(16.dp)
            ) {
                // Header
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = Gold, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            t("Çevrimdışı YZ Araçları", "Offline AI Tools"),
                            style = Heading.copy(fontSize = 18.sp, lineHeight = 22.sp),
                            color = Paper
                        )
                        Text(
                            t(
                                "Model indirmeden cihaz içinde çalışır",
                                "100% on-device · No downloads required"
                            ),
                            style = Small,
                            color = Meta
                        )
                    }
                    Action(Icons.Rounded.Close, t("Kapat", "Close"), Meta, onDismiss)
                }

                Spacer(Modifier.height(12.dp))

                // Mode tabs
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (tab == 0) Gold else Lift)
                            .clickable { tab = 0 }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Summarize, null, tint = if (tab == 0) Ink else Paper, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            t("Özetle", "Summarize"),
                            style = Small.copy(fontWeight = FontWeight.Bold),
                            color = if (tab == 0) Ink else Paper
                        )
                    }
                    Row(
                        Modifier
                            .weight(1f)
                            .clip(CircleShape)
                            .background(if (tab == 1) Gold else Lift)
                            .clickable { tab = 1 }
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Spellcheck, null, tint = if (tab == 1) Ink else Paper, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            t("Yazım (${issues.size})", "Spell (${issues.size})"),
                            style = Small.copy(fontWeight = FontWeight.Bold),
                            color = if (tab == 1) Ink else Paper
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                if (tab == 0) {
                    // Summary stats strip
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Lift)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            t("${summary.wordCount} kelime", "${summary.wordCount} words"),
                            style = Small,
                            color = Paper
                        )
                        Text(
                            t("${summary.sentenceCount} cümle", "${summary.sentenceCount} sentences"),
                            style = Small,
                            color = Meta
                        )
                        Text(
                            t("~${summary.readingMinutes} dk okuma", "~${summary.readingMinutes} min read"),
                            style = Small,
                            color = Gold
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Style chips
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val styles = listOf(
                            SummaryStyle.SHORT to t("Kısa Özet", "Short"),
                            SummaryStyle.BULLETS to t("Madde Madde", "Bullets"),
                            SummaryStyle.DETAILED to t("Detaylı + Görevler", "Detailed + Tasks")
                        )
                        styles.forEach { (st, lbl) ->
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .background(if (style == st) Gold else Lift)
                                    .clickable { style = st }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    lbl,
                                    style = Small.copy(fontWeight = FontWeight.Bold),
                                    color = if (style == st) Ink else Paper
                                )
                            }
                        }
                    }

                    if (summary.keywords.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            summary.keywords.forEach { kw ->
                                Box(
                                    Modifier
                                        .clip(CircleShape)
                                        .background(Gold.copy(alpha = 0.12f))
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                ) {
                                    Text("#$kw", style = Small, color = Gold)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Preview
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 230.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Ink)
                            .border(1.dp, Line, RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    ) {
                        Text(
                            summary.text,
                            style = Body.copy(fontSize = 14.sp, lineHeight = 21.sp),
                            color = Paper
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    if (!readOnly && summary.sentenceCount > 0) {
                        val header = t("## Özet", "## Summary")
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    val block = "$header\n${summary.text}\n\n${note.body.trimStart()}"
                                    change(note.copy(body = block))
                                    toast(t("Özet notun başına eklendi", "Summary inserted at top"))
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Text(t("Başa Ekle", "Insert Top"), fontWeight = FontWeight.Bold, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    val block = "${note.body.trimEnd()}\n\n$header\n${summary.text}"
                                    change(note.copy(body = block))
                                    toast(t("Özet notun sonuna eklendi", "Summary appended"))
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f).height(44.dp),
                                shape = CircleShape
                            ) {
                                Text(t("Sona Ekle", "Append"), color = Paper, maxLines = 1)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { copyToClipboard(summary.text) }) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = Gold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(t("Kopyala", "Copy"), color = Gold)
                        }
                    }
                } else {
                    // Spelling & Grammar tab
                    if (issues.isEmpty()) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Ink)
                                .border(1.dp, Gold.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = Gold, modifier = Modifier.size(40.dp))
                            Spacer(Modifier.height(10.dp))
                            Text(
                                t("Yazım hatası bulunamadı!", "No spelling issues found!"),
                                style = Body.copy(fontWeight = FontWeight.Bold),
                                color = Paper
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                t(
                                    "Türkçe karakterler, noktalama, boşluklar ve yaygın yazım kuralları kontrol edildi.",
                                    "Checked common typos, Turkish diacritics, punctuation, spacing, and capitalization."
                                ),
                                style = Small,
                                color = Meta
                            )
                        }
                    } else {
                        LazyColumn(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(issues, key = { idx, it -> "${it.start}_${it.end}_$idx" }) { _, issue ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Lift)
                                        .border(1.dp, Line, RoundedCornerShape(12.dp))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                issue.original.ifEmpty { "␣" },
                                                style = Body.copy(
                                                    fontSize = 14.sp,
                                                    textDecoration = TextDecoration.LineThrough
                                                ),
                                                color = Danger,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text("  →  ", style = Small, color = Meta)
                                            Text(
                                                issue.suggestion.ifEmpty { t("(sil)", "(remove)") },
                                                style = Body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                                                color = Gold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            "${issueTag(issue.kind)}  ·  ${if (en) issue.reasonEn else issue.reasonTr}",
                                            style = Small,
                                            color = Meta
                                        )
                                    }
                                    if (!readOnly) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            Modifier
                                                .clip(CircleShape)
                                                .background(Gold.copy(alpha = 0.16f))
                                                .clickable {
                                                    val fixed = OfflineAi.applyCorrections(note.body, listOf(issue))
                                                    change(note.copy(body = fixed))
                                                }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(Icons.Rounded.Check, t("Düzelt", "Fix"), tint = Gold, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }

                        if (!readOnly) {
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    val fixed = OfflineAi.applyCorrections(note.body, issues)
                                    change(note.copy(body = fixed))
                                    toast(t("${issues.size} düzeltme uygulandı", "Applied ${issues.size} fixes"))
                                },
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    t("Tümünü Düzelt (${issues.size})", "Fix All (${issues.size})"),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = Line)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) {
                        Text(t("Kapat", "Close"), color = Paper)
                    }
                }
            }
        }
    }
}
