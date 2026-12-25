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
        self.assertIn('build-std=std,panic_unwind', content)
        self.assertNotIn("build-std=std,panic_abort", content)
        self.assertIn("rust-src", content)
        self.assertIn("BUILD_ENTWARE", content)
        self.assertIn("entware/package.sh", content)
        for arch in ["x64-k3.2", "aarch64-k3.10", "armv7sf-k3.2", "mips-k3.4", "mipsel-k3.4"]:
            self.assertIn(arch, content)

    def test_init_script_json_escape_handles_control_chars_and_newlines(self) -> None:
        init_script = ENTWARE / "files/opt/etc/init.d/S99csqtt"
        env = os.environ.copy()
        env["CSQTT_ENTWARE_SOURCE_ONLY"] = "1"
        cases = [
            "",
            "plain",
            'quote"and\\slash',
            "tab\there\rcr",
            "line1\nline2",
            "trailing\n",
            "double-trailing\n\n",
            "\nleading",
        ]
        with tempfile.TemporaryDirectory() as tmp:
            creds = Path(tmp) / "credentials.json"
            for sample in cases:
                escaped_arg = sample.replace("'", "'\"'\"'")
                cmd = f'. "{init_script}" && write_credentials_json "{creds}" \'{escaped_arg}\' "vk1" ""'
                res = subprocess.run(["sh", "-c", cmd], env=env, capture_output=True, text=True)
                self.assertEqual(res.returncode, 0, f"failed for {sample!r}: {res.stderr}")
                parsed = json.loads(creds.read_text(encoding="utf-8"))
                self.assertEqual(parsed["password"], sample)

    def _run_init_start(self, tmp_path: Path, conf_body: str, daemon_script: str, conf_mode: int = 0o600, log_bytes: int = 0):
        init_script = ENTWARE / "files/opt/etc/init.d/S99csqtt"
        conf = tmp_path / "csqtt.conf"
        conf.write_text(conf_body, encoding="utf-8")
        conf.chmod(conf_mode)
        bin_path = tmp_path / "csqtt-client"
        bin_path.write_text(daemon_script, encoding="utf-8")
        bin_path.chmod(0o755)
        run_dir = tmp_path / "run"
        run_dir.mkdir(exist_ok=True)
        if log_bytes:
            (run_dir / "csqtt.log").write_bytes(b"x" * log_bytes)
        env = os.environ.copy()
        env["CSQTT_ENTWARE_CONF"] = str(conf)
        env["CSQTT_ENTWARE_BIN"] = str(bin_path)
        env["CSQTT_ENTWARE_RUN"] = str(run_dir)
        env["CSQTT_ENTWARE_TUN_HOOK"] = str(tmp_path / "missing-tun-hook")
        res = subprocess.run(["sh", str(init_script), "start"], env=env, capture_output=True, text=True)
        return res, conf, run_dir

    def test_init_script_tightens_world_readable_config_and_checks_socks5_password(self) -> None:
        base_conf = 'ENABLED=1\nMODE=socks5\nPEER="198.51.100.1:46000"\nPASSWORD="secret"\nVK_HASHES="hash1"\n'
        long_sleep = "#!/bin/sh\nexec sleep 30\n"
        with tempfile.TemporaryDirectory() as tmp:
            tmp_path = Path(tmp)
            res, conf, run_dir = self._run_init_start(
                tmp_path,
                base_conf + 'SOCKS5_LISTEN="127.0.0.1:1080"\n',
                long_sleep,
                conf_mode=0o644,
            )
            try:
                self.assertEqual(res.returncode, 0, res.stderr)
                self.assertEqual(stat.S_IMODE(conf.stat().st_mode), 0o600)
            finally:
                pid_file = run_dir / "csqtt.pid"
                if pid_file.exists():
                    subprocess.run(["kill", "-9", pid_file.read_text().strip()], capture_output=True)

        with tempfile.TemporaryDirectory() as tmp:
            res, _, run_dir = self._run_init_start(
                Path(tmp),
                base_conf + 'SOCKS5_LISTEN="0.0.0.0:1080"\nSOCKS5_PASSWORD="too-short"\n',
                long_sleep,
            )
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("16", res.stderr)
            self.assertFalse((run_dir / "csqtt.pid").exists())

        with tempfile.TemporaryDirectory() as tmp:
            res, _, run_dir = self._run_init_start(
                Path(tmp),
                base_conf + 'SOCKS5_LISTEN="[::]:1080"\n',
                long_sleep,
            )
            self.assertNotEqual(res.returncode, 0)
            self.assertIn("16", res.stderr)
            self.assertFalse((run_dir / "csqtt.pid").exists())

        with tempfile.TemporaryDirectory() as tmp:
            res, _, run_dir = self._run_init_start(
                Path(tmp),
                base_conf + 'SOCKS5_LISTEN="0.0.0.0:1080"\nSOCKS5_PASSWORD="0123456789abcdef"\n',
                long_sleep,
            )
            try:
                self.assertEqual(res.returncode, 0, res.stderr)
                self.assertTrue((run_dir / "csqtt.pid").exists())
            finally:
                pid_file = run_dir / "csqtt.pid"
                if pid_file.exists():
                    subprocess.run(["kill", "-9", pid_file.read_text().strip()], capture_output=True)

    def test_init_script_rotates_large_log_and_cleans_up_on_early_exit(self) -> None:
        base_conf = 'ENABLED=1\nMODE=socks5\nPEER="198.51.100.1:46000"\nPASSWORD="secret"\nVK_HASHES="hash1"\nSOCKS5_LISTEN="127.0.0.1:1080"\n'
        with tempfile.TemporaryDirectory() as tmp:
            res, _, run_dir = self._run_init_start(
                Path(tmp),
                base_conf,
                "#!/bin/sh\necho boom >&2\nexit 1\n",
                log_bytes=524289,
            )
            self.assertNotEqual(res.returncode, 0)
            self.assertFalse((run_dir / "csqtt.pid").exists())
            self.assertFalse((run_dir / "credentials.json").exists())
            self.assertTrue((run_dir / "csqtt.log.1").is_file())
            self.assertEqual((run_dir / "csqtt.log.1").stat().st_size, 524289)
            self.assertIn("boom", (run_dir / "csqtt.log").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
