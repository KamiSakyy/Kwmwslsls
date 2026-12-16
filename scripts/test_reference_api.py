import re
import unittest
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'android/app/src/main/java/ru/kwmwslsls/tsuyu'


class ReferenceApiTests(unittest.TestCase):
    def test_all_supplied_website_routes_are_represented(self):
        client = (JAVA / 'SiteApiClient.java').read_text()
        for archive in ('movie-and-drama-streaming-site.zip', 'movie-streaming-site-development.zip'):
            with zipfile.ZipFile(ROOT / archive) as z:
                for entry in z.namelist():
                    if '/src/app/api/' not in '/' + entry or not entry.endswith('/route.ts'):
                        continue
                    route = ('/' + entry).split('/src/app/api/', 1)[1].removesuffix('/route.ts')
                    if route == 'image':
                        self.assertIn('/api/image?url=', client)
                        continue
                    if route == 'health':
                        self.assertIn('/api/health', client)
                        continue
                    parts = route.split('/')
                    literal = '/api/' + '/'.join(part for part in parts if not part.startswith('['))
                    if '[' in route:
                        literal = literal.split('/api/', 1)[1]
                        # Dynamic segments are interpolated in Java; verify their prefix and suffix.
                        for segment in parts:
                            if segment.startswith('['):
                                break
                            self.assertIn('/api/' + '/'.join(parts[:parts.index(segment) + 1]), client, (archive, route))
                        if parts[-1] != parts[0] and not parts[-1].startswith('['):
                            self.assertIn('/' + parts[-1], client, (archive, route))
                    else:
                        self.assertIn(literal, client, (archive, route))

    def test_native_kodik_client_supports_its_public_operations(self):
        with zipfile.ZipFile(ROOT / 'native-android-dorama-app.zip') as z:
            source = z.read('src/api/kodik.ts').decode()
        java = (JAVA / 'KodikApi.java').read_text()
        self.assertIn('https://kodik-api.com', source)
        self.assertIn('https://kodik-api.com', java)
        for operation in ('listDramas', 'listMore', 'searchDramas', 'fetchCuts'):
            self.assertIn(operation, source)
        for operation in ('listPage', 'listMore', 'search', 'fetchCuts'):
            self.assertRegex(java, r'public static .*' + operation + r'\(')

    def test_all_public_player_providers_are_wired(self):
        java = (JAVA / 'ProviderApi.java').read_text()
        for host in ('https://api.bhcesh.me', 'https://api.alloha.tv', 'https://playcdnfb.top',
                     'https://fbphdplay.top', 'https://api.datavex.ws', 'https://api.kinogram.best',
                     'https://kodik-add.com/add-players.min.js', 'https://v1.kod-api.com/get-player'):
            self.assertIn(host, java)
        self.assertIn('kinoboxPlayers', java)
        self.assertIn('kodikPlayer', java)
        self.assertIn('allohaPlayers', java)

    def test_webview_interception_never_calls_view_on_chromium_thread(self):
        source = (JAVA / "PlayerActivity.java").read_text()
        start = source.index("private class ProviderWebClient")
        end = source.index("private final class RendererAwareWebClient", start)
        callbacks = source[start:end]
        intercept = callbacks[callbacks.index("shouldInterceptRequest"):callbacks.index("shouldOverrideUrlLoading")]
        self.assertNotIn("view.getUrl()", intercept)
        self.assertNotIn("view.getSettings()", intercept)
        self.assertIn("webPageUrl", intercept)
        self.assertIn("catch (Exception | LinkageError", intercept)
        self.assertIn("private volatile String webPageUrl", source)

    def test_native_playback_fixture_is_small_and_valid_mp4(self):
        fixture = ROOT / 'scripts/fixtures/tsuyu-smoke.mp4'
        data = fixture.read_bytes()
        self.assertTrue(0 < len(data) < 150000)
        self.assertEqual(b'ftyp', data[4:8])
        self.assertIn(b'mdat', data)
        self.assertIn(b'moov', data)

    def test_manifest_components_are_fully_qualified(self):
        import xml.etree.ElementTree as ET
        root = ET.parse(ROOT / 'android/app/src/main/AndroidManifest.xml').getroot()
        ns = '{http://schemas.android.com/apk/res/android}'
        for component in root.find('application'):
            if component.tag in ('activity', 'service'):
                self.assertTrue(component.get(ns + 'name', '').startswith('ru.kwmwslsls.tsuyu.'))


if __name__ == '__main__':
    unittest.main()
