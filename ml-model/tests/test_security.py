"""Security regression tests for the ML service (NS-15)."""

import unittest

from fastapi.testclient import TestClient

from app.main import app


@app.get("/__test__/boom")
async def _boom():
    raise RuntimeError("could not connect to server: host=db.internal password=hunter2")


class TestErrorResponses(unittest.TestCase):
    def setUp(self):
        self.client = TestClient(app, raise_server_exceptions=False)

    def test_unexpected_errors_do_not_leak_details(self):
        res = self.client.get("/__test__/boom")
        self.assertEqual(res.status_code, 500)
        body = res.json()
        self.assertEqual(body["detail"], "Internal server error")
        self.assertNotIn("hunter2", res.text)
        self.assertNotIn("db.internal", res.text)
        self.assertRegex(body["errorId"], r"^[0-9a-f-]{36}$")


if __name__ == "__main__":
    unittest.main()
