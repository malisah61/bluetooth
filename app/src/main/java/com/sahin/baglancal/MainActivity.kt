package com.sahin.baglancal

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import java.util.Locale
import kotlin.concurrent.thread

private val Zemin = Color(0xFF17191C)
private val Kart = Color(0xFF212428)
private val Kehribar = Color(0xFFFFB347)
private val Yazi = Color(0xFFF1EEE8)
private val Soluk = Color(0xFFA9ABAE)

class MainActivity : ComponentActivity() {
    /** Her artışta ekran ayarları yeniden okur. */
    private var surum by mutableIntStateOf(0)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        CalarServis.kanallar(this)
        if (b == null) { paylasilan(intent); onayDondu(intent) }
        setContent {
            MaterialTheme(darkColorScheme(primary = Kehribar, onPrimary = Zemin, background = Zemin, surface = Kart,
                surfaceContainerHigh = Kart, onSurface = Yazi, onBackground = Yazi, onSurfaceVariant = Soluk,
                outline = Color(0xFF5B5F65), surfaceVariant = Color(0xFF34383D), secondaryContainer = Color(0xFF4A3A22))) {
                Surface(color = Zemin, modifier = Modifier.fillMaxSize()) { Ekran(this, surum) { surum++ } }
            }
        }
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        paylasilan(i)
        onayDondu(i)
    }

    override fun onResume() {
        super.onResume()
        EvTakibi.kur(this)
        RadyoBekci.ayarla(this)
        surum++
    }

    private fun paylasilan(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND) i.getStringExtra(Intent.EXTRA_TEXT)?.let { muzikEkle(it) }
    }

    var resmiDurum by mutableStateOf("")
    var resmiSurer by mutableStateOf(false)

    /** Önce Spotify'ın kendi onay penceresi denenir; olmazsa onay tarayıcıda alınır. */
    fun resmiBaglan(tarayici: Boolean) {
        val ayar = Ayar(this)
        val kimlik = ayar.kimlik
        resmiSurer = true
        resmiDurum = "Bağlanılıyor. Spotify onay isterse kabul et."
        thread {
            val s = Resmi.baglan(this, kimlik, true, 60)
            s.uzak?.let { Resmi.kapat(it) }
            ayar.resmi = s.uzak != null
            ayar.not(if (s.uzak != null) "Spotify'a bağlanıldı" else "Spotify'a bağlanılamadı: ${s.hata}")
            runOnUiThread {
                resmiSurer = false
                surum++
                if (s.uzak != null) { resmiDurum = "Bağlandı. Artık seçtiğin liste arka planda başlar."; soyle("Spotify'a bağlandı") }
                else if (s.onaysiz && tarayici) {
                    resmiDurum = "Tarayıcıda açılan Spotify sayfasında onay ver, sonra buraya döneceksin."
                    ayar.onayDurumu = java.util.UUID.randomUUID().toString()
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Resmi.onayAdresi(kimlik, ayar.onayDurumu))) }
                        .onFailure { resmiDurum = "Tarayıcı açılamadı" }
                } else resmiDurum = "Olmadı: ${s.hata}"
            }
        }
    }

    private fun onayDondu(i: Intent?) {
        val u = i?.data?.takeIf { it.scheme == "baglancal" } ?: return
        val ayar = Ayar(this)
        val beklenen = ayar.onayDurumu
        if (beklenen.isEmpty() || u.getQueryParameter("state") != beklenen) return
        ayar.onayDurumu = ""
        val hata = u.getQueryParameter("error")
        if (hata != null) {
            resmiDurum = "Spotify onayı verilmedi: $hata"
            ayar.not(resmiDurum)
        } else resmiBaglan(false)
    }

    fun muzikEkle(metin: String) {
        soyle("Müzik ekleniyor")
        thread {
            val m = Baglanti.coz(metin)
            if (m != null) Ayar(this).muzikEkle(m)
            runOnUiThread {
                soyle(if (m != null) "Eklendi: ${m.ad}" else "Bu bir Spotify bağlantısı değil")
                surum++
            }
        }
    }

    fun soyle(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    fun ac(eylem: String, paketle: Boolean = true) {
        val i = Intent(eylem)
        if (paketle) i.data = Uri.parse("package:$packageName")
        runCatching { startActivity(i) }.onFailure { soyle("Bu ayar ekranı telefonda açılamadı") }
    }
}

