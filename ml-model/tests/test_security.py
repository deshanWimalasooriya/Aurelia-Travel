"""Security regression tests for the ML service (NS-15)."""

import os
import unittest
from unittest import mock

from fastapi.testclient import TestClient

from app.main import app


@app.get("/__test__/boom")
async def _boom():
    raise RuntimeError("could not connect to server: host=db.internal password=hunter2")


KEY = "test-shared-key-0123456789"
PLAN_BODY = {"destination": "Ella", "days": 2}


class TestErrorResponses(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(app, raise_server_exceptions=False)

    @mock.patch.dict(os.environ, {"ML_API_KEY": KEY})
    def test_unexpected_errors_do_not_leak_details(self):
        res = self.client.get("/__test__/boom", headers={"X-ML-Api-Key": KEY})
        self.assertEqual(res.status_code, 500)
        body = res.json()
        self.assertEqual(body["detail"], "Internal server error")
        self.assertNotIn("hunter2", res.text)
        self.assertNotIn("db.internal", res.text)
        self.assertRegex(body["errorId"], r"^[0-9a-f-]{36}$")



class TestApiKey(unittest.TestCase):
    """NS-19: only callers with the shared key reach the planning endpoints."""

    def setUp(self):
        self.client = TestClient(app, raise_server_exceptions=False)

    @mock.patch.dict(os.environ, {"ML_API_KEY": KEY})
    def test_missing_or_wrong_key_is_rejected(self):
        for path in ("/api/ml/generate-plan", "/ml/plan-trip", "/api/ml/extend-trip", "/api/ml/recalculate-trip"):
            self.assertEqual(self.client.post(path, json=PLAN_BODY).status_code, 401, path)
            self.assertEqual(
                self.client.post(path, json=PLAN_BODY, headers={"X-ML-Api-Key": "wrong"}).status_code, 401, path
            )

    @mock.patch.dict(os.environ, {"ML_API_KEY": KEY})
    def test_correct_key_passes_the_gate(self):
        res = self.client.post("/api/ml/generate-plan", json={}, headers={"X-ML-Api-Key": KEY})
        # Past the gate the request is validated as usual (empty body -> 422), not rejected as 401.
        self.assertNotIn(res.status_code, (401, 503))

    @mock.patch.dict(os.environ, {"ML_API_KEY": ""})
    def test_unset_key_fails_closed(self):
        res = self.client.post("/api/ml/generate-plan", json=PLAN_BODY, headers={"X-ML-Api-Key": ""})
        self.assertEqual(res.status_code, 503)

    @mock.patch.dict(os.environ, {"ML_API_KEY": KEY})
    def test_health_stays_open(self):
        self.assertEqual(self.client.get("/health").status_code, 200)
        self.assertEqual(self.client.get("/ml/health").status_code, 200)


if __name__ == "__main__":
    unittest.main()
