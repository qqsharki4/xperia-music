import http.server, json, pathlib, sys, tempfile, threading, time, unittest

ROOT = pathlib.Path(__file__).parent.parent
sys.path.insert(0, str(ROOT / "app/src/main/python"))
import xmusic, xmusic_host as host

TRACK = {"title": "Песня", "artist": "Группа", "duration": 200, "started_at": 1700000000, "listened": 100}


class Bridge:
    def __init__(self): self.logs, self.toasts = [], []
    def log(self, plugin, text): self.logs.append(text)
    def toast(self, text): self.toasts.append(text)
    def control(self, action): pass
    def library(self): return "[]"


class Server:
    """Маленький сервер, который отвечает заданными кодами."""
    def __init__(self, codes=()):
        self.got, codes = [], list(codes)
        outer = self
        class H(http.server.BaseHTTPRequestHandler):
            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                code = codes.pop(0) if codes else 200
                outer.got.append((code, body, self.headers.get("Authorization")))
                self.send_response(code); self.end_headers(); self.wfile.write(b"{}")
            def log_message(self, *a): pass
        self.http = http.server.ThreadingHTTPServer(("127.0.0.1", 0), H)
        self.url = "http://127.0.0.1:%d/" % self.http.server_port
        threading.Thread(target=self.http.serve_forever, daemon=True).start()


def wait(check, seconds=5):
    end = time.time() + seconds
    while time.time() < end:
        if check(): return True
        time.sleep(0.01)
    return False


class PluginTest(unittest.TestCase):
    def setUp(self):
        self.bridge, self.dir = Bridge(), tempfile.mkdtemp()

    def tearDown(self):
        for i in list(host._running): host.unload(i)

    def load(self, source): host.load(source, self.dir, self.bridge)
    def load_file(self, name): self.load((ROOT / "plugins" / name).read_text("utf-8"))

    def test_examples_have_info(self):
        for f in (ROOT / "plugins").glob("*.py"):
            self.assertEqual(json.loads(host.inspect_source(f.read_text("utf-8")))["id"], f.stem)

    def test_inspect_does_not_run_code(self):
        info = host.inspect_source("raise SystemExit\nfrom xmusic import Plugin\nclass A(Plugin):\n id='ab'\n")
        self.assertEqual(json.loads(info)["name"], "ab")

    def test_bad_files(self):
        for src in ("x = 1", "def (", "class A(Plugin):\n id='../../x'", "class A(Plugin):\n pass"):
            with self.assertRaises(ValueError): host.inspect_source(src)

    def test_backend_scrobble(self):
        s = Server()
        self.load_file("my_backend.py")
        host.set_value("my_backend", "url", json.dumps(s.url))
        host.set_value("my_backend", "token", '"abc"')
        host.dispatch("start", json.dumps(TRACK))
        host.dispatch("scrobble", json.dumps(TRACK))
        self.assertTrue(wait(lambda: len(s.got) == 2), self.bridge.logs)
        self.assertEqual([g[1]["event"] for g in s.got], ["now_playing", "scrobble"])
        self.assertEqual(s.got[1][1]["title"], "Песня")
        self.assertEqual(s.got[1][2], "Bearer abc")

    def test_outbox_survives_errors_and_restart(self):
        s = Server([503])
        self.load_file("my_backend.py")
        host.set_value("my_backend", "url", json.dumps(s.url))
        host.dispatch("scrobble", json.dumps(TRACK))
        self.assertTrue(wait(lambda: any("в очереди 1" in l for l in self.bridge.logs)), self.bridge.logs)
        host.unload("my_backend")
        self.load_file("my_backend.py")
        p = host._running["my_backend"].plugin
        self.assertEqual(len(p._outbox), 1)
        host.dispatch("finish", json.dumps(TRACK))
        self.assertTrue(wait(lambda: not p._outbox))
        self.assertEqual([g[0] for g in s.got], [503, 200])

    def test_rejected_item_does_not_block_queue(self):
        s = Server([400])
        self.load_file("my_backend.py")
        host.set_value("my_backend", "url", json.dumps(s.url))
        host.dispatch("scrobble", json.dumps(TRACK)); host.dispatch("scrobble", json.dumps(TRACK))
        self.assertTrue(wait(lambda: len(s.got) == 2))
        self.assertTrue(wait(lambda: not host._running["my_backend"].plugin._outbox))

    def test_broken_plugin_does_not_stop_others(self):
        self.load("from xmusic import Plugin\nclass A(Plugin):\n id='aa'\n def on_start(self,t): 1/0\n")
        self.load("import time\nfrom xmusic import Plugin\nclass B(Plugin):\n id='hang'\n def on_start(self,t): time.sleep(60)\n")
        self.load("from xmusic import Plugin\nclass C(Plugin):\n id='cc'\n def on_start(self,t): self.toast(t.title)\n")
        t = time.time(); host.dispatch("start", json.dumps(TRACK))
        self.assertLess(time.time() - t, 0.5)
        self.assertTrue(wait(lambda: self.bridge.toasts == ["Песня"]))
        self.assertTrue(wait(lambda: any("ZeroDivisionError" in l for l in self.bridge.logs)))

    def test_settings_and_buttons(self):
        self.load_file("my_backend.py")
        d = {x["key"]: x for x in json.loads(host.describe("my_backend"))}
        self.assertEqual(d["token"]["kind"], "secret")
        self.assertIs(d["now_playing"]["value"], True)
        host.press("my_backend", "_write")  # не кнопка, вызываться не должно
        host.press("my_backend", "test")
        self.assertTrue(wait(lambda: len(self.bridge.toasts) == 1))
        self.assertEqual([l for l in self.bridge.logs], [])


if __name__ == "__main__": unittest.main()