@Composable
private fun Ekran(a: MainActivity, surum: Int, yenile: () -> Unit) {
    val ayar = remember { Ayar(a) }
    var cihazSec by remember { mutableStateOf(false) }
    var baglantiYaz by remember { mutableStateOf(false) }
    var resmiKur by remember { mutableStateOf(false) }
    var adresYaz by remember { mutableStateOf(false) }

    // Servis arka planda günlüğe yazdıkça ekran da güncellensin
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1500); yenile() } }

    val izinIste = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { s ->
        if (s.values.any { !it }) a.soyle("İzin verilmedi. Uygulama bilgisi ekranından açabilirsin.")
        EvTakibi.kur(a); yenile()
    }
    fun btIste() = izinIste.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT))
    fun konumIste() {
        if (!izin(a, Manifest.permission.ACCESS_FINE_LOCATION))
            izinIste.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        else if (Build.VERSION.SDK_INT >= 29) izinIste.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
    }

    Icerik(a, ayar, surum, yenile, ::btIste, ::konumIste, { cihazSec = true }, { baglantiYaz = true }, { adresYaz = true }, { resmiKur = true })

    if (resmiKur) ResmiPenceresi(a, ayar) { resmiKur = false; yenile() }
    if (cihazSec) CihazPenceresi(a, ayar) { cihazSec = false; yenile() }
    if (baglantiYaz) YaziPenceresi("Spotify bağlantısı", "Spotify'da Paylaş, Bağlantıyı kopyala de ve buraya yapıştır.", "Ekle",
        { baglantiYaz = false }) { a.muzikEkle(it) }
    if (adresYaz) YaziPenceresi("Ev adresi", "Mahalle, sokak ve ilçe yaz. Koordinat da olur: 41.01, 28.97", "Kaydet",
        { adresYaz = false }) { adresBul(a, it, yenile) }
}

