# Playlists and backups

## Sources

| Source | Used for |
| --- | --- |
| [iptv-org](https://github.com/iptv-org/iptv) | Every country, region, language and category |
| [Free-TV](https://github.com/Free-TV/IPTV) | Countries it covers and a few categories |
| [kodinerds](https://github.com/jnk22/kodinerds-iptv) | Germany |

Identical entries are shown once.

## Catalog

`app/src/main/assets/catalog.json` lists every country, region, language and category with its playlists. `tools/sync.py` writes the file, so do not edit it by hand. [Automation](AUTOMATION.md) explains when it runs.

`tools/sources.json` holds what the script cannot find out by itself:

| Key | Content |
| --- | --- |
| `providers` | Address of each source. `{}` stands for the name of the playlist. `verified` turns off the "unverified" badge. `groups` says whether `group-title` holds categories. Free-TV puts country names there |
| `freeTv.countries` | Free-TV playlists whose name differs from the country name |
| `freeTv.categories` | Free-TV playlists that belong to a category |
| `freeTv.ignored` | Free-TV playlists that are not used |
| `extra` | Single playlists from other sources |
| `names` | Names that replace the upstream ones |
| `excluded` | Entries that are left out |

After a change, run:

```bash
python3 tools/sync.py catalog
python3 -m unittest discover -s tools
```

Android supplies the names of countries and languages in the language of the user. Names it does not know are shown in English. Flags come from the two-letter code. Regions and categories have titles in `strings.xml`. A region or category without one is shown in English until `Regions.kt` or `Categories.kt` gets an entry.

## Channel details

The `tvg-id` of a channel, for example `AP1.np@HD`, names a station, its country and the variant. The app uses it in three ways:

- It looks up the station in the iptv-org database and shows its details. The details of a country are downloaded when you first look at one of its channels, and then cached. Without an id, a connection or an entry, the screen shows what the playlist says.
- It finds another stream of the same station when one does not play. Without an id, it compares names.
- It updates a favorite when the same id appears in the same playlist with a new address.

## Supported syntax

| Syntax | Use |
| --- | --- |
| `#EXTINF` with `tvg-logo`, `tvg-name`, `tvg-id`, `group-title` | Logo, fallback name, station, categories separated by `;` |
| `#EXTINF` with `http-user-agent`, `http-referrer` | HTTP headers |
| `#EXTVLCOPT:http-user-agent`, `http-referrer`, `http-origin` | HTTP headers |
| `#KODIPROP:inputstream.adaptive.manifest_type` | HLS or DASH |
| `address\|User-Agent=...&Referer=...` | HTTP headers after the address |

Only `http` and `https` addresses are kept. Headers with characters that HTTP does not allow are dropped.

Badges come from the channel name: `(1080p)` is the resolution, `[Geo-blocked]` and `Ⓖ` mark channels limited to a country, and `[Not 24/7]` marks channels that are not always on air.

## Backup format

Favorites and own links are exported as UTF-8 CSV files with quoted fields.

| Column | Favorites | Own links |
| --- | --- | --- |
| `id`, `name`, `logo`, `url` | Yes | Yes |
| `headers` | JSON object | No |
| `mime_type`, `provider`, `playlist` | Yes | No |
| `channel_identity` | The `tvg-id` | No |
| `replacement_logo` | Always empty | No |

The last column exists only so that the files match those of the original FreeTV app. Import accepts files from both apps, with or without a header row. Importing adds to the existing entries and never removes any. Entries that already exist are kept as they are. Rows without an address that can be played are skipped, and the log says how many.
