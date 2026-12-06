# Float Image

Floating images, GIFs, videos, text and a live chat window that stay on top of other apps. Android 9+.

## Get the APK (no computer needed)
1. Create a GitHub repo. Upload the CONTENTS of this folder to the repo root
   (so `settings.gradle.kts` is at the top and `.github/workflows/build.yml` exists).
   If the web uploader skips `.github`: Add file > Create new file, type
   `.github/workflows/build.yml` as the name and paste the file contents.
2. Open the Actions tab. "Build APK" starts by itself (or press Run workflow).
3. When it is green, download `FloatImage-apk` from the run, or use the newest Release on the repo page.
4. If it fails, the top of the run page lists the first errors, and `build-log` has the full log.

## Live tab: YouTube setup (one time, about 5 minutes)
The app uses YouTube's official API, so Google needs to know your app exists.
1. Go to console.cloud.google.com and create a project.
2. APIs and Services > Library > turn on "YouTube Data API v3".
3. APIs and Services > OAuth consent screen: choose External, fill the app name and your email,
   and add your own Google account under Test users.
4. APIs and Services > Credentials > Create credentials > OAuth client ID >
   Application type: "TVs and Limited Input devices". Copy the Client ID and Client secret.
5. In the app: Live tab > YouTube > API keys > paste both > Save. Then tap Log in,
   open the page it shows, type the code it gives you, and approve.
Notes: the live check only sees broadcasts on the channel you log in with. Reading chat uses
YouTube quota (about 10,000 units per day for free), roughly 2 to 3 hours of chat per day.

## TikTok
TikTok has no official API for apps to log in, check live status or read chat.
The app can guess from a public web endpoint whether a username is live (experimental, may break),
but TikTok chat cannot be shown.

## Viewers and the chat window
Viewers only see your overlays if your stream captures your screen (screen sharing, or a streaming app).
A normal front-camera TikTok or YouTube live only shows the camera. Anything you hide from yourself
is hidden from a screen capture too, because you and the stream see the same screen.

## Code map (app/src/main/java/com/floatimage/app)
| File | Job |
|------|-----|
| MainActivity.kt | The menu: 6 tabs (Home, Edit, Animate, Scenes, Live, Tools) |
| Overlays.kt | Every floating item: touch, animations, timing, snap, taps, presets, portrait/landscape layouts |
| ChatWindow.kt | Movable live chat window and the "you are live" prompt |
| LiveMonitor.kt | Checks if you are live and feeds chat |
| YouTube.kt / TikTok.kt / Net.kt | Accounts and web requests |
| Particles.kt | Confetti, hearts, stars, fire, money, snow, party |
| Scenes.kt | Save, load, export and import setups (both orientations) |
| TextRender.kt | Turns typed text into an image |
| OverlayService.kt | Keeps everything alive, handles rotation |

## Making a scene (Scenes tab)
1. Tap "Want to make your scene?" and choose Yes, then Portrait or Landscape (the screen turns to match).
2. Tap Add photo, pick your photos and drag each one to its spot.
3. Tap Save and name it. Every spot is saved and the photos leave the screen.
4. Tap Summon Scene any time, live or not, to bring them back. Edit brings them back so you can change and save again.

## Gestures on a floating image
- Drag to move, pinch to resize, twist with two fingers to rotate.
- Tap once: its tap effect. Double tap: close it. Triple tap: lock it in place (its touch area shrinks to exactly the picture and it can no longer be dragged); triple tap again to unlock.
- Add several images or GIFs at once with Add photo (it opens a gallery inside the app that lists your photos, GIFs and videos, not the Files app; the first time it asks for photo access); each one lands in its own spot.