@Composable
private fun Icerik(
    a: MainActivity, ayar: Ayar, surum: Int, yenile: () -> Unit, btIste: () -> Unit, konumIste: () -> Unit,
    cihazSec: () -> Unit, baglantiYaz: () -> Unit, adresYaz: () -> Unit, resmiKur: () -> Unit,
) {
    val muzikler = remember(surum) { ayar.muzikler }
    val cihazlar = remember(surum) { ayar.cihazlar }
    val ev = remember(surum) { ayar.ev }
    val secili = muzikler.firstOrNull { it.uri == ayar.seciliUri } ?: muzikler.firstOrNull()
    val bt = btIzni(a)
    val erisim = erisimVar(a)
    val ustte = Settings.canDrawOverlays(a)
    val konum = arkaKonumIzni(a)
    val pil = a.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(a.packageName)

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Radyo göstergesi: ne olacağını tek bakışta söyler
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Kehribar).padding(20.dp)) {
            val eksik = when {
                cihazlar.isEmpty() -> "Radyonu seç"
                muzikler.isEmpty() -> "Çalınacak müziği ekle"
                !bt || !erisim || (ayar.oneGel && !ustte) -> "Aşağıdan izinleri ver"
                !ayar.calAcik -> "Otomatik çalma kapalı"
                else -> null
            }
            Text(eksik ?: if (ayar.rastgele && muzikler.size > 1) "Listenden rastgele biri" else secili!!.ad,
                color = Zemin, fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(if (eksik == null) cihazlar.joinToString(" veya ") { it.ad } + " bağlanınca çalacak"
                else "Hazır olunca burada ne çalacağını göreceksin", color = Zemin, fontSize = 15.sp)
        }

        Bolum("Bağlanınca çal", ayar.calAcik, { ayar.calAcik = it; yenile() }) {
            Satir("Radyo", if (cihazlar.isEmpty()) "Seçilmedi" else cihazlar.joinToString { it.ad }, "Seç") {
                if (bt) cihazSec() else btIste()
            }
            Anahtar("Radyo açılınca kendiliğinden bağlan", "Bluetooth açıkken radyoyu arar", ayar.kendiBaglan) {
                ayar.kendiBaglan = it; RadyoBekci.ayarla(a); yenile()
            }
            if (cihazlar.isNotEmpty()) OutlinedButton({
                if (!bt) btIste() else {
                    a.soyle("Radyo aranıyor")
                    thread {
                        Bt.degistir(a, true)
                        val s = RadyoBagla(a).dene(elle = true)
                        a.runOnUiThread {
                            a.soyle(when (s) {
                                RadyoBagla.Sonuc.BAGLI -> "Bağlı"
                                RadyoBagla.Sonuc.YOK -> "Radyo bulunamadı. Açık ve Bluetooth modunda mı?"
                                RadyoBagla.Sonuc.OLMADI -> "Radyo açık ama bağlanmadı"
                                RadyoBagla.Sonuc.UYGUNSUZ -> "Şu anda denenemiyor, biraz sonra yine dene"
                            })
                            yenile()
                        }
                    }
                }
            }, Modifier.fillMaxWidth()) { Text("Radyoya şimdi bağlan") }
            HorizontalDivider(color = Color(0xFF34383D))
            if (muzikler.isEmpty())
                Text("Spotify'da bir çalma listesi aç, Paylaş menüsünden Bağlan Çal'ı seç.", color = Soluk, fontSize = 15.sp,
                    modifier = Modifier.padding(vertical = 4.dp))
            muzikler.forEach { m ->
                Row(Modifier.fillMaxWidth().clickable { ayar.seciliUri = m.uri; yenile() }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(m.uri == secili?.uri, { ayar.seciliUri = m.uri; yenile() }, enabled = !ayar.rastgele)
                    Column(Modifier.weight(1f)) {
                        Text(m.ad, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(Baglanti.turAdi(m.uri), color = Soluk, fontSize = 13.sp)
                    }
                    TextButton({ ayar.muzikler = muzikler - m; yenile() }) { Text("Sil", color = Soluk) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({
                    val i = a.packageManager.getLaunchIntentForPackage(Calar.SPOTIFY)
                    if (i != null) a.startActivity(i) else a.soyle("Spotify telefonda kurulu değil")
                }) { Text("Spotify'ı aç") }
                OutlinedButton(baglantiYaz) { Text("Bağlantı yapıştır") }
            }
            if (muzikler.size > 1) Anahtar("Her seferinde rastgele biri", null, ayar.rastgele) { ayar.rastgele = it; yenile() }
            var ses by remember { mutableFloatStateOf(ayar.ses.toFloat()) }
            Column {
                Text(if (ses < 1f) "Ses: telefondaki gibi kalsın" else "Ses: yüzde ${ses.toInt()}", fontSize = 16.sp)
                Slider(ses, { ses = it }, valueRange = 0f..100f, steps = 9, onValueChangeFinished = { ayar.ses = ses.toInt() })
            }
            Anahtar("Spotify ekrana gelebilir", "Kapalıyken yalnızca arka planda başlatılır", ayar.oneGel) { ayar.oneGel = it; ayar.tutan = ""; yenile() }
            Button({ if (muzikler.isEmpty()) a.soyle("Önce müzik ekle") else CalarServis.baslat(a, null) }, Modifier.fillMaxWidth()) {
                Text("Şimdi dene")
            }
        }

        Bolum("Kilitliyken tam bu listeyi çal", null, {}) {
            Text(if (ayar.resmi) "Spotify'a bağlı. Seçtiğin liste ekran açılmadan başlar."
                else "Bağlanmadan arka planda yalnızca Spotify'da en son kalan müzik sürdürülebilir. " +
                    "Bir kez bağlarsan seçtiğin liste çalar. Spotify Premium gerekir.",
                color = Soluk, fontSize = 15.sp, lineHeight = 21.sp)
            OutlinedButton(resmiKur, Modifier.fillMaxWidth()) { Text(if (ayar.resmi) "Bağlantıyı yenile" else "Spotify'a bağla") }
        }

        Bolum("Eve gelince Bluetooth'u aç", ayar.evAcik, { ayar.evAcik = it; EvTakibi.kur(a); yenile() }) {
            Text(if (ev == null) "Ev konumu kayıtlı değil" else "Ev kayıtlı: %.5f, %.5f".format(Locale.US, ev.enlem, ev.boylam),
                color = if (ev == null) Kehribar else Soluk, fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({
                    if (izin(a, Manifest.permission.ACCESS_FINE_LOCATION)) buradayim(a, yenile) else konumIste()
                }) { Text("Şu an evdeyim") }
                OutlinedButton(adresYaz) { Text("Adres yaz") }
            }
            var cap by remember { mutableFloatStateOf(ayar.yaricap.toFloat()) }
            Column {
                Text("Eve ${cap.toInt()} metre kala", fontSize = 16.sp)
                Slider(cap, { cap = it }, valueRange = 100f..500f, steps = 7,
                    onValueChangeFinished = { ayar.yaricap = cap.toInt(); EvTakibi.kur(a) })
            }
            Anahtar("Evden çıkınca kapat", "Araba ya da kulaklık bağlıysa açık kalır", ayar.cikincaKapat) { ayar.cikincaKapat = it; yenile() }
            OutlinedButton({
                if (!bt) btIste() else thread {
                    val t = Bt.degistir(a, true)
                    a.runOnUiThread { a.soyle(if (t) "Bluetooth açık" else "Bluetooth açılamadı"); yenile() }
                }
            }, Modifier.fillMaxWidth()) { Text("Bluetooth açmayı dene") }
        }

        Bolum("İzinler", null, {}) {
            Izin("Yakındaki cihazlar", "Radyonun bağlandığını görmek için", bt, btIste)
            Izin("Bildirim erişimi", "Spotify'a arka planda çal demek için. Bildirimlerin okunmaz.", erisim) {
                a.ac("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", false)
            }
            if (ayar.oneGel) {
            Izin("Üstte gösterme", "Gerekirse Spotify'ı kendiliğinden açmak için", ustte) { a.ac(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }
            Izin("Düğmeye basma", "Spotify komutu dinlemezse listedeki Çal düğmesine basmak için. Yüklü uygulamalar bölümünde.", dugmeIzni(a)) {
                a.ac(Settings.ACTION_ACCESSIBILITY_SETTINGS, false)
            }
            }
            Izin("Konum: her zaman", "Uygulama kapalıyken eve geldiğini anlamak için", konum, konumIste)
            @SuppressLint("BatteryLife")
            Izin("Pil kısıtlaması yok", "Android uygulamayı uyutmasın diye", pil) { a.ac(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) }
            if (!erisim || (ayar.oneGel && (!ustte || !dugmeIzni(a)))) {
                Text("Android \"kısıtlanmış ayar\" derse: Uygulama bilgisi ekranında sağ üstteki üç noktaya dokun, " +
                    "\"Kısıtlanmış ayarlara izin ver\" de, sonra yeniden dene.", color = Soluk, fontSize = 14.sp, lineHeight = 20.sp)
                TextButton({ a.ac(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }) { Text("Uygulama bilgisini aç") }
            }
        }

        val gunluk = ayar.gunluk
        if (gunluk.isNotEmpty()) Bolum("Son olanlar", null, {}) {
            gunluk.take(12).forEach { Text(it, color = Soluk, fontSize = 14.sp, lineHeight = 19.sp) }
            OutlinedButton({ taniKopyala(a) }, Modifier.fillMaxWidth()) { Text("Tanı raporunu kopyala") }
        }
    }
}

@Composable
private fun Bolum(baslik: String, acik: Boolean?, degis: (Boolean) -> Unit, icerik: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Kart).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(baslik, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (acik != null) Switch(acik, degis)
        }
        if (acik != false) icerik()
    }
}

@Composable
private fun Satir(ad: String, deger: String, dugme: String, bas: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(ad, fontSize = 16.sp)
            Text(deger, color = Soluk, fontSize = 14.sp)
        }
        TextButton(bas) { Text(dugme) }
    }
}

