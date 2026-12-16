"""
conftest.py - shared set-up for the tests.

Every test gets its OWN brand-new database in a temporary folder, so tests
never touch the real backend/data/queueease.db and never affect each other.
"""

import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))  # so "import app" works

from app import database  # noqa: E402
from app.main import create_app  # noqa: E402


@pytest.fixture
def db_path(tmp_path):
    path = tmp_path / "test.db"
    database.init_db(path, preset_name="bank")
    return path


@pytest.fixture
def conn(db_path):
    c = database.connect(db_path)
    yield c
    c.close()


@pytest.fixture
def client(tmp_path, db_path):
    app = create_app(db_path, start_backups=False, backup_dir=tmp_path / "backups")
    with TestClient(app) as c:
        yield c


def login(client, username="staff1", password="staff123"):
    r = client.post("/api/auth/login", json={"username": username, "password": password})
    assert r.status_code == 200, r.text
    return {"Authorization": "Bearer " + r.json()["token"]}
