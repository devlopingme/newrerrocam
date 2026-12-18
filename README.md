# RetroCam

Retro digicam / film / dreamy camera app for Android (Android 10+).

## Get the APK (no Android Studio needed)

1. Create a new **empty** repo on github.com (any name, private is fine).
2. Upload everything in this folder to it. Easiest: on your computer, unzip, then drag all files and folders (including the hidden `.github` folder) into the repo page using "Add file > Upload files".
3. Open the repo's **Actions** tab. The "Build APK" workflow starts by itself (or press "Run workflow").
4. After about 5 to 8 minutes, open the finished run and download **RetroCam-APK** at the bottom. Unzip it to get `app-debug.apk`.
5. Send the APK to your phone, tap it, and allow "install unknown apps" when asked.

If the build fails, open the failed step, copy the red error text, and send it to Claude to fix.

## Modes

- **NORMAL**: plain camera, no filter.
- **FILTER**: 60+ presets in 7 categories (Digicam, Film, Dreamy, Light Leak, VHS, Tones, Frames), live preview. EDIT lets you change every setting and SAVE AS PRESET creates your own (find them under "Mine", long-press to delete).
- **PRO**: no filter, manual EV, zoom, ISO, shutter, focus and white balance.

Photos are saved to Pictures/RetroCam.

## Notes

- Live preview shows colour grade, blur, grain, dust, light leaks, vignette, date stamp and frames. Glow (bloom) is also shown live (at a lower resolution, so it is an approximation of the saved photo). Hold HOLD = ORIGINAL to compare with the unfiltered view.
- Manual ISO / shutter / focus depends on what your phone's camera allows.
