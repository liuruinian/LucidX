"""Fail closed on unknown baselines, failed canary probes and concurrent edits."""
from pathlib import Path
import sys
import unittest
from unittest.mock import Mock

from check_build_policy import DEFAULT_ROOT

sys.path.insert(0, str(DEFAULT_ROOT / "lucidx-deploy/k8s"))
import promote

OLD, NEW = [{k: "registry.example.invalid/" + k + "@sha256:" + bit * 64
             for k in ("lucidx-system", "lucidx-auth", "lucidx-bff", "lucidx-gateway", "frontend")} for bit in "ab"]


class Site:
    def __init__(self):
        self.images, self.changed, self.failed = dict(OLD), [], False

    def current(self, role):
        return self.images[role]

    def change(self, role, source, target):
        if self.images[role] != source:
            raise RuntimeError("concurrent change")
        self.images[role] = target
        self.changed.append((role, source, target))

    def ready(self, role):
        if self.failed:
            self.failed = False
            raise RuntimeError("rollout stalled")


class PromotionTests(unittest.TestCase):
    def test_success_and_noop_both_check_the_service(self):
        site = Site()
        probe = Mock()
        promote.upgrade(site, NEW, probe)
        self.assertEqual(NEW, site.images)
        self.assertEqual(len(NEW), len(site.changed))
        promote.upgrade(site, NEW, probe)
        self.assertEqual(len(NEW), len(site.changed))
        self.assertEqual(2, probe.call_count)

    def test_smoke_rejection_rolls_back_in_reverse_and_rechecks(self):
        site = Site()
        check = Mock(side_effect=[RuntimeError("fixture"), None])
        with self.assertRaises(promote.RolledBack):
            promote.upgrade(site, NEW, check)
        self.assertEqual(OLD, site.images)
        names = [k for k, _, _ in site.changed]
        self.assertEqual(names[:5], names[5:][::-1])
        self.assertEqual(2, check.call_count)

    def test_partial_failure_and_rollback_conflict(self):
        site = Site()
        site.failed = True
        with self.assertRaises(promote.RolledBack):
            promote.upgrade(site, NEW, Mock())
        self.assertEqual(OLD, site.images)

        def conflict():
            site.images["frontend"] = "another-release"
            raise RuntimeError("rejected")

        with self.assertRaisesRegex(RuntimeError, "manual"):
            promote.upgrade(site, NEW, conflict)
        self.assertEqual("another-release", site.images["frontend"])

    def test_unpinned_baseline_and_untrusted_web_targets_never_run(self):
        site = Site()
        site.images["frontend"] = "foo:latest"
        with self.assertRaises(ValueError):
            promote.upgrade(site, NEW, Mock())
        self.assertFalse(site.changed)
        for url in ("http://example.invalid", "https://example.invalid/endpoint", "https://evil@site.example.invalid"):
            with self.assertRaises(ValueError):
                promote.origin(url)
