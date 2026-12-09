# SpotWear

A standalone **Wear OS 3+** / **OPPO Watch** Spotify client built with **Kotlin**, **Jetpack Compose**, **Wear Compose Material 3 (`1.5.6`)**, and an embedded **Rust `librespot v0.8`** native audio engine, bringing a **Material 3 Expressive (M3E)** interface inspired by [NetMusicLite](https://github.com/windzhou999/netmusiclite).

基于 **Kotlin + Jetpack Compose + Wear Compose Material 3 (`1.5.6`)** 与内嵌 **Rust `librespot v0.8`** 原生音频引擎打造的 **Wear OS 3+ / OPPO Watch 独立端 Spotify 客户端**，界面与动态交互灵感源自并还原 [NetMusicLite](https://github.com/windzhou999/netmusiclite) 的 Material 3 Expressive 体系。

---

## Key Features / 核心特性

- **Material 3 Expressive UI & Horologist Scallop Player / M3E 瀑布流主页与扇贝波浪播放器**
  - Waterfall home feed (`M3eHomeScreen`) with top Search & Now Playing `ButtonGroup`, multi-stop gradient hero card, 2-column recommendation grid, right-edge curved scroll indicator, and swipe-left arc sidebar.
  - 10-petal scallop play/pause button (`RoundedPolygon.pillStar`) with a phase-locked wavy circular progress ring (`M3eHorologistPlayerScreen` + `HorologistScallop`), smooth `withFrameNanos` rotation when playing, rotary crown volume control, and spring `PressMotion` feedback.
- **Monet HCT Dynamic Cover Theming & Backdrops / HCT 莫奈动态取色与三种播放背景**
  - 4-bit quantized RGB histogram + Material Color Utilities `Hct` / `TonalPalette` (`ColorExtract.kt`) to derive adaptive tonal palettes from album artwork.
  - Three selectable backdrop modes (`CoverBackdropEngine.kt`): **Ambient Color (取色氛围)**, **Cover Blur (封面模糊 — 2D Gaussian blur + vertical lighting + WCAG normalization)**, and **Pure Black OLED (纯黑 OLED)**.
- **Spotify Connect Remote Control / Spotify Connect 远程控制**
  - Built-in interactive **Demo Mode** out of the box, plus full **Spotify Web API** integration (PKCE OAuth 2.0, playlists, liked tracks, search, queue, shuffle/repeat, sleep timer, and Connect device switching/playback control).
- **Watch Speaker Direct Playback (`librespot v0.8` JNI + `AudioTrack`) & Full-Length Fallback / 手表扬声器直出与全曲兜底外放**
  - Embedded Rust `librespot v0.8` (`rust-audio/`, patched `librespot-core` for OAuth/login5/Android cache `tmp_dir`) bridged via JNI (`LibrespotNativeBridge`) into Android `AudioTrack` (`WatchSpeakerAudioEngine`, 44.1 kHz stereo PCM16).
  - **Dual-token authentication** (`access_token` for Web API + optional `audio_access_token` / `audio_refresh_token` for `librespot` audio sessions).
  - **Automatic full-length fallback (`NewPipeAudioResolver` + `PreviewFallbackPlayer`, v1.1.0)**: when newer Spotify accounts encounter server-side `AudioKey(0, 1)` restrictions (`LocalAudioEvent.Unavailable`), SpotWear automatically matches full-length DRM-free YouTube Music M4A audio via `NewPipeExtractor` and streams it through an `OkHttpMediaDataSource` into Android `MediaPlayer` (falling back to Spotify `preview_url` / iTunes Search 30s preview if unavailable), with a session fast-path so subsequent tracks switch directly without waiting for `librespot` to time out.
- **OPPO Watch (`OWW231`) & Multi-ABI Compatibility / OPPO Watch 与多架构兼容**
  - Prebuilt native `libspotwear_audio.so` included for `arm64-v8a`, `armeabi-v7a` (OPPO Watch `OWW231`), and `x86` (Wear OS emulators).
  - Configured with `Theme.DeviceDefault.NoActionBar` fullscreen styling, `com.google.android.wearable` marked `required="false"`, and `com.google.android.wearable.standalone=true`.

---

## Project Structure / 项目结构

- `app/` — Kotlin / Wear Compose M3E UI, ViewModel, Spotify Web API & PKCE auth, `AudioTrack` & `PreviewFallbackPlayer`, unit & Robolectric screenshot tests.
- `app/src/main/jniLibs/` — Prebuilt `libspotwear_audio.so` (`arm64-v8a`, `armeabi-v7a`, `x86`) so Gradle builds work without Rust/NDK installed.
- `rust-audio/` — Rust `spotwear_audio` crate (`librespot v0.8` + `patches/librespot-core` + `Cargo.lock`).

---

## Build & Test / 构建与测试

Prebuilt native `.so` libraries are already checked into `app/src/main/jniLibs/`, so you can build and test directly with Gradle (JDK 17+ / Android SDK 36):

仓库已内置三架构原生 `.so` 库，无需安装 Rust/NDK 即可直接通过 Gradle 构建与测试：

```bash
# Linux / macOS
./gradlew assembleRelease testDebugUnitTest

# Windows PowerShell
.\gradlew.bat assembleRelease testDebugUnitTest
```

Release APK output / Release APK 输出路径：
- `app/build/outputs/apk/release/app-release.apk`

### Optional: Rebuild Rust Native Audio Engine / 可选：重新编译 Rust 原生音频库

If you modify `rust-audio/`, install Rust targets (`aarch64-linux-android`, `armv7-linux-androideabi`, `i686-linux-android`), `cargo-ndk`, and Android NDK, then run:

```powershell
cd rust-audio
cargo ndk -t armeabi-v7a -t arm64-v8a -t x86 -P 30 -o ..\app\src\main\jniLibs build --release
```

---

## Install & Login / 安装与登录提示

1. **Install APK via ADB / 通过 ADB 安装 APK**

   ```bash
   adb install -r app/build/outputs/apk/release/app-release.apk
   ```

2. **PKCE OAuth Login / 账号授权登录**
   - Open **Settings (设置)** in SpotWear, enter your Spotify Developer **Client ID** (configure redirect URI `spotwear://callback` in the Spotify Developer Dashboard), and tap sign-in to authorize via paired phone browser (`RemoteActivityHelper`) or on-watch browser.

3. **ADB Deep-Link Token Injection Tip (For Testing / Headless Watches) / ADB 调试免浏览器注入提示**
   - For headless watches or quick testing without a phone companion browser, `MainActivity` also accepts `spotwear://callback` deep links with query parameters (`access_token`, optional `refresh_token`, `expires_in`, and optional dual-token `audio_access_token` / `audio_refresh_token` / `audio_client_id`). Never commit real tokens to the repository:

   ```bash
   adb shell am start -a android.intent.action.VIEW \
     -d "spotwear://callback?access_token=<YOUR_WEB_API_TOKEN>&refresh_token=<YOUR_REFRESH_TOKEN>&audio_access_token=<OPTIONAL_AUDIO_TOKEN>" \
     com.spotwear.app
   ```
