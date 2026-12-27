# Sticker Atölyesi

WhatsApp için reklamsız, ücretsiz sticker yapıcı (Kotlin, Android 11+).

**[Son sürümü indir](https://github.com/navdax/wa-sticker/releases/latest)**

## Özellikler

- **Görsel düzenleyici:** parmakla kesme, otomatik arka plan silme (ML Kit), yazı, kenarlık, taşıma ve büyütme, geri al.
- **GIF ve video:** bölüm seçme (en fazla 8 sn), oynatma ilerleme çubuğu, yakınlaştırma ve konumlandırma.
- **Çevrimiçi GIF arama:** Giphy ve KLIPY (kendi ücretsiz API anahtarınla).
- **Otomatik altyazı:** Türkçe ve İngilizce, Groq üzerinde Whisper large-v3 (kendi ücretsiz API anahtarınla, internet gerekir). Satırlar düzenlenebilir.
- **Sesli sticker:** videonun sesi ya da ses dosyasından. WhatsApp Android 2.26.48.10 ve üzeri gerekir.
- **Paketler:** birden fazla paket, paket ikonu seçme, sticker başına emoji, karma (hareketli + statik) paket ya da ikiye bölme, 1 stickerlı paket.

## Kurulum

[Releases](https://github.com/navdax/wa-sticker/releases) sayfasından `StickerAtolyesi.apk` dosyasını indirip telefona kur. WhatsApp yüklü olmalı.

## Derleme

`main` dalına her yüklemede GitHub Actions APK üretir ve yeni bir sürüm yayımlar.

## Gizlilik

Altyazı oluştururken yalnızca seçtiğin bölümün sesi Groq'a gönderilir. API anahtarları yalnızca telefonda saklanır.
