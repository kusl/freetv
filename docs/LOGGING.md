# Logging

Open Settings, then Logs, to read, share, save or clear the log. The same lines go to Logcat with tags that start with `FreeTV/`:

```bash
adb logcat -s 'FreeTV/App' 'FreeTV/Network' 'FreeTV/Player' 'FreeTV/Cast' 'FreeTV/Relay' 'FreeTV/Playlist' 'FreeTV/Details' 'FreeTV/Library' 'FreeTV/Backup' 'FreeTV/Log'
```

Saved and shared logs are named after the current date and time, for example `freetv-log-2027-01-31_18-30-00.txt`, so a new one never replaces an old one. They start with the time of the export, the app version, the device, the language and the time zone. Times in the log are local times.

The screen shows the newest entry first. **Problems** hides everything except warnings and errors.

## Content

| Tag | Events |
| --- | --- |
| `App` | App version, device, Android version, language, time zone, crashes with stack traces, how the previous process ended |
| `Network` | Type of connection, and every change of it |
| `Playlist` | Number of channels, source, network or cache, duration, failures |
| `Player` | Opened channel, time until it plays, stalls of a second or more, video and audio format, dropped frames, load errors, playback errors, reconnections, why the app gave up, and a summary when a channel is closed |
| `Details` | Channel details that could not be read |
| `Library` | Favorites that moved to a new address |
| `Cast` | Session changes, chosen route, receiver errors, switch to the relay |
| `Relay` | Start and stop, every request with status, host, size and duration |
| `Backup` | Imports, and skipped rows, imports or exports that failed |
| `Log` | Problems with the log itself |

Errors that are normal for internet streams, such as a missing file or a lost connection, take one line with the original cause. Everything else gets a full stack trace.

## Privacy

Addresses are shortened to scheme, host and port before anything is written. Paths, queries, user names, passwords and relay tokens never reach the log. Channel names do, so look at a log before you share it in public.

Nothing is uploaded. The files are in the private storage of the app and are left out of backups.

## Size

The log is two files of about 1 MB each. When the first is full, it replaces the second.

Lines have the form `time level tag: message`, where the level is `I`, `W` or `E`.

Release builds are shrunk. To read a stack trace from a release, use the `mapping` file attached to that release:

```bash
gunzip mapping-VERSION.txt.gz
"$ANDROID_HOME/cmdline-tools/latest/bin/retrace" mapping-VERSION.txt crash.txt
```
