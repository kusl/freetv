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
