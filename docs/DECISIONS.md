# Decisions

The rewrite started with a [plan from Gemini](llm/vendor/gemini/1.md). Each point was checked against the current code and documentation of the libraries. This is what was kept, what was not and why.

## Kept from the plan

- Jetpack Compose, one activity, Media3, Room, DataStore, OkHttp and Coil
- Android 13 as the oldest supported version
- A relay on the phone with a token, a list of allowed folders and CORS headers
- Google's copy of Maven Central
- A signed APK for each push to `master`
- Flags as emoji in place of hundreds of image files
- No dependency injection framework and no Retrofit
- Documentation outside the code

## Errors in the plan

| Claim | Fact |
| --- | --- |
| `CastParams.Builder.setSystemOutputSwitcherEnabled(true)` | The method does not exist. The real one is `setShowSystemOutputSwitcherOnCastButtonClick` |
| Declare `DefaultCastOptionsProvider` in the manifest | Media3 now starts Cast with `Cast.getSingletonInstance(context).initialize()` |
| Use the relay when the player reports an error | `RemoteCastPlayer.getPlayerError()` always returns null, so this would never run. The app listens to `RemoteMediaClient` and has a time limit |
| `POST_NOTIFICATIONS` is needed | Media session notifications do not need it |
| Listed versions are the latest | Several were outdated, and `material-icons-core` gets no more updates |
| Android 17 needs nothing special | The relay accepts connections from the local network, which needs a permission |

## Left out

| Idea | Reason |
| --- | --- |
| Four modules | The app is small. Only the relay gains from being separate |
| Ktor server | About 300 lines on top of Okio do the same with no new dependency |
| Full-text search and a channel table | One list has at most a few thousand channels. Filtering in memory is instant and always matches the playlist |
| Bundled SQLite | The version in Android 13 is enough |
| Two-pane layout | Grids already adapt to wide screens |
| Cookies, whole custom playlists, high contrast theme | Nobody asked for them yet |

## Other choices

**New application ID.** The app is signed with a different key than the original, so Android could not install it as an update. `io.github.kusl.freetv` lets both exist side by side.

**No receiver of our own.** The default media receiver needs no registration and no hosting. Its limits are the reason for the relay.

**No comments in source files.** Names and tests explain the code. Reasons are in `docs`.

**Certificates.** Streams with invalid certificates fail. Accepting them would put every other connection at risk.

## Second review

After the first release, Gemini reviewed the code in a [second conversation](llm/vendor/gemini/2.md). Each claim was checked in the same way.

| Claim | Result |
| --- | --- |
| Flags break in Turkish because `uppercase()` depends on the language | Wrong. `uppercase()` in Kotlin ignores the language of the device |
| CSV import accepts addresses that are not valid, and the relay then crashes | Right. Import skips such rows, and the relay reports an error |
| The relay counter can mix up two channels | Right. Each stream has its own counter |
| Access to the local network cannot be granted after a refusal | Right. The player has a button for it |
| A pending channel can open after playback was stopped | Right. It is canceled |
| The player ignores the keyboard once the controls are hidden | Right. The player keeps the focus, and arrow keys show the controls |
| Sharing can crash when no app can receive the log | Wrong. Android always shows the chooser. Opening a web link could fail, and that is handled |
| The XML parser needs more protection | Not needed. Manifests with a document type are refused before parsing |
| The relay should also listen on IPv6 | Left out. Receivers on home networks use IPv4 |
| Checks run by themselves on pull requests from a workflow | Wrong. GitHub waits for a person to approve them |

## Automation

**Channels are not copied into the repository.** The app downloads playlists when they are opened, so new and repaired channels appear without a release. Pull requests for single channels would add work and help nobody. What did get old was the list of countries, languages and categories, and a workflow now takes care of that.

**The workflow does not merge by itself.** Each merge publishes a release, and a person should see what changes.

**Channel details are separate from the app.** They change every day and are about 5 MB. They live on a branch with a single commit, so the history does not grow, and the app reads only the countries it needs.

**No test of every stream.** Streams that fail from a server of GitHub may work at home, and the other way around. The app remembers what failed on the device.
