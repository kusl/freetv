# Build and release

## Requirements

- JDK 21
- Android SDK. Gradle downloads the platform and build tools it needs if their licenses are accepted

Versions of libraries and plugins are in `gradle/libs.versions.toml`. Kotlin warnings and lint warnings fail the build.

`settings.gradle.kts` lists Google's copy of Maven Central before Maven Central itself. Maven Central limits busy addresses such as shared build servers, and the copy does not.

## Workflows

| File | Runs on | Does |
| --- | --- | --- |
| `check.yml` | Pull requests, and before each release | Tests for the data tools and the app, and lint |
| `release.yml` | Every push to `master`, or by hand | Checks, then builds, signs, verifies and publishes an APK |
| `catalog.yml` | Weekly, or by hand | Opens or updates a pull request when countries, languages, regions or categories change upstream |
| `channels.yml` | Daily, or by hand | Publishes channel details to the `channel-data` branch |
| `dependabot.yml` | Weekly | Opens one pull request for libraries and one for actions |

[Automation](AUTOMATION.md) covers the two data workflows and the repository setting they need.

Each release has the APK, its SHA-256 checksum and the compressed R8 mapping file. The notes name the commit and the fingerprint of the signing certificate.

The repository uses SHA-256 object names. The workflows never assume the length of a commit hash, and `actions/checkout` detects the format by itself.

## Versions

The version name is the date of the commit in UTC and the run number, for example `2027.1.31.42`. The version code is the run number.

Android installs an update only if its version code is higher. GitHub starts the run number again at 1 if `release.yml` is renamed, so keep the file name.

Local builds have the name `dev` and the code 1. To choose others:

```bash
./gradlew :app:assembleRelease -Pfreetv.versionName=1.2.3 -Pfreetv.versionCode=10
```

## Signing

The release workflow needs four repository secrets:

| Secret | Content |
| --- | --- |
| `KEYSTORE_BASE64` | The keystore file, encoded with Base64 |
| `KEYSTORE_PASSWORD` | Password of the keystore |
| `KEY_ALIAS` | Name of the key |
| `KEY_PASSWORD` | Password of the key |

The workflow stops with a clear message if one is empty or the key cannot be read. Secrets are available only to the steps that need them, the keystore is deleted after the build, and pull requests never see them.

To create a keystore:

```bash
keytool -genkeypair -keystore release.keystore -alias freetv -keyalg RSA -keysize 4096 -validity 10000
base64 -w 0 release.keystore
```

Keep a copy of the keystore outside GitHub. Without it, no update can be installed over an existing app.

To sign on your own machine, set `FREETV_KEYSTORE_FILE` to the path of the keystore and set the three other values as environment variables. Without them, `assembleRelease` creates an unsigned APK.

## Export for language models

`export.sh` writes the repository as one text file to `docs/llm/dump.txt`. Translations, artwork and the catalog are listed by path only, which keeps the file small enough to paste. `bash export.sh --help` shows the options.
