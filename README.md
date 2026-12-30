# Alarm++

[Türkçe](#türkçe) | [English](#english)

---

## Türkçe

Namaz vaktine indeksli alarmlar, kulaklığa özel ses yönlendirme ve özel alarm müziği desteği sunan sade Android alarm uygulaması.

### Özellikler

- **İndeksli (Namaz Vakti) Alarmlar:** İmsak, Güneş, Öğle, İkindi, Akşam ve Yatsı vakitlerine göre dakika farkı (`−180` / `+180` dk) ile alarm kurma, hızlı fark çipleri ve canlı saat önizlemesi.
- **Konum ve Muvakkit Seçimi:** 81 Türkiye ili ve popüler dünya şehirlerini içeren Türkçe karaktersiz arama listesi, GPS ile konum bulma, manuel giriş, 12 farklı hesaplama yöntemi (Diyanet, Umm Al-Qura, MWL, ISNA vb.) ve Asr-ı Evvel / Asr-ı Sânî ikindi hesabı.
- **Çevrimdışı Güvenilirlik:** Aladhan API aylık takvim uç noktasından tek istekle Room önbellekleme, `WorkManager` arka plan senkronizasyonu ve `BroadcastReceiver` içinde ağsız kurulum.
- **Kulaklık Modu:** Kablolu, USB-C ve Bluetooth kulaklık bağlıyken alarmı medya akışı üzerinden kulaklığa yönlendirme; bağlı değilse hoparlör, yalnızca titreşim veya sessiz bildirim seçimi ve çalarken kopma koruması.
- **Özel Alarm Sesi:** Cihazdan ses dosyası yükleme (`filesDir` içine kopyalama, maks. 20 MB), sistem zil sesi seçici ve dinleme önizlemesi.
- **Standart Alarm Özellikleri:** Tekrar günleri, etiket, alarm bazlı titreşim ve erteleme süresi (`5 / 10 / 15 / 20` dk), sonraki alarm sayacı, silme sonrası Geri Al, Android 12 tam zamanlı alarm izin uyarısı.
- **Dil ve Tema:** Türkçe / İngilizce yerelleştirme, Material 3 dinamik renk ve Sistem / Açık / Koyu tema seçimi.

### Kurulum

1. GitHub **Releases** sayfasından en güncel `app-release.apk` dosyasını indirip Android cihazına kur.
2. İlk kurulumda bildirim ve konum izinlerini (GPS kullanacaksan) ihtiyaca göre onayla.
3. Uygulama içi **Ayarlar** ekranından şehrini veya GPS konumunu seçerek vakitleri indir.

### Teknik Yapı

- Kotlin + Jetpack Compose + Material 3 (Edge-to-Edge)
- Room Database (alarmlar ve aylık vakit önbelleği)
- DataStore Preferences (konum, muvakkit, ikindi ve tema ayarları)
- WorkManager + `AlarmManager.setAlarmClock` + Foreground Service (`mediaPlayback`)
- OkHttp + `kotlinx.serialization` (Aladhan API)
- Google Play Services Location (yalnızca kullanıcı GPS'e dokunduğunda)
- Minimum Android sürümü: Android 7.0 (API 24)

---

## English

A clean Android alarm app featuring prayer-time indexed alarms, headphone-only audio routing, and custom alarm sounds.

### Features

- **Prayer-Time Indexed Alarms:** Schedule alarms relative to Fajr, Sunrise, Dhuhr, Asr, Maghrib, and Isha using minute offsets (`−180` to `+180` min), quick offset chips, and a live trigger-time preview.
- **Location & Calculation Methods:** Searchable list of all 81 Turkish provinces and major world cities (diacritic-insensitive search), GPS lookup, manual input, 12 calculation methods (Diyanet, Umm Al-Qura, MWL, ISNA, etc.), and Standard (1× / Asr-ı Evvel) or Hanafi (2× / Asr-ı Sânî) Asr calculation.
- **Offline Reliability:** Single-request monthly calendar caching via the Aladhan API into Room, background synchronization with `WorkManager`, and network-free scheduling inside `BroadcastReceiver`.
- **Headphone Mode:** Routes alarm audio through the media stream to wired, USB-C, or Bluetooth headphones when connected; offers speaker, vibrate-only, or silent notification fallbacks when disconnected, plus live disconnect protection.
- **Custom Alarm Sounds:** Import local audio files (copied safely to `filesDir`, max 20 MB), pick system ringtones, and preview sounds before saving.
- **Core Alarm Features:** Repeat days, custom labels, per-alarm vibration and snooze duration (`5 / 10 / 15 / 20` min), next-alarm countdown, Undo after deletion, and an Android 12+ exact-alarm permission warning banner.
- **Language & Theme:** Turkish and English localization, Material 3 dynamic colors, and System / Light / Dark theme selection.

### Installation

1. Download the latest `app-release.apk` from the GitHub **Releases** page and install it on your Android device.
2. Grant notification and location permissions as needed (location is only requested if you use GPS).
3. Open **Settings** in the app and pick your city or detect it via GPS to download prayer times.

### Tech Stack

- Kotlin + Jetpack Compose + Material 3 (Edge-to-Edge)
- Room Database (alarms and monthly prayer-time cache)
- DataStore Preferences (location, calculation method, Asr school, and theme settings)
- WorkManager + `AlarmManager.setAlarmClock` + Foreground Service (`mediaPlayback`)
- OkHttp + `kotlinx.serialization` (Aladhan API)
- Google Play Services Location (invoked only when tapping GPS)
- Minimum Android version: Android 7.0 (API 24)
