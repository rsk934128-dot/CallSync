<div align="center">

<img src="docs/images/app_logo.jpg" alt="CallSync Logo" width="112" />

# CallSync Studio — অটো কল রেকর্ডিং, ক্লাউড ভল্ট ও মাল্টি-ডিভাইস সিঙ্ক

**মোবাইল ডিভাইসে সাধারণ কল স্বয়ংক্রিয়ভাবে রেকর্ড করে প্রাইভেট ফোন ভল্টে নিরাপদে রাখুন এবং একই অ্যাকাউন্টে যুক্ত সকল ফোন ও Vercel ওয়েব ভল্ট থেকে রিয়েলটাইমে শুনুন, বিশ্লেষণ করুন ও এক্সপোর্ট করুন।**

[![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-3DDC84?style=flat-square&logo=android&logoColor=white)](#প্রযুক্তি-ও-আর্কিটেকচার-tech-stack)
[![Material 3](https://img.shields.io/badge/Design-Material%203-00E5A3?style=flat-square)](#প্রধান-ফিচারসমূহ-key-features)
[![Firebase](https://img.shields.io/badge/Backend-Firebase%20Firestore-FFCA28?style=flat-square&logo=firebase&logoColor=black)](#প্রযুক্তি-ও-আর্কিটেকচার-tech-stack)
[![Vercel PWA](https://img.shields.io/badge/Web%20Vault-Vercel%20PWA%20%2B%20Recharts-00B8D4?style=flat-square&logo=vercel&logoColor=white)](#vercel-ওয়েবসাইট-ও-pwabuilder-পোর্টাল)

<br />

<img src="docs/images/hero_banner.jpg" alt="CallSync Studio Banner" width="100%" />

</div>

---

## অ্যাপের ভিজ্যুয়াল প্রিভিউ (App Showcase)

<p align="center">
  <img src="docs/images/ui_showcase.jpg" alt="CallSync UI Showcase" width="100%" />
</p>

---

## কীভাবে কাজ করে (Workflow Architecture)

<p align="center">
  <img src="docs/images/workflow_pipeline.jpg" alt="CallSync Workflow Pipeline" width="100%" />
</p>

১. **স্বয়ংক্রিয় কল শনাক্তকরণ ও অডিও ক্যাপচার:** ডিফল্ট ফোন অ্যাপ বা ইন-অ্যাপ ডায়ালারে কল রিসিভ (`OFFHOOK`) হলে ৬৫০ms মডেম-সেটল ডেলের পর `CallRecorderService` `.m4a` ফরম্যাটে রেকর্ডিং শুরু করে, প্রয়োজনে নীরব অডিও সোর্স স্বয়ংক্রিয়ভাবে হট-সোয়াপ (`VOICE_RECOGNITION` → `MIC` → `VOICE_COMMUNICATION`) করে এবং `CallLog` + `Contacts` থেকে কলারের নম্বর ও নাম যুক্ত করে।  
২. **গোপন ফোন মেমোরি ভল্ট (`.nomedia`):** প্রতিটি রেকর্ডিং ফোনের অ্যাপ-প্রাইভেট হিডেন ডিরেক্টরিতে `.nomedia` মার্কারসহ সেভ হয়—ফলে গ্যালারি, ফাইল ম্যানেজারের মিউজিক ট্যাব বা মিডিয়া প্লেয়ারে অডিওগুলো দেখা যায় না, কিন্তু CallSync অ্যাপ ও ক্লাউড ওয়েব ভল্ট থেকে সরাসরি প্লে করা যায়।  
৩. **মাল্টি-ডিভাইস ক্লাউড সিঙ্ক ও ওয়েবহুক:** অডিও ফাইল স্বয়ংক্রিয়ভাবে চাঙ্ক আকারে **Firebase Firestore**-এ সিঙ্ক হয় এবং চাইলে আপনার কনফিগার করা ওয়েবসাইট / Vercel ওয়েবহুকেও (`POST multipart/form-data`) পাঠানো হয়, যাতে একই Google অ্যাকাউন্টে যুক্ত অন্য ফোন ও কম্পিউটারের ওয়েব ভল্ট থেকেও তাৎক্ষণিকভাবে অডিও শোনা যায়।

---

## প্রধান ফিচারসমূহ (Key Features)

| ফিচার | বিবরণ |
| :--- | :--- |
| **অটো ও ম্যানুয়াল কল রেকর্ডিং** | ইনকামিং ও আউটগোয়িং কল রিসিভ হলেই অটো-রেকর্ড (`CallMonitorService` + `CallSyncScreeningService` + `PhoneStateReceiver`), কলারের নম্বর/নাম সমাধান এবং লাইভ ওয়েভফর্মসহ ম্যানুয়াল ভয়েস রেকর্ড। |
| **স্পিকার অ্যাসিস্ট ও ভয়েস বুস্ট** | Android 10+ ডিভাইসে কল চলাকালে স্পষ্ট অডিওর জন্য **স্পিকার অ্যাসিস্ট** এবং প্লেব্যাকের সময় **+14 dB Speech Boost (`LoudnessEnhancer`)** ও ওয়েব ভল্টে **Web Audio Voice Boost** ফিল্টার। |
| **মাল্টিপল ডিভাইস সাপোর্ট** | একই অ্যাকাউন্টের অধীনে থাকা প্রতিটি Android ফোন ও Web ভল্ট ব্রাউজার সেশন আলাদাভাবে নিবন্ধন হয়; ডিভাইসের নাম পরিবর্তন, পুরোনো ডিভাইস রিমুভ, রেকর্ডিংয়ের সাথে ডিভাইস ব্যাজ এবং ডিভাইস-ভিত্তিক ফিল্টারিং সুবিধা রয়েছে। |
| **গোপন ফোন ভল্ট (`.nomedia`)** | রেকর্ডিংগুলো ফোনের পাবলিক ফোল্ডার থেকে লুকানো থাকে; শুধুমাত্র অনুমোদিত ব্যবহারকারী অ্যাপ ও ওয়েব ভল্ট থেকে অডিও শুনতে পারবেন। |
| **অ্যাপ লক ও গোপনীয়তা (PIN + বায়োমেট্রিক)** | Salted SHA-256 এনক্রিপ্টেড ৪–৬ সংখ্যার PIN লক, Android `BiometricPrompt` দিয়ে ফিঙ্গারপ্রিন্ট/স্ক্রিন লক আনলক, অ্যাপ ছাড়লেই অটো-লক এবং ১-ট্যাপে ম্যানুয়াল লক (ব্যাকগ্রাউন্ড অটো-রেকর্ড সচল রেখেই)। |
| **সুরক্ষিত আন-ইনস্টল ও ক্লিনআপ** | অ্যাপের ভেতর থেকেই ব্যাকগ্রাউন্ড মনিটর বন্ধ করে, ডিভাইস আনরেজিস্টার করে এবং চাইলে লোকাল ফাইল পরিষ্কার করে সরাসরি Android-এর অফিশিয়াল Uninstall স্ক্রিন খোলার সুবিধা। |
| **ক্লাউড ভল্ট অ্যানালিটিক্স ও ব্যাচ টুলস** | ওয়েব ড্যাশবোর্ডে **Recharts** কল সময়ের গ্রাফ, মাল্টি-সিলেক্ট চেকবক্স দিয়ে ব্যাচ ট্যাগ ও ডিলিট, ক্লাউড-সিঙ্কড নোট/ট্যাগ এডিট এবং **CSV / JSON** ফাইল এক্সপোর্ট। |

<div align="center">
  <img src="docs/images/empty_state.jpg" alt="CallSync Clean Empty State Art" width="60%" />
</div>

---

## Vercel ওয়েবসাইট ও PWABuilder পোর্টাল

এই রিপোজিটরিতেই সরাসরি Vercel-এ ডিপ্লয় করার জন্য একটি **PWABuilder-সমর্থিত ওয়েবসাইট** (`web/`) এবং সার্ভারলেস API (`api/call-recordings.js`, `api/health.js`) রয়েছে (`vercel.json` দিয়ে কনফিগার করা):

- **লাইভ ক্লাউড ভল্ট (`web/`):**
  - Google ও ইমেইল লগইন, মাল্টি-ডিভাইস রেজিস্ট্রি কার্ড ও ডিভাইস ফিল্টার বার।
  - **Recharts** কল ডিউরেশন অ্যানালিটিক্স চার্ট (`web/duration-chart.js`)।
  - নোট ও ট্যাগ এডিটিং (Firestore রিয়েলটাইম সিঙ্ক), মাল্টি-সিলেক্ট ব্যাচ ট্যাগ/ডিলিট এবং **CSV / JSON** এক্সপোর্ট।
  - **Web Audio API Voice Boost** সহ বিল্ট-ইন অডিও প্লেয়ার।
  - সম্পূর্ণ PWA সাপোর্ট: `web/manifest.webmanifest`, `web/sw.js`, `web/offline.html`, `192×192` ও `512×512` (`any` + `maskable`) আইকন এবং ডেস্কটপ/মোবাইল স্ক্রিনশট।
- **API রিসিভার এন্ডপয়েন্ট (`/api/call-recordings`):** Android অ্যাপের `multipart/form-data` অডিও আপলোড ও `application/json` কানেকশন পিং গ্রহণ করে (Vercel-এ `BLOB_READ_WRITE_TOKEN` যুক্ত থাকলে `.m4a` অডিও ফাইল Vercel Blob-এ সেভ হয়)।

---

## গুরুত্বপূর্ণ সীমাবদ্ধতা ও নীতিমালা (Android & Play Policy)

- **সিম কল বনাম WhatsApp/VoIP কল:** Android 10+ ওএস-এর মাইক্রোফোন ও VoIP নিরাপত্তা নীতির কারণে নন-রুটেড ফোনে **WhatsApp বা অন্যান্য ইন্টারনেট (VoIP) কল** অটোমেটিক বা ইন-কল রেকর্ড করা সম্ভব নয়। CallSync সাধারণ মোবাইল/সিম কল এবং ম্যানুয়াল ভয়েস নোট রেকর্ডের জন্য তৈরি।
- **স্বচ্ছতা ও Google Play কমপ্লায়েন্স:** Google Play নীতিমালা অনুযায়ী অ্যাপের আইকন গোপন করা বা ছদ্মবেশী (stealth) মোড ব্যবহার করা হয় না; ব্যক্তিগত গোপনীয়তার জন্য প্রাইভেট `.nomedia` ফাইল ভল্ট এবং ইন-অ্যাপ **PIN + বায়োমেট্রিক অ্যাপ লক** ব্যবহার করা হয়েছে।

---

## প্রযুক্তি ও আর্কিটেকচার (Tech Stack)

- **Android App:** Kotlin, Jetpack Compose, Material Design 3, Navigation Compose, LifecycleObserver
- **Recording, Audio & Telephony:** `MediaRecorder` (AAC/MPEG-4), `MediaPlayer`, `LoudnessEnhancer`, `CallScreeningService`, `TelephonyCallback`, `ForegroundService` (`microphone` ও `specialUse`)
- **Security & Privacy:** Salted SHA-256 PIN Lock, Android `BiometricPrompt`, Private `.nomedia` Vault, App-Scoped Device UUID
- **Backend & Sync:** Firebase Authentication (Jetpack Credential Manager Google Sign-In), Cloud Firestore (Multi-Device, Audio Chunks, Metadata Sync), Firebase App Check, OkHttp Webhook Uploader
- **Web Cloud Vault (PWA):** Vanilla ES Modules, React 18 + Recharts, Web Audio API, Service Worker (`sw.js`), Vercel Serverless Functions

---

## প্রজেক্ট সেটআপ ও যাচাই (Getting Started)

1. **Android Debug APK বিল্ড করুন:**
   ```bash
   ./gradlew :app:assembleDebug
   ```
2. **Firebase Security Rules লোকাল এমুলেটরে টেস্ট করুন:**
   ```bash
   FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
   ```
3. **Firebase Authorized Domains ও Vercel ডিপ্লয়:**
   - প্রজেক্টের `web/` ও `api/` ফোল্ডার Vercel-এ ডিপ্লয় করুন (`vercel.json` অনুযায়ী `outputDirectory: "web"` সেট করা আছে)।
   - Firebase Console → **Authentication → Settings → Authorized domains**-এ আপনার লাইভ Vercel ডোমেইন যুক্ত করুন যাতে ওয়েব ভল্টে Google লগইন সঠিকভাবে কাজ করে।
4. **ফোনে সেটআপ:** অ্যাপে Google দিয়ে সাইন ইন করুন, **মাইক্রোফোন, ফোন/কল লগ, নোটিফিকেশন, কলার আইডি রোল ও Unrestricted ব্যাটারি** অনুমতি দিন এবং প্রয়োজনে **অ্যাপ লক** চালু করুন।

---

## GitHub থেকে অ্যাপ রিলিজ (GitHub Release Automation)

রিপোজিটরিতে `.github/workflows/android-ci.yml` এবং `.github/workflows/android-release.yml` যুক্ত রয়েছে।

### ১. রিলিজ ট্রিগার করার উপায়
- **ট্যাগ পুশ করে (স্বয়ংক্রিয়):**
  ```bash
  git tag v1.0.0
  git push origin v1.0.0
  ```
- **অথবা GitHub Actions থেকে সরাসরি:** GitHub-এ **Actions -> Android GitHub Release -> Run workflow** ক্লিক করে ভার্সন (যেমন `v1.0.0`) দিন।

### ২. GitHub Secrets সেটআপ
GitHub রিপোজিটরির **Settings -> Secrets and variables -> Actions**-এ নিচের Secret-গুলো যুক্ত করুন:

- **`GOOGLE_SERVICES_JSON`** *(আবশ্যিক)* — `app/google-services.json` ফাইলের সম্পূর্ণ JSON কনটেন্ট।
- **`DEBUG_KEYSTORE_BASE64`** *(Google Sign-In চালু রাখতে আবশ্যিক)* — `debug.keystore.base64` ফাইলের কনটেন্ট (যাতে GitHub থেকে তৈরি APK-তে সঠিক SHA-1 সিগনেচার থাকে)।
- **প্রোডাকশন রিলিজের জন্য (ঐচ্ছিক):** `ANDROID_KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_PASSWORD` (`upload` alias-সহ তৈরি কি-স্টোর)।

> `ANDROID_KEYSTORE_BASE64` দেওয়া থাকলে রিলিজে সাইনড `.apk`, `.aab` এবং `checksums-sha256.txt` তৈরি হবে; অন্যথায় টেস্টিংয়ের জন্য `debug.apk` রিলিজ প্রকাশিত হবে।
