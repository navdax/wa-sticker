# Sticker Atölyesi

WhatsApp için reklamsız, ücretsiz sticker yapıcı (Kotlin, Android 11+).

## Özellikler
- **Görsel düzenleyici:** serbest çizimle kes, otomatik arka plan sil (ML Kit), yazı ekle (renk, boyut, sürükle), kenarlık, geri al.
- **GIF / video:** istediğin bölümü seç (en fazla 8 sn); seçilen sekans hem şerit hem döngüde oynatılarak gösterilir.
- **Çoklu paket sekmesi:** "Oluştur" ve "Paketlerim"; paket adı, yazar, sticker başına emoji, silme.
- **Karma paket:** aynı pakette hareketli + statik sticker olabilir. WhatsApp bunu desteklemediği için statikler 2 kareli hareketliye çevrilir. İstersen "WhatsApp'a ekle"de **ikiye böl** ile ayrı hareketli ve statik paket oluştur.
- **WhatsApp limitleri kodda doğrulanır:** 3–30 sticker, 512×512, statik ≤ 100 KB, hareketli ≤ 500 KB ve ≤ 10 sn, paket ikonu 96×96 ≤ 50 KB.

## APK
GitHub → **Actions → Build APK → Run workflow** → çalışma bitince **Artifacts → StickerAtolyesi-apk** (zip içinde `app-debug.apk`).
Telefonda "bilinmeyen kaynaklardan yükle" iznini ver ve APK'yı kur. WhatsApp yüklü olmalı.

Android Studio ile: projeyi aç → Sync → Build > Build APK(s). (Gradle wrapper yok; Studio kendi Gradle'ını kullanır.)

## Notlar
- Otomatik arka plan silme Google Play hizmetlerini kullanır; ilk kullanımda model indirilir (internet gerekir).
- Hareketli paket kuralı: tüm stickerlar hareketli olmalı.
