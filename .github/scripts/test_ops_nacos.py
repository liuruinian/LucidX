import json
import sys
import tempfile
import unittest
from pathlib import Path

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/scripts"))
import ops_nacos as ops


class NacosLifecycleTest(unittest.TestCase):
    def setUp(self):
        self.data = ops.defaults()
        self.assertEqual(7, len(self.data))

    def test_snapshot_rejects_tampered_missing_and_cross_group_content(self):
        with tempfile.TemporaryDirectory() as td:
            dest = Path(td) / "backup.json"
            ops.save(dest, self.data, "public", "LUCIDX")
            self.assertEqual(self.data, ops.restore(dest, "public", "LUCIDX"))
            with self.assertRaises(FileExistsError):
                ops.save(dest, self.data, "public", "LUCIDX")
            with self.assertRaises(ValueError):
                ops.restore(dest, "public", "wrong")
            original = dest.read_bytes()
            for field in ("extra", "missing", "edited"):
                with self.subTest(field=field):
                    dest.write_bytes(original)
                    row = json.loads(dest.read_text(encoding="utf-8"))
                    if field == "extra":
                        row["items"]["../../other"] = "other"
                    elif field == "missing":
                        del row["items"]["shared-db.yaml"]
                    else:
                        row["items"]["shared-db.yaml"] += "# changed\n"
                    dest.write_text(json.dumps(row), encoding="utf-8")
                    with self.assertRaises(ValueError):
                        ops.restore(dest, "public", "LUCIDX")

    def test_disallow_real_secrets_and_missing_fields_in_a_template(self):
        bad_values = ["z" * 33, "${DB_PASSWORD:unsafe}"]
        invalid = [json.dumps({"password": value}) for value in bad_values]
        invalid.append(json.dumps({"nested": [{"token": bad_values[0]}]}))
        for bad in (*invalid, "[", "null"):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                ops.validate(dict(self.data, **{"shared-db.yaml": bad}))

    def test_http_success_without_persistence_is_not_a_successful_publish(self):
        class Client:
            def put(self, name, value):
                return True

            def get(self, name):
                return "old: state\n"

        with self.assertRaises(RuntimeError):
            ops.publish(Client(), self.data)

    def test_bootstrap_needs_a_confirmed_empty_group(self):
        class Client:
            scope = {"groupName": "LUCIDX", "namespaceId": "public"}

            def request(self, method, path, values):
                return self.reply

            def put(self, name, value):
                raise AssertionError("must not write")

        client = Client()
        for reply in (
            {"code": 0, "data": {"totalCount": 1}},
            {"code": 0, "data": {}},
            {"code": 403, "data": {"totalCount": 0, "pageItems": []}},
        ):
            with self.subTest(reply=reply), self.assertRaises(RuntimeError):
                client.reply = reply
                ops.bootstrap(client, self.data)

    def test_publish_backs_out_own_partial_write_but_never_overwrites_another_writer(self):
        target = {k: v + "# rollout\n" for k, v in self.data.items()}

        class Client:
            def get(self, name):
                return self.state[name]

            def put(self, name, value):
                if name == ops.IDS[2]:
                    if self.concurrent:
                        self.state[ops.IDS[0]] = "concurrent: edit\n"
                    raise RuntimeError("publish rejected")
                self.state[name] = value

        for conflict in (False, True):
            client = Client()
            client.concurrent = conflict
            client.state = dict(self.data)
            with self.assertRaises(RuntimeError):
                ops.replace(client, self.data, target)
            self.assertEqual(self.data[ops.IDS[1]], client.state[ops.IDS[1]])
            first = ops.IDS[0]
            self.assertEqual("concurrent: edit\n" if conflict else self.data[first], client.state[first])

    def test_only_explicit_https_admin_endpoint_allowed(self):
        for invalid in (
            "http://remote.example.org",
            "https://name@server",
            "https://name/a",
            "https://name?query",
            "https://name#fragment",
            "https://bad host",
        ):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                ops.endpoint(invalid)
        self.assertEqual("https://admin.example.org:8848", ops.endpoint("https://admin.example.org:8848"))

    def test_reject_false_success_and_missing_api_status(self):
        for invalid in ({"code": 500, "data": True}, {"data": True}, {"code": 0, "data": False}):
            with self.assertRaises(RuntimeError):
                ops.result(invalid, write=True)
        self.assertEqual("hello", ops.result({"code": 0, "data": {"content": "hello"}}, write=False))