@Composable
private fun Anahtar(ad: String, not: String?, acik: Boolean, degis: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(ad, fontSize = 16.sp)
            if (not != null) Text(not, color = Soluk, fontSize = 13.sp)
        }
        Switch(acik, degis)
    }
}

@Composable
private fun Izin(ad: String, neden: String, var_: Boolean, ver: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(ad, fontSize = 16.sp)
            Text(neden, color = Soluk, fontSize = 13.sp)
        }
        if (var_) Text("Tamam", color = Soluk, fontSize = 14.sp) else Button(ver) { Text("Ver") }
    }
}

@Composable
private fun CihazPenceresi(a: MainActivity, ayar: Ayar, kapat: () -> Unit) {
    var secim by remember { mutableStateOf(ayar.cihazlar) }
    var liste by remember { mutableStateOf((Bt.eslesmis(a) + ayar.cihazlar).distinctBy { it.adres }) }
    LaunchedEffect(Unit) {
        // Bluetooth kapalıyken eşleşmiş cihazlar görünmez
        if (Bt.adaptor(a)?.isEnabled == false) thread {
            Bt.degistir(a, true)
            val l = (Bt.eslesmis(a) + ayar.cihazlar).distinctBy { it.adres }
            a.runOnUiThread { liste = l }
        }
    }
    AlertDialog(kapat, confirmButton = { TextButton({ ayar.cihazlar = secim; RadyoBekci.ayarla(a); kapat() }) { Text("Tamam") } },
        title = { Text("Hangi cihaz bağlanınca?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (liste.isEmpty()) Text("Eşleşmiş cihaz yok. Radyoyu önce telefonun Bluetooth ayarlarından bir kez eşleştir.")
                liste.forEach { c ->
                    val var_ = secim.any { it.adres == c.adres }
                    val degis = { secim = if (var_) secim.filter { it.adres != c.adres } else secim + c }
                    Row(Modifier.fillMaxWidth().clickable { degis() }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(var_, { degis() })
                        Text(c.ad, fontSize = 16.sp)
                    }
                }
            }
        })
}

