# Bağlan Çal

Seçtiğin radyo Bluetooth ile bağlanınca Spotify'dan seçtiğin müziği başlatan, eve gelince Bluetooth'u açan Android uygulaması.

**İndir:** [BaglanCal.apk](https://github.com/malisah61/bluetooth/releases/latest/download/BaglanCal.apk)

## Kurulum

1. APK'yı kur. Play Protect eski Android sürümü uyarısı verirse "Yine de yükle" de.
2. Radyoyu telefonun Bluetooth ayarlarından bir kez eşleştir, sonra uygulamada seç.
3. Spotify'da çalma listesini aç, Paylaş menüsünden Bağlan Çal'ı seç.
4. Evdeyken "Şu an evdeyim" düğmesine bas ya da adresi yaz.
   Eve gelince Bluetooth açılır, radyoya birkaç kez bağlanmayı dener ve durur.
5. İzinler bölümündeki satırların hepsini "Tamam" yap.
6. Radyo açılınca bağlanmazsa "Radyoya şimdi bağlan" ile dene.
7. "Şimdi dene" ile dene. Olmazsa en alttaki "Tanı raporunu kopyala" neyin takıldığını gösterir.

## Kilitliyken belirli bir listeyi çalmak

Uygulamadaki "Spotify'a bağla" adımlarıyla kendi Client ID'ni ekle (Spotify Premium ister). Bağlanmazsan arka planda Spotify'da en son kalan müzik sürdürülür.

## Geliştirme notları

- `targetSdk` 32'de kalmalı. 33 ve üstünü hedefleyen uygulamalar Bluetooth'u açamaz.
- Spotify'ı başlatma yolları `Calar.kt` içinde sırayla denenir.
- `sahte` modülü emülatör testinde Spotify'ın yerine geçer, yayınlanmaz.
- `main` dalına her gönderimde APK derlenir, emülatörde denenir ve sürüm olarak yayınlanır.
- Ev konumu ve ayarlar yalnızca telefonda durur.
