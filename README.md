# Ad-silence

> Silence ads in Accuradio, Spotify, Pandora, Soundcloud or Any App.

<p align="left">
  <br/>
  <a href="https://github.com/aghontpi/ad-silence/releases"><img src="https://img.shields.io/github/v/release/aghontpi/ad-silence?include_prereleases&style=flat-square&label=github-release" alt="github release"></a>
  <a href="https://f-droid.org/packages/bluepie.ad_silence/"><img src="https://img.shields.io/f-droid/v/bluepie.ad_silence?color=blue&include_prereleases&label=f-droid-release" alt="f-droid release"></a>
  <a href="https://android.izzysoft.de/repo/apk/bluepie.ad_silence"><img src="https://img.shields.io/endpoint?url=https://apt.izzysoft.de/fdroid/api/v1/shield/bluepie.ad_silence" alt="IzzyOnDroid release"></a>
  <a href="https://github.com/aghontpi/ad-silence/blob/master/LICENSE"><img src="https://img.shields.io/github/license/aghontpi/ad-silence?style=flat-square" alt="license"></a>
</p>

<p align="left">
<a href='https://play.google.com/store/apps/details?id=bluepie.ad_silence&pcampaignid=pcampaignidMKT-Other-global-all-co-prtnr-py-PartBadge-Mar2515-1'><img alt='Get it on Google Play' height="72px" src='https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png'/></a> 
<a href='https://f-droid.org/packages/bluepie.ad_silence/'><img alt='Get it on f-droid' height="72px" src='https://fdroid.gitlab.io/artwork/badge/get-it-on.png'/></a>
<a href='https://android.izzysoft.de/repo/apk/bluepie.ad_silence'><img alt='Get it on IzzyOnDroid' height="72px" src='https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroid.png'/></a>
</p>

## Features

- Mute ads on `Accuradio`, `Spotify` (full & lite versions), `Pandora`, `Soundcloud` or **`Any app` with custom App Option**
- Minimal UI, Lightweight & App size **less than 150KB**
- Turn it on or off from the **Quick Settings** panel
- **Pause muting** for 5, 15 or 30 minutes, it comes back by itself
- **Home screen widget** with the status and an on/off button
- **Test keywords** before saving them, or create one from a Debug Log entry
- **Backup & restore** your selected apps, keywords and delays
- **Statistics** show how many ad breaks were muted and for how long
- **Diagnostics** shows why an ad was or was not muted, with a report you can copy into an issue
- Debug log directly integrated in the app to help with easier debugging
- Supports casting (google chromecast..etc) 
- **Fully Configurable**: Edit preloaded apps, add new custom apps, and adjust keywords, mute delays or unmute delays for precise control.
- No inapp purchases or ads
- Open source

## Supported apps?

- **Custom Apps Support**: Ability to add, edit, and delete custom apps to be silenced.

> With the release of v0.7.0 and above, Ad-silence now supports custom apps with ability to add, edit, unmute delay and provide keywords specific to the app. 

|     app      | support |
|:------------:| :-----: |
|  Accuradio   |   yes   |
|   Spotify    |   yes   |
| Spotify Lite |   yes   |
|  Soundcloud  |   yes   |
|    Tidal     |   yes   |
|   Pandora    |   yes   |
|   JioSaavn  |   yes   |
| **Any app**  |   yes   |

## Custom Apps

You can now add any app to Ad-silence to mute its notifications.

Wiki: https://github.com/aghontpi/ad-silence/wiki/Custom_App_Wiki

