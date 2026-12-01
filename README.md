# FireCast 0.1 (experimental)
Ad-free native Java prototype for a Fire 7 (2017) / Fire OS 5. No advertising SDK, analytics, account, or external libraries. Android 5.0+ (API 21); targets API 22. Landscape interface with a dark lavender theme.

## Build
This is **source code**, not a compiled APK. The Android SDK was unavailable in the creation environment, so it has not been compiled or tested. Upload the contents of this folder (including `.github`) to your GitHub repository. The included workflow runs automatically on push, or manually from Actions > Build FireCast APK > Run workflow. If it succeeds, download the FireCast-debug artifact and extract app-debug.apk. Alternatively use Android Studio with JDK 17 / Gradle 8.7 / SDK 35, or run `gradle :app:assembleDebug` with those installed. Debug signing is for testing only.

## Try
Enable Wi-Fi. Open FireCast, select Advertise, then Wireless DeX on the Samsung device. The receiver attempts to publish Wi-Fi Display sink metadata using the legacy hidden API and starts peer discovery. If Fire OS refuses it, standard apps may not be able to advertise at all. Manual IP mode is for a source that has already opened a WFD RTSP server on port 7236; it does not cause a Samsung phone to start DeX. If the phone owns the Wi-Fi Direct group, the app attempts to connect automatically. When Fire owns the group, the source address must be entered manually.

## Limits
Experimental implementation: RTSP negotiation, RTP/UDP MPEG-TS, PAT/PMT and H.264 PES decoding to MediaCodec. Advertises baseline 640x480p60 only as an initial compatibility experiment; does not guarantee DeX will accept that mode. No audio playback (advertises LPCM but discards it), HDCP, touch forwarding, jitter/reordering, RTCP feedback, or robust multi-packet PSI / arbitrary access-unit assembly. The video path assumes one H.264 access unit per PES. Android 5 device decoders and Wi-Fi drivers may reject this approach. The code does not bypass restricted OS permissions. No claims of verified interoperability. Build and hardware test are required.
