# SkyDive Mobil 🪂

OpenAI Skydive benzeri, **ücretsiz** ve **Android telefonda** çalışan ekran ajanı.
OpenAI'ınki masaüstünde ve ücretli planlarda; bu, telefonda Erişilebilirlik servisiyle çalışır.
iPhone/iPad'de çalışmaz (Apple başka uygulamaları kontrol etmeye izin vermez).

## Ne yapar?
- Ekranı okur (yazılar, butonlar, yazı alanları)
- Tıklar, yazar, kaydırır, geri/ana ekran/bildirimler
- Uygulama açar ("YouTube aç")
- Öğretme modu: tıklamadan işaretler ("göster: Ayarlar")
- Üstte yüzen baloncuk (◉) + panel, sesli (🎤 Türkçe) ve yazılı komut
- Gönder/sil/öde gibi tıklamalardan önce onay sorar, şifre alanına yazmaz

## İki mod
1. **Anahtarsız (çevrimdışı):** `YouTube aç`, `Aşağı kaydır`, `Geri git`, `Ayarlar'a tıkla`,
   `yaz: merhaba`, `göster: Gönder`, `Ekranda ne var?` — hiçbir şey telefondan çıkmaz.
2. **Akıllı görev:** Ücretsiz Groq (veya OpenRouter) anahtarını uygulamanın içine yapıştırırsın.
   Ajan her adımda ekranı okuyup tek eylem seçer, en fazla 15 adım. Anahtar sadece telefonda saklanır.

## Kurulum (telefonda)
1. APK'yı kur.
2. Uygulamada **Erişilebilirliği aç** → SkyDive Mobil'i aç.
   Xiaomi/HyperOS gri gösterirse: Ayarlar → Uygulamalar → SkyDive Mobil → ⋮ → Kısıtlı ayarlara izin ver.
3. **Üstte göster** iznini ver (baloncuk için), istersen mikrofon iznini de ver.
4. Baloncuğa dokun, komutu yaz ya da söyle.

## Derleme
- Android Studio / Gradle: kökte `gradle :app:assembleDebug`
- Gradle'sız (bu repodaki yol): `./build-apk.sh` (JDK 17 + Android SDK 34 + kotlinc gerekir;
  yollar ortam değişkenleriyle verilir: JAVA_HOME, ANDROID_HOME, KOTLINC_HOME)

Paket: `com.ducknet53.skydive` · Sürüm 1.0.0 · min Android 8 (API 26), hedef API 34.
