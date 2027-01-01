import json
import unittest

import sync

SOURCES = {
    "providers": {"iptv-org": {"url": "https://example.com/{}.m3u"}},
    "freeTv": {"countries": {"usa": "us"}, "categories": {"zz_news_en": "news"}, "ignored": ["old"]},
    "extra": {"countries": {"cz": ["other:cz"]}},
    "names": {"countries": {"int": "International"}},
    "excluded": {"categories": ["xxx"]},
}
API = {
    "countries": [{"code": "US", "name": "United States"}, {"code": "CZ", "name": "Czech Republic"}],
    "regions": [{"code": "EUR", "name": "Europe"}],
    "languages": [{"code": "ces", "name": "Czech"}],
    "categories": [{"id": "news", "name": "News"}, {"id": "xxx", "name": "XXX"}],
}
IPTV_FILES = [
    "index.m3u",
    "countries/us.m3u",
    "countries/int.m3u",
    "countries/undefined.m3u",
    "regions/eur.m3u",
    "languages/ces.m3u",
    "categories/news.m3u",
    "categories/xxx.m3u",
]
FREE_TV_FILES = [f"playlists/playlist_{name}.m3u8" for name in ("usa", "czech_republic", "zz_news_en", "old", "atlantis")]


def build():
    return sync.build_catalog(SOURCES, API, IPTV_FILES, FREE_TV_FILES)


class CatalogTest(unittest.TestCase):
    def test_combines_sources(self):
        catalog, warnings = build()
        self.assertEqual(
            [
                {"code": "cz", "name": "Czech Republic", "playlists": ["free-tv:czech_republic", "other:cz"]},
                {"code": "int", "name": "International", "playlists": ["iptv-org:countries/int"]},
                {"code": "us", "name": "United States", "playlists": ["iptv-org:countries/us", "free-tv:usa"]},
                {"code": "undefined", "name": "Undefined", "playlists": ["iptv-org:countries/undefined"]},
            ],
            catalog["countries"],
        )
        self.assertEqual(["news"], [entry["code"] for entry in catalog["categories"]])
        self.assertEqual(1, len(warnings))
        self.assertIn("atlantis", warnings[0])

    def test_refuses_large_losses(self):
        catalog, _ = build()
        self.assertEqual([], sync.find_problems(catalog, catalog))
        self.assertEqual(["countries dropped from 4 to 1"], sync.find_problems(catalog, {**catalog, "countries": catalog["countries"][:1]}))

    def test_describes_changes(self):
        catalog, _ = build()
        self.assertEqual("", sync.describe_changes(catalog, catalog, []))
        fewer = {**catalog, "languages": []}
        self.assertEqual("- Added languages: Czech (`ces`)", sync.describe_changes(fewer, catalog, []))
        self.assertEqual("- Removed languages: Czech (`ces`)", sync.describe_changes(catalog, fewer, []))

    def test_committed_catalog_is_valid(self):
        catalog = json.loads(sync.CATALOG.read_text())
        self.assertEqual([], sync.find_problems(catalog, catalog))
        for kind in sync.KINDS:
            for entry in catalog[kind]:
                for playlist in entry["playlists"]:
                    self.assertIn(playlist.split(":")[0], catalog["providers"])


class DetailsTest(unittest.TestCase):
    def test_keeps_only_known_details(self):
        empty = {"alt_names": [], "network": None, "owners": [], "categories": [], "is_nsfw": False, "launched": None,
                 "closed": None, "replaced_by": None, "website": None}
        channels = [
            {**empty, "id": "One.us", "name": "One", "country": "US", "replaced_by": "Two.us@HD", "owners": ["Owner"]},
            {**empty, "id": "Two.us", "name": "Two", "country": "US"},
            {**empty, "id": "Three.us", "name": "Three", "country": "US", "is_nsfw": True},
        ]
        feeds = [{"channel": "One.us", "languages": ["spa", "eng"]}, {"channel": "One.us", "languages": ["eng"]}]
        self.assertEqual(
            {"us": {"One.us": {"name": "One", "owners": ["Owner"], "languages": ["eng", "spa"], "replacedBy": "Two"}, "Two.us": {"name": "Two"}}},
            sync.build_details(channels, feeds),
        )


if __name__ == "__main__":
    unittest.main()