@Composable
private fun YaziPenceresi(baslik: String, not: String, dugme: String, kapat: () -> Unit, tamam: (String) -> Unit) {
    var s by remember { mutableStateOf("") }
    AlertDialog(kapat, title = { Text(baslik) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { Text(not); OutlinedTextField(s, { s = it }, maxLines = 3) } },
        confirmButton = { TextButton({ if (s.isNotBlank()) tamam(s.trim()); kapat() }) { Text(dugme) } },
        dismissButton = { TextButton(kapat) { Text("Vazgeç") } })
}

private fun evKaydet(a: MainActivity, ev: Ev, mesaj: String, yenile: () -> Unit) {
    Ayar(a).ev = ev
    a.soyle(mesaj)
    EvTakibi.kur(a) { yenile() }
    yenile()
}

@SuppressLint("MissingPermission")
private fun buradayim(a: MainActivity, yenile: () -> Unit) {
    a.soyle("Konum alınıyor")
    LocationServices.getFusedLocationProviderClient(a as Activity)
        .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
        .addOnSuccessListener { k ->
            if (k == null) a.soyle("Konum alınamadı. Telefonun konumu açık mı?")
            else evKaydet(a, Ev(k.latitude, k.longitude), "Ev konumu kaydedildi (${k.accuracy.toInt()} metre hassasiyet)", yenile)
        }
        .addOnFailureListener { a.soyle("Konum alınamadı. Telefonun konumu açık mı?") }
}

