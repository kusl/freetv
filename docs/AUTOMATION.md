# Automation

| What | How | How often |
| --- | --- | --- |
| Channels and their addresses | The app downloads the playlists when they are opened | Always current |
| Countries, languages, regions and categories | `catalog.yml` opens a pull request | Weekly, if something changed |
| Channel details | `channels.yml` updates the `channel-data` branch | Daily, if something changed |
| Libraries, plugins and actions | Dependabot opens pull requests | Weekly |
| Releases | `release.yml` publishes an APK | Every push to `master` |

## One setting to turn on

GitHub does not let workflows open pull requests unless the owner allows it. Open **Settings**, **Actions**, **General** and turn on **Allow GitHub Actions to create and approve pull requests**. Until then, `catalog.yml` pushes its branch and stops with a message that names this setting.

## Catalog

`catalog.yml` runs `tools/sync.py catalog`. The script reads the lists of iptv-org and Free-TV, writes `app/src/main/assets/catalog.json` and describes the changes. The workflow puts them on the branch `automation/catalog` and opens a pull request, or updates the open one.

GitHub does not start checks for pull requests made by a workflow. Select **Approve workflows to run** in the pull request. Merging it publishes a release like any other push.

The script stops without changing anything if a list cannot be read or loses more than a fifth of its entries. A new Free-TV playlist that fits no country causes a warning. Assign it in `tools/sources.json`, which [Playlists and backups](PLAYLISTS.md) describes.

## Channel details

`channels.yml` runs `tools/sync.py channels`. The script turns the iptv-org database into one small file per country. Adult channels are left out. The workflow replaces the single commit on the branch `channel-data`. It never touches `master`, so it does not cause a release.

The app reads `channels/COUNTRY.json` from that branch. The first run starts when the workflow reaches `master`. A copy of the repository under another name needs its own address in `AppContainer.kt`.

## Run it by hand

Each workflow has a **Run workflow** button under **Actions**. On your own machine, with Python 3.11 or newer:

```bash
python3 tools/sync.py catalog
python3 tools/sync.py channels /tmp/data
python3 -m unittest discover -s tools
```

GitHub turns off scheduled workflows after 60 days without activity in a public repository. The **Actions** tab then shows a button to turn them on again.
