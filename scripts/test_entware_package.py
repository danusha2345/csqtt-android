#!/usr/bin/env python3
"""Tests for Entware/KeeneticOS packaging, init script JSON escaping, and OpenWrt MIPS targets."""

import json
import os
import shutil
import stat
import subprocess
import tarfile
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
ENTWARE = REPO / "entware"


class EntwarePackageTests(unittest.TestCase):
    def test_shell_scripts_have_valid_syntax(self) -> None:
        sh_scripts = [
            ENTWARE / "install.sh",
            ENTWARE / "files/opt/etc/init.d/S99csqtt",
            ENTWARE / "files/opt/libexec/csqtt-tun",
        ]
        for script in sh_scripts:
            res = subprocess.run(["sh", "-n", str(script)], capture_output=True, text=True)
            self.assertEqual(res.returncode, 0, f"sh -n failed for {script}: {res.stderr}")

        for script in [ENTWARE / "package.sh", REPO / "scripts/build_openwrt.sh"]:
            res = subprocess.run(["bash", "-n", str(script)], capture_output=True, text=True)
            self.assertEqual(res.returncode, 0, f"bash -n failed for {script}: {res.stderr}")

        if shutil.which("shellcheck"):
            for script in sh_scripts + [ENTWARE / "package.sh", REPO / "scripts/build_openwrt.sh"]:
                res = subprocess.run(["shellcheck", str(script)], capture_output=True, text=True)
                self.assertEqual(res.returncode, 0, f"shellcheck failed for {script}:\n{res.stdout}\n{res.stderr}")

    def test_package_creates_expected_archive_with_safe_modes(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            dummy_bin = tmp_path / "client"
            dummy_bin.write_text("#!/bin/sh\nexit 0\n", encoding="utf-8")
            dummy_bin.chmod(0o755)
            out_dir = tmp_path / "out"

            res = subprocess.run(
                ["bash", str(ENTWARE / "package.sh"), str(dummy_bin), "aarch64-k3.10", "2.1.17-3", str(out_dir)],
                capture_output=True,
                text=True,
                check=True,
            )
            bundle = Path(res.stdout.strip())
            self.assertTrue(bundle.is_file(), f"missing bundle {bundle}")

            with tarfile.open(bundle, "r:gz") as tf:
                members = {m.name.lstrip("./"): m for m in tf.getmembers()}
                self.assertIn("install.sh", members)
                self.assertIn("opt/bin/csqtt-client", members)
                self.assertIn("opt/etc/csqtt.conf", members)
                self.assertIn("opt/etc/init.d/S99csqtt", members)
                self.assertIn("opt/libexec/csqtt-tun", members)
                self.assertEqual(stat.S_IMODE(members["opt/etc/csqtt.conf"].mode), 0o600)
                self.assertEqual(stat.S_IMODE(members["opt/etc/init.d/S99csqtt"].mode), 0o755)
                self.assertEqual(stat.S_IMODE(members["opt/bin/csqtt-client"].mode), 0o755)

    def test_init_script_writes_valid_escaped_credentials_json(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            creds = Path(tmp) / "credentials.json"
            init_script = ENTWARE / "files/opt/etc/init.d/S99csqtt"
            env = os.environ.copy()
            env["CSQTT_ENTWARE_SOURCE_ONLY"] = "1"
            cmd = (
                f'. "{init_script}" && '
                f'write_credentials_json "{creds}" \'p"a\\ss\' "hash1,hash2" \'socks"pass\\12345678\''
            )
            res = subprocess.run(["sh", "-c", cmd], env=env, capture_output=True, text=True)
            self.assertEqual(res.returncode, 0, res.stderr)
            self.assertEqual(stat.S_IMODE(creds.stat().st_mode), 0o600)
            parsed = json.loads(creds.read_text(encoding="utf-8"))
            self.assertEqual(parsed["password"], 'p"a\\ss')
            self.assertEqual(parsed["vk"], "hash1,hash2")
            self.assertEqual(parsed["socks5_password"], 'socks"pass\\12345678')

    def test_build_openwrt_lists_mips_targets(self) -> None:
        content = (REPO / "scripts/build_openwrt.sh").read_text(encoding="utf-8")
        self.assertIn("[mips-unknown-linux-musl]=mips_24kc", content)
        self.assertIn("[mipsel-unknown-linux-musl]=mipsel_24kc", content)
        self.assertIn("build-std=std,panic_abort", content)


if __name__ == "__main__":
    unittest.main()
