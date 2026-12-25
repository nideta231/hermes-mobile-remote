"""`hermes-remote-bridge pair <name>` without flags is the command the app's first screen tells the
user to run. It must show the pairing QR, not crash after the device was already created."""
from hermes_remote_bridge import cli

from test_cli_json import _config


def test_plain_pair_shows_the_qr(tmp_path, capsys, monkeypatch):
    cfg_path = _config(tmp_path)
    shown = []
    monkeypatch.setattr(cli, "_show_qr", lambda uri, cfg: shown.append(uri) or False)
    monkeypatch.setattr(cli, "_confirm_reachable", lambda url, cfg: None)

    cli.main(["--config", str(cfg_path), "pair", "phone", "--url", "http://100.64.0.1:8650"])

    out = capsys.readouterr().out
    assert len(shown) == 1 and shown[0].startswith("hermesremote://pair?")
    assert "Paired device 'phone'" in out and "Manual entry -> URL: http://100.64.0.1:8650" in out


def test_qr_png_and_token_file_still_work(tmp_path, capsys, monkeypatch):
    cfg_path = _config(tmp_path)
    monkeypatch.setattr(cli, "_confirm_reachable", lambda url, cfg: None)

    cli.main(["--config", str(cfg_path), "pair", "tablet", "--url", "http://100.64.0.1:8650",
              "--qr-png", str(tmp_path / "qr.png")])
    assert (tmp_path / "qr.png").read_bytes()[:8] == b"\x89PNG\r\n\x1a\n"

    cli.main(["--config", str(cfg_path), "pair", "laptop", "--url", "http://100.64.0.1:8650",
              "--token-file", str(tmp_path / "t.json")])
    assert (tmp_path / "t.json").stat().st_size > 0
