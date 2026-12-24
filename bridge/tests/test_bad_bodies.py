"""A malformed request body from a paired phone is a 4xx with a reason, never a 500 or a traceback."""
import httpx
import pytest
from fastapi.testclient import TestClient

from hermes_remote_bridge.app import create_app
from hermes_remote_bridge.config import Config
from hermes_remote_bridge.devices import DeviceStore

from test_cron import Locator, Tailnet

# Every route that reads a JSON body. Path ids are placeholders: the body check must come first.
BODY_ROUTES = [
    ("post", "/v1/notes"),
    ("patch", "/v1/notes/abcd-1234"),
    ("put", "/v1/blueprints-settings"),
    ("post", "/v1/blueprints/p1"),
    ("post", "/v1/blueprints/p1/ops"),
    ("post", "/v1/library/install"),
    ("post", "/v1/library/enable"),
    ("post", "/v1/library/remove"),
    ("put", "/v1/library/settings"),
    ("post", "/v1/library/memories"),
    ("patch", "/v1/library/memories/1"),
    ("post", "/v1/library/merge"),
    ("post", "/v1/library/links"),
    ("post", "/v1/library/recall"),
    ("put", "/v1/extras"),
    ("put", "/v1/monitor/tracking"),
    ("patch", "/v1/sessions/s1"),
    ("post", "/v1/cron/jobs"),
    ("put", "/v1/settings/approvals"),
    ("put", "/v1/settings/model"),
    ("put", "/v1/projects/p1/idea"),
    ("post", "/v1/folders"),
]

BAD_BODIES = [b"{not json", b"[1, 2]", b'"text"', b"null", b"\xff\xfe"]


@pytest.fixture()
def client(tmp_path):
    cfg = Config(devices_file=tmp_path / "d.json", audit_log=tmp_path / "a.log", notes_dir=tmp_path / "notes",
                 blueprints_dir=tmp_path / "bp")
    store = DeviceStore(cfg.devices_file)
    _, token = store.pair("phone")
    app = create_app(cfg, locator=Locator(), http=httpx.AsyncClient(transport=httpx.MockTransport(lambda r: httpx.Response(404))),
                     tailnet=Tailnet(), devices=store, owner_login="me@x")
    c = TestClient(app, client=("100.64.0.10", 50000), raise_server_exceptions=False)
    return c, {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}


@pytest.mark.parametrize("method,path", BODY_ROUTES)
def test_malformed_body_is_a_client_error(client, method, path):
    c, h = client
    for body in BAD_BODIES:
        r = c.request(method, path, content=body, headers=h)
        assert 400 <= r.status_code < 500, (method, path, body, r.status_code, r.text[:200])
