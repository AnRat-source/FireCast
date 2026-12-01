# FireCast 0.4 experimental
Ad-free Java Miracast receiver for Android 5.0+ / Fire OS 5. Includes the v0.3 video aspect and LPCM stereo playback changes and v0.2 automatic Wi-Fi Direct peer lookup.

## Build on Windows
Install Android SDK 35, Build Tools 34.0.0, JDK 17 and Gradle 8.7. Open in Android Studio or run `gradle :app:assembleDebug` from the project root. APK: `app/build/outputs/apk/debug/app-debug.apk`. To overlay an existing checkout, preserve its local configuration and Gradle wrapper/workflow if present.

## Touch controls
Advertise, then select FireCast from Wireless DeX. FireCast offers generic UIBC single touch / mouse input, and connects only to the current source at the port selected by that source. When the source accepts and enables UIBC, tap or drag the visible video. Coordinates are scaled to the decoded video resolution. Press the tablet's Back button to show the FireCast controls. If input is unavailable, video continues and tapping the video opens controls as before.

## Limitations
The pure Java UIBC packet encoding was tested locally; the full Android application was not compiled or tested on hardware. Samsung must accept generic UIBC; some versions may support only another input mode or no input at all. Single-pointer gestures only, no keyboard or HIDC. Existing experimental video/audio limitations still apply (no precise A/V synchronization, HDCP or robust transport reordering). No additional permissions, rooting, or companion app required by the added UIBC code.