private fun adresBul(a: MainActivity, metin: String, yenile: () -> Unit) {
    Regex("(-?\\d{1,2}\\.\\d+)\\s*,\\s*(-?\\d{1,3}\\.\\d+)").find(metin)?.let {
        return evKaydet(a, Ev(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()), "Ev konumu kaydedildi", yenile)
    }
    thread {
        @Suppress("DEPRECATION")
        val r = runCatching { Geocoder(a, Locale("tr")).getFromLocationName(metin, 1)?.firstOrNull() }.getOrNull()
        a.runOnUiThread {
            if (r == null) a.soyle("Adres bulunamadı")
            else evKaydet(a, Ev(r.latitude, r.longitude), "Ev: ${r.getAddressLine(0) ?: metin}", yenile)
        }
    }
}

fun dugmeIzni(a: android.content.Context) =
    Settings.Secure.getString(a.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        ?.contains(a.packageName + "/") == true

/** Ev konumu ve cihaz adresi rapora girmez. */
private fun taniKopyala(a: MainActivity) {
    val sp = runCatching { a.packageManager.getPackageInfo(Calar.SPOTIFY, 0).versionName }.getOrNull()
    val ben = a.packageManager.getPackageInfo(a.packageName, 0).versionName
    val ayar = Ayar(a)
    val r = "Bağlan Çal $ben, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}, Spotify $sp\n" +
        "Öne gelebilir: ${ayar.oneGel}, resmî bağlantı: ${ayar.resmi}\n" +
        "Son deneme:\n${ayar.tani}\n\nRadyo:\n${ayar.radyoTani}\n\nSon olanlar:\n" + ayar.gunluk.take(8).joinToString("\n")
    a.getSystemService(android.content.ClipboardManager::class.java)
        .setPrimaryClip(android.content.ClipData.newPlainText("Tanı", r))
    a.soyle("Kopyalandı, sohbete yapıştırabilirsin")
}

private fun kopyala(a: MainActivity, ad: String, s: String) {
    a.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText(ad, s))
    a.soyle("$ad kopyalandı")
}

@Composable
private fun ResmiPenceresi(a: MainActivity, ayar: Ayar, kapat: () -> Unit) {
    var kimlik by remember { mutableStateOf(ayar.kimlik) }
    val surer = a.resmiSurer
    AlertDialog({ if (!surer) kapat() }, title = { Text("Spotify'a bağla") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("1. Spotify geliştirici sayfasını aç, kendi hesabınla gir ve Create app'e bas.")
                OutlinedButton({
                    runCatching { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://developer.spotify.com/dashboard/create"))) }
                }) { Text("Sayfayı aç") }
                Text("2. Ad ve açıklamaya istediğini yaz. Redirect URI'yi yapıştırıp yanındaki Add'e bas. " +
                    "Android package ve SHA1 kutuları varsa onları da doldurup Add'e bas, sonra kaydet.")
                listOf("Redirect URI" to Resmi.DONUS, "Android package" to Resmi.PAKET, "SHA1 fingerprint" to Resmi.PARMAK).forEach { (ad, d) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ad, color = Yazi, fontSize = 14.sp)
                            Text(d, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton({ kopyala(a, ad, d) }) { Text("Kopyala") }
                    }
                }
                Text("3. Sayfadaki Client ID'yi buraya yapıştır. Client secret'ı yapıştırma, gerekmez.")
                OutlinedTextField(kimlik, { kimlik = it.trim() }, label = { Text("Client ID") }, singleLine = true)
                if (a.resmiDurum.isNotEmpty()) Text(a.resmiDurum, color = Kehribar)
            }
        },
        confirmButton = {
            TextButton({
                if (!Regex("[0-9a-fA-F]{32}").matches(kimlik)) a.resmiDurum = "Client ID 32 karakter olmalı"
                else { ayar.kimlik = kimlik; a.resmiBaglan(true) }
            }, enabled = !surer) { Text("Bağlan") }
        },
        dismissButton = { TextButton(kapat) { Text("Kapat") } })
}