1. Open Ad-silence.
2. Grant notification access when asked. If Android blocks it, follow the [permission help](https://github.com/aghontpi/ad-silence/wiki/Restricted-Setting-or-Unable-to-grant-notification-permission).
3. Click on "Select Apps" button.
4. Scroll down to the bottom and click on "Add Custom App" button.
5. Enter the name, **Package Name** of the app (e.g., `com.example.radio`).
6. Enter **Keywords** to trigger muting only on specific notifications. Use `allow-keyword-empty` if an ad notification has an empty title, text, and subtext.
7. (Optional) Enter **Mute Delay** to wait before muting, so the end of a song isn't cut off when crossfade is on.
8. (Optional) Enter **Unmute Delay** to wait before unmuting (useful for some apps).
9. Click on "Save" button.

**Mute Delay and Unmute Delay** (Mute Delay is available from v0.8.2):

<p>
<img src="./sample/mute_delay.png" alt="Mute Delay and Unmute Delay in the app editor" height="auto" width="400px"/>
</p>

> **Note:**
> - The app will be muted if the notification contains a keyword, or if all three text fields are empty and `allow-keyword-empty` is configured.
> - Will unmute the app if the notification does not contain the keywords.

> **Editing:**
> - click on "select apps" to view custom apps
> - click on the edit icon to edit it.
> - Enter the new name, **Package Name** of the app (e.g., `com.example.radio`).
> - Enter **Keywords** to trigger muting only on specific notifications. `allow-keyword-empty` also works when editing an app.
> - (Optional) Update **Mute Delay** and **Unmute Delay**.
> - Click on "Save" button.

> **Deleting:**
> - click on "select apps" to view custom apps
> - click on the delete icon to delete it.

## Quick Settings

Turn Ad-silence on or off without opening the app (Android 7 and above, from v0.8.2).

Wiki: https://github.com/aghontpi/ad-silence/wiki/Quick-Settings

1. Pull down the panel from the top of the screen and open its edit screen.
2. Add the **Ad-silence** button.
3. Tap it to turn Ad-silence on or off.

<p>
<img src="./sample/quick_settings.png" alt="Ad-silence button in Quick Settings" height="auto" width="480px"/>
</p>

## Home screen widget

From v0.8.2, you can add Ad-silence to your home screen: hold an empty spot, tap **Widgets** and choose **Ad-silence**.

It shows whether Ad-silence is listening for ads. The button turns it off or on, or ends a pause. Tap the text to open the app.

<p>
<img src="./sample/widget.png" alt="Home screen widget, listening and paused" height="auto" width="400px"/>
</p>

## Pause muting

From v0.8.2, tap **Pause muting** in the app and choose `5 minutes`, `15 minutes` or `30 minutes`. Ads are heard until the time is over, then muting comes back by itself. To end the pause earlier, tap **Resume now** or the Quick Settings button.

<p>
<img src="./sample/pause.png" alt="Pause muting choices" height="160px" width="auto"/>
</p>

## Allow background activity

Some phones stop Ad-silence when the screen is off, so ads are not muted. From v0.8.2, tap **Allow background activity** in the app, open the battery option and choose `Allow background activity`, `Unrestricted` or `No restrictions`. The name is different on each phone.

Wiki: https://github.com/aghontpi/ad-silence/wiki/Allow-background-activity

<p>
<img src="./sample/1.png" alt="Allow background activity button in the app" height="400px" width="auto"/>
</p>

## Keyword tools

From v0.8.2, two tools help when an ad is not recognised:

- **Test keywords** in the app editor: type what a notification says and tap **Check** to see if your keywords catch it.
- **Hold an entry in the Debug Log**: choose the text that belongs to the ad, keep only the keyword, and save it in the editor.

Wiki: https://github.com/aghontpi/ad-silence/wiki/Custom_App_Wiki

<p>
<img src="./sample/test_keywords.png" alt="Test keywords screen" height="300px" width="auto"/>
</p>

## Backup & restore

From v0.8.2, tap **Backup & restore** in the app. **Export** saves your selected apps, keywords and delays to a file, for example to use them on another phone. **Import** loads them again and asks before it replaces the current ones. Logs and statistics are not in the file.

<p>
<img src="./sample/backup.png" alt="Backup and restore screen" height="200px" width="auto"/>
</p>

## Statistics

From v0.8.2, tap **Statistics** in the app to see how many ad breaks were muted and the time without sound. Ads played one after another count as one break. The numbers stay on your phone, and **Reset** clears them.

<p>
<img src="./sample/statistics.png" alt="Statistics screen" height="200px" width="auto"/>
</p>

## Diagnostics

From v0.8.2, tap **Diagnostics** in the app to see what Ad-silence decided and why, for example `Ad matched`, `Mute command sent` or `App disabled in Select apps`. It does not keep song titles or notification text.

When you report a problem, tap **Copy report** and paste it into the issue.

Wiki: https://github.com/aghontpi/ad-silence/wiki/Diagnostics

<p>
<img src="./sample/diagnostics.png" alt="Diagnostics screen" height="240px" width="auto"/>
</p>

## Debug Log

You have to enable the debug log in the app to see the logs.

- See the lifecycle events of the app in the app (incase if its not working, its easier to identify the issue).
- See all the logs of the service (notification listener) in the app .
- See all the notifications parsed by the service.
- Each debug logs is timestamped, gives out the parsing decision it made (like what it matched against and whether it matched or not).
- View **Casting Information** specific to the current session:
  - **Endpoint**: Shows the active router name and volume.
  - **Session**: Displays the media controller package, playback type (Remote/Local), volume control mode, and volume levels.
- **Test Mute/Unmute**: A button to manually toggle mute on the active media stream (works for both local playback and casting sessions) to verify if the app can control the volume.

You can keep the debug log enabled always, it will not affect the performance of the app, only the recent 100 logs are stored in memory.

## Motivation

- Ad blocker for `Accuradio android` is not available.
- wanted a **lightweight** & **non bloat** app with size lessthan **_200KB_**
- Runs forever in the background with absolute minimal resources
- wanted a minimal ui
  - below is the Total UI of the app.
  <p>
    <img src="./sample/1.png" alt="enable" height="400px" width="auto"/> 
    <img src="./sample/2.png" alt="configure apps" height="400px" width="auto"/> 
    <img src="./sample/3.png" alt="add custom app with mute and unmute delay" height="400px" width="auto"/>
    <img src="./sample/4.png" alt="custom apps" height="400px" width="auto"/> 
    <img src="./sample/5.png" alt="edit custom apps" height="400px" width="auto"/> 
    <img src="./sample/6.png" alt="edit custom apps" height="400px" width="auto"/> 
  </p>

## How this works

This is possible because of `NotificationListenerService` on `android`. Granted, the user gave permission to this setting.

- While music is playing, the following notification is present.

<p>
<img src="./sample/ad_playing.png" alt="ad notification" height="auto" width="480px"/> 
</p>

- I then parse the notification and stop it from playing.

## Track Project Status

- [Trello](https://trello.com/b/8XJDVbdo/ad-silence-android)

## Donation Links

- [https://www.buymeacoffee.com/aghontpi](https://www.buymeacoffee.com/aghontpi)
- [https://ko-fi.com/aghontpi](https://ko-fi.com/aghontpi)

## Built with

- [Kotlin](https://kotlinlang.org/)
