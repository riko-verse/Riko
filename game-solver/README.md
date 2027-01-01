# Game Solver (`com.rikodev.gamesolver`) — কোচ মোড + প্লেয়ার মোড

একই ভিশন ও অন-ডিভাইস সলভার ইঞ্জিনের ওপর দুইটি `MoveSink` আউটপুট:
1. **কোচ মোড (`CoachOverlayController : MoveSink`)** — টাচ না আটকে (`alpha <= 0.8f`, `FLAG_NOT_TOUCHABLE`) ইশারা, বাঁকা তীর এবং বাংলা ব্যাখ্যায় পরের চাল দেখায়; নিশ্চিত না হলে `"বুঝতে পারছি না"` বলে।
2. **প্লেয়ার মোড (`AccessibilityGesturePerformer : GesturePerformer : MoveSink`)** — `AccessibilityService.dispatchGesture` দিয়ে `observe → plan → একটা মাত্র চাল → settle → verify → recompute` লুপে নিজে চাল দেয় এবং পরপর ৩ বার ব্যর্থ হলে থেমে জানায়।

## Sideload ও ইনস্টল নির্দেশনা (গুরুত্বপূর্ণ)

- এটি একটি **sideload অ্যাপ** (Play Store-এর নীতিতে স্বয়ংক্রিয় প্লেয়ার মোড অনুমোদিত নয় এবং এই অ্যাপে `android:isAccessibilityTool` ঘোষণা করা হয়নি)।
- **Android Studio / ADB দিয়ে ইনস্টল:** `adb install app-debug.apk` দিলে সরাসরি ওভারলে ও Accessibility অনুমতি চালু করা যায়।
- **APK ফাইল থেকে সরাসরি ইনস্টল (Android 13+):** প্রথমে Accessibility সেটিংসে সার্ভিসটি ধূসর (Restricted) থাকতে পারে। সেক্ষেত্রে:
  1. ফোনের **Settings → Apps → Game Solver Coach** (App info)-এ যান।
  2. ওপরের ডান কোণের তিন-ডট মেনু (**⋮**) থেকে **Allow restricted settings** চাপুন।
  3. এরপর **Settings → Accessibility → Game Solver Player Service** চালু করুন।
- **Android 14+ স্ক্রিন ক্যাপচার:** প্রতি সেশনে নতুন করে `MediaProjection` অনুমতি দিতে হবে; সিঙ্গেল-অ্যাপ শেয়ার বেছে নিলে স্ট্যাটাস বার ও নোটিফিকেশন ক্যাপচারে আসে না।

## সেফটি ও ফেয়ার প্লে নিয়ম

- **জরুরি স্টপ:** ভাসমান `"স্টপ"` বোতাম + ফোরগ্রাউন্ড নোটিফিকেশনে `"জরুরি স্টপ"` — যেকোনো মুহূর্তে সাথে সাথে ক্যাপচার ও জেসচার থামায়।
- **Allowlist ও পেমেন্ট সুরক্ষা:** শুধুমাত্র আপনার দেওয়া গেম প্যাকেজে কাজ করে। সামনের অ্যাপ বদলালে বা পেমেন্ট/Google Play Billing স্ক্রিন এলে সাথে সাথে বন্ধ হয়। `blocked_zones` ও বোর্ডের বাইরের কোনো স্থানাঙ্কে জেসচার যায় না।
- **মাল্টিপ্লেয়ার ও ব্যান সিস্টেম:** ব্যান সিস্টেম থাকা গেমে কোচ ও প্লেয়ার দুই মোডই সম্পূর্ণ নিষিদ্ধ (`has_ban_system: true`)। মাল্টিপ্লেয়ার ডিফল্টে বন্ধ (`multiplayer: false`); চালু করলেও কোডে `MultiplayerConsentConfig` অনুযায়ী শুধুমাত্র **নিজের প্রাইভেট রুমে** (`own_private_room = true`) এবং **জেনে-রাজি বন্ধুদের সাথে** (`friends_informed_and_consented = true`) অনুমোদিত।
- **ব্যাটারি ও তাপমাত্রা:** প্রতি ফ্রেম প্রসেস না করে `FrameThrottlePolicy` ও `DemandThrottledFrameSource` দিয়ে শুধুমাত্র দরকারমতো ফ্রেম নেওয়া হয় এবং অ্যানিমেশন `FrameSettler`-এ থ্রটলড বিরতিতে স্থিরতা মাপা হয়।
