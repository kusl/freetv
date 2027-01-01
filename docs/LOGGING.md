# Logging

Open Settings, then Logs, to read, share, save or clear the log. The same lines go to Logcat with tags that start with `FreeTV/`:

```bash
adb logcat -s 'FreeTV/App' 'FreeTV/Player' 'FreeTV/Cast' 'FreeTV/Relay' 'FreeTV/Playlist' 'FreeTV/Backup' 'FreeTV/Log'
```

## Content

| Tag | Events |
| --- | --- |
| `App` | App version, device, Android version, crashes with stack traces, how the previous process ended |
| `Playlist` | Number of channels, source, network or cache, duration, failures |
| `Player` | Opened channel, state changes, video and audio format, dropped frames, load errors, playback errors |
| `Cast` | Session changes, chosen route, receiver errors, switch to the relay |
| `Relay` | Start and stop, every request with status, host, size and duration |
| `Backup` | Imports, and imports or exports that failed |
| `Log` | Problems with the log itself |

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
