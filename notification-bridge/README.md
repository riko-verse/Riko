# Riko Notify — নিজের notification bridge

Muse app mobile-এ না চললেও খবর phone-এ পৌঁছানোর নিজের app।

## কীভাবে কাজ করে
- Muse VM থেকে MQTT/ntfy বের হয় না (proxy আটকায়, পরীক্ষা করা), কিন্তু GitHub raw পৌঁছায়।
- তাই relay = এই repo-র `notifications.json`। Muse message AES-256-GCM দিয়ে encrypt করে
  ওই file-এ push করে; app প্রতি ১ মিনিটে foreground service দিয়ে file-টা poll করে,
  decrypt করে notification দেখায়। Repo public হলেও message পড়া যায় না key ছাড়া।
- ইতিহাস app-এ থাকে, boot-এ service নিজে চালু হয়।

## Install
1. GitHub Actions → "Notification Bridge APK" → artifact `riko-notify-debug-apk` download করে install করো।
2. App খুলে Muse-এর দেওয়া গোপন key বসিয়ে "Key save কইরা চালু কর" চাপো।
3. Notification permission দাও। Battery optimization থেকে app-টা exempt রাখলে ভালো।

## Message পাঠানো (Muse-এর জন্য)
```
LANG=C.UTF-8 NOTIFY_TITLE="শিরোনাম" NOTIFY_BODY="বার্তা" RIKO_NOTIFY_KEY=<base64 key> java SendNotification.java x y 2
git add notifications.json && git commit -m notify && git push
```
Priority 2 = high (শব্দ/heads-up), 1 = normal।
