<div align="center">

<img src="docs/images/app_logo.jpg" alt="CallSync Logo" width="110" />

# CallSync — কল রেকর্ডিং, ওয়েবসাইট ওয়েবহুক ও ক্লাউড ডাটাবেস সিঙ্ক

**মোবাইল ডিভাইসে কল রেকর্ড করে সরাসরি আপনার ওয়েবসাইটে (Vercel / কাস্টম সার্ভার) পাঠান এবং প্রতিটি কলের তথ্য নিরাপদভাবে ক্লাউড ডাটাবেসে সংরক্ষণ করুন।**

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

১. **কল শনাক্তকরণ ও অডিও রেকর্ডিং:** মোবাইল ডিভাইসে কল শুরু হলে (`OFFHOOK`) ব্যাকগ্রাউন্ড `ForegroundService` স্বয়ংক্রিয়ভাবে `.m4a` ফরম্যাটে অডিও রেকর্ড করে। এছাড়া অ্যাপ থেকে সরাসরি ম্যানুয়াল রেকর্ড ও ডায়াল করা যায়।  
২. **ওয়েবসাইট / Vercel ওয়েবহুক আপলোড:** কল শেষ হওয়া মাত্র অডিও ফাইল এবং কলের মেটাডাটা `POST multipart/form-data` রিকোয়েস্টের মাধ্যমে আপনার কনফিগার করা ওয়েবসাইট API-তে পাঠানো হয়।  
৩. **Firebase Firestore ডাটাবেস সিঙ্ক:** প্রতিটি রেকর্ডিংয়ের নম্বর, সময়কাল, ফাইলের সাইজ, HTTP রেসপন্স কোড এবং আপলোড লগ প্রতিটি ব্যবহারকারীর জন্য আলাদাভাবে **Firebase Firestore**-এ সংরক্ষিত থাকে।

---

## প্রধান ফিচারসমূহ (Key Features)

| ফিচার | বিবরণ |
| :--- | :--- |
| **স্বয়ংক্রিয় ও ম্যানুয়াল কল রেকর্ডিং** | `PhoneStateReceiver` ও `CallRecorderService` এর মাধ্যমে অটো কল রেকর্ডিং এবং লাইভ অডিও ওয়েভফর্ম সহ সরাসরি রেকর্ডিং। |
| **ওয়েবসাইট ও Vercel হোস্টিং সাপোর্ট** | যেকোনো HTTPS Webhook URL বা Vercel Next.js API Route-এ অডিও আপলোড, কানেকশন টেস্ট এবং ১-ট্যাপে API টেমপ্লেট কপি সুবিধা। |
| **ইন-অ্যাপ অডিও প্লেয়ার ও ম্যানেজমেন্ট** | সংরক্ষিত কল শোনা, স্লাইডার দিয়ে প্লেব্যাক নিয়ন্ত্রণ, সার্চ ও ফিল্টার (`সব`, `ওয়েবসাইটে গেছে`, `অপেক্ষমাণ`, `ব্যর্থ`), এডিট এবং ডিলিট সুবিধা। |
| **সুরক্ষিত ক্লাউড ডাটাবেস** | Jetpack Credential Manager দিয়ে **Google Sign-In** এবং প্রতি ইউজারের জন্য জিরো-ট্রাস্ট Firestore সিকিউরিটি রুলস। |
| **অ্যাডাপ্টিভ Material 3 ডিজাইন** | ফোন এবং ট্যাবলেটের জন্য রেসপনসিভ লেআউট (`NavigationBar` ও `NavigationRail`) এবং কাস্টম বাংলা/ইংরেজি টাইপোগ্রাফি। |

<div align="center">
  <img src="docs/images/empty_state.jpg" alt="CallSync Clean Empty State Art" width="65%" />
</div>

---

## Vercel ওয়েবসাইট হোস্টিং ইন্টিগ্রেশন

আপনার ওয়েবসাইট যদি **Vercel**-এ হোস্ট করা থাকে, তবে আপনার Next.js প্রজেক্টে `app/api/call-recordings/route.ts` তৈরি করে ডিপ্লয় করুন:

```ts
import { NextRequest, NextResponse } from "next/server";

export async function POST(req: NextRequest) {
  const auth = req.headers.get("authorization");
  if (process.env.WEBHOOK_SECRET && auth !== `Bearer ${process.env.WEBHOOK_SECRET}`) {
    return NextResponse.json({ error: "Unauthorized" }, { status: 401 });
  }

  const contentType = req.headers.get("content-type") || "";
  if (contentType.includes("application/json")) {
    const body = await req.json();
    return NextResponse.json({ ok: true, event: body.event || "ping" });
  }

  const form = await req.formData();
  const audio = form.get("audio") as File | null;
  const phoneNumber = String(form.get("phoneNumber") || "");
  const durationSeconds = Number(form.get("durationSeconds") || 0);

  // এখানে Vercel Blob / S3 / ডাটাবেসে audio ফাইল সংরক্ষণ করুন
  return NextResponse.json({
    ok: true,
    fileName: audio?.name || null,
    size: audio?.size || 0,
    phoneNumber,
    durationSeconds,
  });
}
```

