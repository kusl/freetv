# Playlists and backups

## Sources

| Source | Used for |
| --- | --- |
| [iptv-org](https://github.com/iptv-org/iptv) | Every country, region, language and category |
| [Free-TV](https://github.com/Free-TV/IPTV) | Countries it covers and a few categories |
| [kodinerds](https://github.com/jnk22/kodinerds-iptv) | Germany |

Channels from sources other than iptv-org carry an "unverified" badge. Identical entries are shown once.

Free-TV uses `group-title` for country names, so its groups are not shown as categories.

To add a country, add a line to `Countries.kt` and a title to every `strings.xml`. Flags come from the two-letter code.

## Supported syntax

| Syntax | Use |
| --- | --- |
| `#EXTINF` with `tvg-logo`, `tvg-name`, `group-title` | Logo, fallback name, categories separated by `;` |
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
| `channel_identity`, `replacement_logo` | Always empty | No |

The last two columns exist only so that the files match those of the original FreeTV app. Import accepts files from both apps, with or without a header row. Importing adds to the existing entries and never removes any. A favorite that already exists is kept as it is.
