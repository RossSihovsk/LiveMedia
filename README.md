# 🎵 LiveMedia: Always-On Media Control

[![Download APK](https://img.shields.io/badge/Download-Latest%20APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/RossSihovsk/LiveMedia/releases)
[![View Releases](https://img.shields.io/badge/GitHub-Releases-24292F?style=for-the-badge&logo=github)](https://github.com/RossSihovsk/LiveMedia/releases)

## 🌟 Project Goal

The goal of **LiveMedia** is to turn Android media playback into a **persistent, glanceable, and interactive experience**. LiveMedia creates an ongoing media notification with track details and playback controls, and can show a compact status-bar live update. It is designed for **Android 16 and newer**, with a preference for Google Pixel phones.

Selected performance and notification refinements are adapted from [NewLiveMedia](https://github.com/stonepulse/LiveMedia). LiveMedia keeps its original purpose and permission flow, with a redesigned dark Material 3 settings experience.

Tap the status-bar pill to open the expanded notification:

| Status-bar pill interaction | Expanded notification interaction |
| :---: | :---: |
| ![Demo of tapping the LiveMedia status-bar pill](docs/assets/status-bar-pill-interaction.gif) | ![Demo of opening the full LiveMedia notification](docs/assets/expanded-notification-interaction.gif) |

## 🛠️ Code Description

The codebase is organized into the following key modules:

- **`lockscreen`**: Tracks screen lock and unlock state, hides the notification while locked by default, and refreshes it after unlock.
- **`media`**: Tracks active media sessions and playback state, loads album artwork, and maps known media apps to their icons.
- **`notification`**: Listens for media notifications, builds and updates the LiveMedia notification, and dispatches playback controls.
- **`qs`**: Detects Quick Settings and notification-shade visibility so the notification can be hidden when the related setting is enabled.
- **`ui`**: Provides sequential permission setup, the Material 3 settings screen with sticky live/static preview, and app selection.
- **`storage`**: Persists notification content and visibility preferences.
- **`permission`**: Checks notification listener, notification posting, and optional accessibility permissions.
- **`utils`**: Provides notification styling, progress formatting, and shared helpers.

### Architecture

The architecture follows the same core flow as NewLiveMedia: the listener observes player changes, the media manager tracks the active session, artwork is cached, and the notification view model posts updates. This diagram reflects LiveMedia's current components; NewLiveMedia-only features such as `MetricStyle` are not included.

```mermaid
flowchart LR
    Player[Media app] -->|MediaSession and player notification| Listener[MediaNotificationListenerService]
    Listener --> Manager[MediaStateManager]
    Manager -->|Track and playback state| ViewModel[NotificationViewModel]
    Artwork[AlbumArtCache] -->|Artwork and accent color| ViewModel
    Shade[QSStateListener] -->|Optional shade visibility| ViewModel
    Scheduler[NotificationUpdateScheduler] -->|Scheduled refresh| ViewModel
    ViewModel -->|Build and post notification| SystemUI[Android NotificationManager and SystemUI]
```

## 🚀 Setup and Permissions

The first-run setup keeps the original order:

1. **Notification Listener** — allows LiveMedia to read active media sessions and their track details.
2. **Post Notifications** — tap the on-screen button to allow LiveMedia to publish its media notification.
3. **Accessibility (optional)** — lets LiveMedia detect when Quick Settings or the notification shade is open. You can skip this step.

After setup, start music in a supported player. The custom notification is hidden while the phone is locked by default and refreshed after unlock. Enabling the optional shade-hiding setting requires Accessibility access.

### Live Updates

LiveMedia requests Android to promote its ongoing notification into a status-bar live update. Some device manufacturers may require enabling **Live Updates** in the app's notification settings. This is separate from the first-run permission flow.

## 📥 Installation

**Download the latest APK:**

[![Download from GitHub Releases](https://img.shields.io/badge/Download%20from-GitHub%20Releases-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/RossSihovsk/LiveMedia/releases)

Or clone the repository and open it in Android Studio:

```bash
git clone https://github.com/RossSihovsk/LiveMedia.git
cd LiveMedia
```

Requirements: **Android SDK Platform 37**, **JDK 17**, and a device running **Android 16 or newer** (minimum SDK 36). To build a debug APK:

```bash
./gradlew :app:assembleDebug
```

**Application ID:** `com.ross.livemedia`

## 🌍 Localization

LiveMedia uses the device language when available and defaults to English otherwise. The settings, setup, and app-selection UI are available in these languages:

| Language | Locale | Native name |
| :--- | :---: | :--- |
| English | `en` | English (default) |
| Ukrainian | `uk` | Українська |
| German | `de` | Deutsch |
| Spanish | `es` | Español |
| Polish | `pl` | Polski |
| Hindi | `hi` | हिन्दी |
| Chinese (Simplified) | `zh` | 简体中文 |
| Japanese | `ja` | 日本語 |
| French | `fr` | Français |
| Indonesian | `id` | Bahasa Indonesia |

## 🎨 Customization & Supported Apps

The settings preview stays pinned while you scroll. It mirrors the current song during playback and switches to the static demo when no song is playing or playback is paused.

**Notification content:** Choose whether to show album art, artist, album, provider, timestamps, progress, and playback buttons. The progress accent follows album art when a color can be extracted. The output-button option replaces Previous with Android's audio device picker.

**Status-bar pill:** Choose the song title, elapsed time, or remaining time. Long titles can scroll and remain within Android's seven-character limit.

**Visibility:** Optionally hide the notification when Quick Settings or the notification shade is open, when playback is paused, or when another app has an active Live Update. Accessibility access is required for shade detection.

**Supported media players:** LiveMedia works with Android media sessions. Built-in provider icons are available for Spotify, YouTube, YouTube Music, SoundCloud, Apple Music, Deezer, TIDAL, Amazon Music, Telegram, exteraGram, AyuGram, Netflix, Twitch, NotebookLM, Qobuz, and USB Audio Player PRO. Other compatible players can use the generic media icon. Choose which apps LiveMedia should handle in **Settings → Select Apps**.

See the [provider list and package matching](app/src/main/java/com/ross/livemedia/media/MusicProvider.kt).

## 📸 Screenshots

### Media notification

These examples show different tracks and album-art colors:

| Amber artwork accent | Rose artwork accent | Violet artwork accent |
| :---: | :---: | :---: |
| ![LiveMedia notification with an amber album-art accent](docs/assets/notification-orange-accent.png) | ![LiveMedia notification with a rose album-art accent](docs/assets/notification-red-accent.png) | ![LiveMedia notification with a violet album-art accent](docs/assets/notification-purple-accent.png) |

### Settings and preview

| Active playback | No music or paused |
| :---: | :---: |
| ![LiveMedia settings with the active song in the sticky notification preview](docs/assets/settings-live-preview.png) | ![LiveMedia settings with the static demo notification preview](docs/assets/settings-static-preview.png) |

## ⭐ Star History

[![Star History Chart](https://api.star-history.com/svg?repos=RossSihovsk/LiveMedia&type=date&legend=top-left)](https://www.star-history.com/#RossSihovsk/LiveMedia&type=date)