> **নোট:** অ্যাপের **ওয়েবসাইট সেটআপ** ট্যাবের ভেতর থেকেও আপনি ১-ট্যাপে এই কোডটি কপি করতে এবং আপনার `https://your-project.vercel.app/api/call-recordings` লিংক টেস্ট করতে পারবেন।

---

## প্রযুক্তি ও আর্কিটেকচার (Tech Stack)

- **Language & UI:** Kotlin, Jetpack Compose, Material Design 3, Navigation Compose
- **Architecture:** MVVM (`ViewModel` + `StateFlow`) ও Repository Pattern
- **Audio & Telephony:** `MediaRecorder` (AAC/MPEG-4), `MediaPlayer`, `ForegroundService` (`microphone`), `TelephonyManager`
- **Networking:** OkHttp (`multipart/form-data` ওয়েবহুক আপলোডার)
- **Authentication & Cloud Database:** Firebase Auth (Jetpack Credential Manager Google Sign-In) & Cloud Firestore Enterprise

---

## প্রজেক্ট সেটআপ (Getting Started)

1. রিপোজিটরি ক্লোন করে Android Studio-তে ওপেন করুন অথবা Gradle দিয়ে বিল্ড করুন:
   ```bash
   ./gradlew :app:assembleDebug
   ```
2. ফায়ারবেস সিকিউরিটি রুলস লোকাল এমুলেটরে টেস্ট করতে:
   ```bash
   FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
   ```
3. অ্যাপটি মোবাইলে রান করে Google দিয়ে সাইন ইন করুন, মাইক্রোফোন ও ফোন স্টেট অনুমতি দিন এবং **ওয়েবসাইট সেটআপ** ট্যাবে আপনার সার্ভার বা Vercel URL সংরক্ষণ করুন।

---

## GitHub থেকে অ্যাপ রিলিজ (GitHub Release Automation)

রিপোজিটরিতে `.github/workflows/android-ci.yml` এবং `.github/workflows/android-release.yml` যুক্ত করা হয়েছে।

### ১. রিলিজ ট্রিগার করার উপায়
- **ট্যাগ পুশ করে (স্বয়ংক্রিয়):**
  ```bash
  git tag v1.0.0
  git push origin v1.0.0
  ```
- **অথবা GitHub Actions থেকে সরাসরি:** GitHub-এ **Actions -> Android GitHub Release -> Run workflow** ক্লিক করে ভার্সন (যেমন `v1.0.0`) দিন।

### ২. GitHub Secrets সেটআপ (Firebase ও সাইনড রিলিজ)
GitHub রিপোজিটরির **Settings -> Secrets and variables -> Actions**-এ নিচের Secret-গুলো যুক্ত করুন:

- **`GOOGLE_SERVICES_JSON`** *(আবশ্যিক)* — প্রজেক্টের `app/google-services.json` ফাইলের সম্পূর্ণ JSON কনটেন্ট। (নিরাপত্তার জন্য GitHub পুশের সময় এটি বাদ পড়ে; Secret হিসেবে যোগ করলে বিল্ড ও Firebase সংযোগ ঠিকমতো কাজ করবে)।
- **`DEBUG_KEYSTORE_BASE64`** *(Google Sign-In চালু রাখতে আবশ্যিক)* — প্রজেক্টের `debug.keystore.base64` ফাইলের কনটেন্ট। এটি যোগ করলে GitHub থেকে তৈরি APK-তেও Firebase-এ রেজিস্টার্ড সঠিক SHA-1 সিগনেচার থাকবে এবং মোবাইলে Google লগইন সাথে সাথে কাজ করবে।

#### সাইনড প্রোডাকশন APK / AAB তৈরি করতে (ঐচ্ছিক কিন্তু প্রস্তাবিত):
১. একটি আপলোড কি-স্টোর তৈরি করুন (alias হতে হবে `upload`):
   ```bash
   keytool -genkey -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   base64 -w 0 my-upload-key.jks
   ```
২. নিচের তিনটি Secret যুক্ত করুন:
   - `ANDROID_KEYSTORE_BASE64` (কি-স্টোরের Base64 টেক্সট)
   - `STORE_PASSWORD`
   - `KEY_PASSWORD`

> `ANDROID_KEYSTORE_BASE64` যুক্ত করা থাকলে রিলিজে সাইনড `.apk`, `.aab` এবং `checksums-sha256.txt` যুক্ত হবে; আর তা না থাকলেও টেস্টিংয়ের জন্য স্বয়ংক্রিয়ভাবে `debug.apk` রিলিজ তৈরি হবে।
