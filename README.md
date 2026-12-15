<div align="center">

<br/>

<img src="app/src/main/res/drawable/wupp_logo.png" alt="Wupp logo" width="112" />

# Wupp

**A clean WhatsApp companion app for Android with privacy switches, AMOLED design, and native calls.**

<br/>

[![Latest Release](https://img.shields.io/github/v/release/hanzalaramz/Wupp?style=for-the-badge&labelColor=0d1117&color=2BC46D)](https://github.com/hanzalaramz/Wupp/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/hanzalaramz/Wupp/total?style=for-the-badge&labelColor=0d1117&color=1f6feb)](https://github.com/hanzalaramz/Wupp/releases)
[![Telegram](https://img.shields.io/badge/Telegram-Join%20Community-26A5E4?style=for-the-badge&labelColor=0d1117&logo=telegram&logoColor=white)](https://t.me/+Y_63UGK8tgxjMjE0)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&labelColor=0d1117)](https://github.com/hanzalaramz/Wupp/releases/latest)
[![License](https://img.shields.io/badge/license-PolyForm%20Strict%201.0.0-8957e5?style=for-the-badge&labelColor=0d1117)](LICENSE)

<br/>

[**Download**](#download) · [**Screenshots**](#screenshots) · [**Features**](#features) · [**Community**](https://t.me/+Y_63UGK8tgxjMjE0) · [**FAQ**](#faq) · [**Build**](#for-developers)

</div>

> [!IMPORTANT]
> **Keep official WhatsApp installed.**
> Wupp links as a companion device, not a replacement. You still need the official app on your phone to verify your account, start chats with unknown numbers, and keep your 14-day linked session alive.

---

<div align="center">

<h2><a id="screenshots"></a>Screenshots</h2>

<img src="assets/screenshots/chats.png" alt="Chats list" width="23%" />
<img src="assets/screenshots/chat.png" alt="Chat screen" width="23%" />
<img src="assets/screenshots/privacy.png" alt="Privacy settings" width="23%" />
<img src="assets/screenshots/calls.png" alt="Call settings" width="23%" />

</div>

---

## <a id="features"></a>What You Get

### Privacy
- **Ghost Mode:** Freeze your last seen and stay hidden while online.
- **Hide Ticks & Typing:** Turn off read ticks, voice-note played ticks, and typing/recording status globally or per chat.
- **Keep Deleted Messages:** Save deleted messages, statuses, and edit history on your phone.
- **App & Chat Lock:** Lock the app or individual chats, and hide contact names and profile photos inside chats.

### Calls & Media
- **In-App Voice & Video Calls:** Native encrypted calls inside Wupp with a draggable corner self-preview.
- **View-Once Media:** Open and send View-Once photos, videos, and voice notes.
- **Better Photos & Voice Notes:** Send up to 10 photos/videos at once with captions, pause/resume voice notes, and transcribe audio offline.

### Look & Feel
- **AMOLED & Glass UI:** Pure black default theme with smooth translucent bars and popups.
- **Custom Home Screen:** Pick Classic, iOS-style, or Compact layouts, change colors, and hide bottom tabs you don't use.
- **Stickers:** Create custom stickers in Sticker Studio and keep favorite stickers saved locally.

### Handy Extras
- **Better Groups:** `@` mention autocomplete, `@everyone` ghost mentions, member quick cards, and admin-only group support.
- **Locations, Contacts & QR:** Map preview cards, GPS sharing, native contact cards, and QR code scan/share.
- **Scheduled Messages & Drafts:** Schedule one-time or repeat messages and keep unsent drafts per chat.
- **Multi-Account & Easy Updates:** Switch between accounts and install signed updates right inside the app.

---

<div align="center">

<h2><a id="download"></a>Download</h2>

[![Download Latest APK](https://img.shields.io/badge/Download_APK-GitHub_Releases-2BC46D?style=for-the-badge&logo=github&logoColor=white)](https://github.com/hanzalaramz/Wupp/releases/latest)
&nbsp;
[![Track with Obtainium](https://img.shields.io/badge/Get_Updates-Obtainium-6750A4?style=for-the-badge&logo=android&logoColor=white)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/hanzalaramz/Wupp)

<sub>Use <code>arm64-v8a</code> on most modern phones, or <code>universal</code> on older 32-bit / x86 devices.</sub>

</div>

1. Keep official WhatsApp installed and logged in on your phone.
2. Download and install the latest APK from [Releases](https://github.com/hanzalaramz/Wupp/releases/latest) (Android 8.0+).
3. Allow the setup permissions, then link Wupp from **Linked devices** in official WhatsApp using a QR code or phone link code.

Updates notify you inside Wupp and install over your existing app without logging you out.

---

## Privacy & Safety

Wupp has **no ads, no analytics, and no tracking**. Your chats, media, and keys stay on your phone.

- Messages, calls, and media go straight between your phone and WhatsApp servers via `whatsapp-rust`.
- Built-in cooldowns, rate-limit backoff, unknown-number send warnings, and a 14-day heartbeat reminder help keep your session healthy. See [ARCHITECTURE.md](ARCHITECTURE.md) for the technical details.
- GitHub is only contacted when checking for updates or when you choose to open a bug report.

---

## <a id="faq"></a>FAQ

<details>
<summary><b>Can I uninstall official WhatsApp after linking?</b></summary>
<br/>
No. Keep it installed so your account stays verified and your 14-day linked session doesn't expire.
</details>

<details>
<summary><b>Why does Wupp warn before messaging a new unknown number?</b></summary>
<br/>
Messaging a brand-new number with no prior history from a linked device can trigger WhatsApp's Error 463 check. Starting new unknown chats from official WhatsApp first is safer.
</details>

<details>
<summary><b>Google Play Protect warns about Wupp. Is it safe?</b></summary>
<br/>
Play Protect warns about many apps installed from outside the Play Store, mostly because few people have installed that exact APK. Tap <b>Scan app</b>, or <b>More details &gt; Install anyway</b>. Every release is signed with the same key, and you can check the APK against <code>SHA256SUMS.txt</code> on the release page.
</details>

<details>
<summary><b>Where can I report bugs or suggest ideas?</b></summary>
<br/>
In Wupp, go to <b>Settings &gt; Updates &amp; GitHub Support</b> (or top-right menu &gt; <b>Report bug / Feedback</b>). You can also open a <a href="https://github.com/hanzalaramz/Wupp/issues">GitHub Issue</a> or post in <a href="https://github.com/hanzalaramz/Wupp/discussions">Discussions</a>.
</details>

---

## <a id="for-developers"></a>For Developers

<details>
<summary><b>Build from source</b></summary>

- `app/` holds the Kotlin + Jetpack Compose Android app (`com.wupp.app`, `minSdk 26`, `targetSdk 36`).
- `rustbridge/` holds the Rust JNI bridge built on [`whatsapp-rust`](https://github.com/oxidezap/whatsapp-rust).

Requires Rust (`aarch64-linux-android`), JDK 21, Gradle 9.6.1+, and Android SDK + NDK 27.

```bash
bash rustbridge/build-android.sh   # Windows: .\rustbridge\build-android.ps1
gradle assembleDebug
```

See [CONTRIBUTING.md](CONTRIBUTING.md), [CHANGELOG.md](CHANGELOG.md), and [SECURITY.md](SECURITY.md) for more.

</details>

---

## Disclaimer

Wupp is an independent source-available app and is not affiliated with or endorsed by WhatsApp LLC or Meta Platforms, Inc. Using unofficial companion clients may violate WhatsApp's Terms of Service and can risk account restrictions. Use it at your own risk.

## Credits & License

Built with [whatsapp-rust](https://github.com/oxidezap/whatsapp-rust), Jetpack Compose, Material 3, Room, Media3, CameraX, and Coil. Licensed under the [PolyForm Strict License 1.0.0](LICENSE). See [NOTICE.md](NOTICE.md).

- Call Audio Emoji `fbi_1` (`app/src/main/res/raw/call_emoji_fbi.wav`) is used under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) (`attribution_4`). All other bundled call audio emojis (`buzzer`, `cry`, `fart`, `meow`, `rimshot`) are CC0 / public domain.
