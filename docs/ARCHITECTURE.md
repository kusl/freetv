# Architecture

## Modules

| Module | Type | Purpose |
| --- | --- | --- |
| `:app` | Android application | Everything the user sees, playback, casting and storage |
| `:relay` | Plain Kotlin library | HTTP server that passes a stream from the internet to the TV |

`tools` has the Python script that writes the catalog and the channel details. It uses only the standard library and is not part of the app.

The relay knows nothing about Android, so its tests use real sockets and run in seconds.

## Packages in `:app`

| Package | Content |
| --- | --- |
| `catalog` | Loads `catalog.json` and gives its entries titles, flags and icons |
| `playlist` | M3U parser, download and cache, channel details, search for alternative streams |
| `data` | Room database, recent channels, settings, CSV import and export |
| `playback` | Playback service, channel queue, recovery from errors, cast routing |
| `log` | Log file, address redaction, crash and exit records |
| `ui` | Compose screens |

`AppContainer` creates the shared objects. There is no dependency injection framework, because one small class does the job.

## From a playlist to the screen

1. `Catalog` has one or more playlist addresses for each entry.
2. `PlaylistRepository` downloads them in parallel. OkHttp keeps them in a 32 MB disk cache. If a download fails, the saved copy is used and the screen says so.
3. `M3uParser` produces `Channel` objects with name, address, logo, HTTP headers, type, categories and station id.
4. `ChannelsViewModel` filters by text and category.
5. Opening a channel puts the visible list into `PlaybackQueue` and sends the channel to `PlaybackService` through a `MediaController`.

## Playback

`PlaybackService` is a Media3 `MediaSessionService`. It owns one player made of three layers:

1. `QueuePlayer` adds previous and next channel. The commands work from the player, the notification, a headset and a watch.
2. `CastPlayer` switches between the phone and the TV. It is left out when Google Play services are missing.
3. `ExoPlayer` plays on the phone. `ChannelMediaSourceFactory` gives every channel its own HTTP headers.

Channels travel between the layers as JSON inside the media item, so the receiver, the notification and the app agree on what is playing.

### When a stream fails

`PlaybackSupervisor` listens to `ExoPlayer` and decides what happens:

| Situation | Reaction |
| --- | --- |
| The stream played before and then failed | Up to three new attempts after 1, 3 and 8 seconds. The count starts again after 30 seconds of playback |
| The phone is offline | Playback starts again when the connection returns |
| The address has no file extension and the content is unknown | One attempt as HLS |
| Anything else | The player names the reason |

`problemOf` turns an exception into one of the reasons in `PlaybackProblem`. `StreamErrorPolicy` stops asking for a file after the second 4xx answer, so a dead channel is reported quickly. `AlternativeStreams` looks for another stream of the same station in the open list and then in the playlist of the channel. The button appears only when there is one.

The result is stored with the recent channels. A channel that failed in the last three days has a "did not play" badge in every list.

### In the background

When the app goes to the background, local playback pauses unless background playback is on. Returning to the app continues it. Casting always continues.

Channels on YouTube and a few other sites are web pages. `webPlaybackUrl` has the list of these sites. They open in a `WebView` and cannot be cast.

## Storage

| Data | Place |
| --- | --- |
| Favorites, the last 100 channels, own links, streams that need the relay | Room database `freetv.db` |
| Settings | DataStore `settings` |
| Playlists and logos | Cache folder |
| Log | `no_backup/logs`, never part of a backup |

Room schemas are exported to `app/schemas` and committed, so that migrations can be written and tested. Version 2 added recent channels and the station id of favorites.

## Network rules

Clear-text HTTP is allowed, because many public streams still use it. Certificate checks are never turned off.
