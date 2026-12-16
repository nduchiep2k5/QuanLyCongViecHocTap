import os
import unittest
from unittest.mock import Mock, patch

import httpx

import firebase_services
import main


class FirebaseAuthRouteTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.previous_firebase = getattr(main.app.state, "firebase", None)

    async def asyncTearDown(self):
        main.app.state.firebase = self.previous_firebase

    async def request(self, method, path, *, headers=None, client_ip="127.0.0.1", json=None):
        transport = httpx.ASGITransport(
            app=main.app,
            client=(client_ip, 43210),
        )
        async with httpx.AsyncClient(transport=transport, base_url="http://testserver") as client:
            return await client.request(method, path, headers=headers, json=json)

    async def test_me_requires_a_bearer_token_even_without_firebase_configuration(self):
        main.app.state.firebase = None
        response = await self.request("GET", "/v1/me")
        self.assertEqual(401, response.status_code)
        self.assertEqual("Bearer", response.headers.get("www-authenticate"))

    async def test_sync_routes_require_the_same_authenticated_identity(self):
        main.app.state.firebase = None
        pull = await self.request("GET", "/v1/sync/pull")
        push = await self.request(
            "POST", "/v1/sync/push", json={"operations": []}
        )
        self.assertEqual(401, pull.status_code)
        self.assertEqual(401, push.status_code)
        self.assertEqual("Bearer", pull.headers.get("www-authenticate"))
        self.assertEqual("Bearer", push.headers.get("www-authenticate"))

    async def test_me_returns_only_uid_from_verified_claims(self):
        services = Mock()
        services.verify_id_token.return_value = {
            "uid": "verified-user-17",
            "email": "private@example.test",
            "admin": True,
        }
        main.app.state.firebase = services
        response = await self.request(
            "GET", "/v1/me", headers={"Authorization": "Bearer valid-id-token"}
        )
        self.assertEqual(200, response.status_code)
        self.assertEqual({"uid": "verified-user-17"}, response.json())
        services.verify_id_token.assert_called_once_with("valid-id-token")

    async def test_me_rejects_invalid_expired_and_revoked_token(self):
        services = Mock()
        services.verify_id_token.side_effect = firebase_services.FirebaseAuthenticationError()
        main.app.state.firebase = services
        response = await self.request(
            "GET", "/v1/me", headers={"Authorization": "Bearer invalid-token"}
        )
        self.assertEqual(401, response.status_code)
        self.assertEqual("Bearer", response.headers.get("www-authenticate"))

    async def test_me_returns_403_for_a_disabled_account(self):
        services = Mock()
        services.verify_id_token.side_effect = firebase_services.FirebasePermissionError()
        main.app.state.firebase = services
        response = await self.request(
            "GET", "/v1/me", headers={"Authorization": "Bearer disabled-user-token"}
        )
        self.assertEqual(403, response.status_code)

    async def test_me_reports_precise_setup_when_admin_sdk_is_unavailable(self):
        main.app.state.firebase = None
        response = await self.request(
            "GET", "/v1/me", headers={"Authorization": "Bearer token"}
        )
        self.assertEqual(503, response.status_code)
        self.assertIn("GOOGLE_APPLICATION_CREDENTIALS", response.json()["detail"])

    async def test_ai_guest_access_requires_explicit_loopback_configuration(self):
        payload = {
            "task_title": "Bài tập",
            "subject": "Android",
            "description": "",
            "existing_steps": [],
        }
        main.app.state.firebase = None
        with patch.dict(os.environ, {"OPENAI_API_KEY": "", "ALLOW_LOOPBACK_GUEST_AI": "false"}):
            response = await self.request("POST", "/ai/task-breakdown", json=payload)
        self.assertEqual(401, response.status_code)

        with patch.dict(os.environ, {"OPENAI_API_KEY": "", "ALLOW_LOOPBACK_GUEST_AI": "true"}):
            response = await self.request("POST", "/ai/task-breakdown", json=payload)
            remote_response = await self.request(
                "POST", "/ai/task-breakdown", client_ip="192.0.2.10", json=payload
            )
        self.assertEqual(503, response.status_code)
        self.assertEqual(401, remote_response.status_code)

    async def test_valid_auth_is_required_for_ai_outside_guest_demo_mode(self):
        services = Mock()
        services.verify_id_token.return_value = {"uid": "verified-user"}
        main.app.state.firebase = services
        payload = {
            "task_title": "Bài tập",
            "subject": "Android",
            "description": "",
            "existing_steps": [],
        }
        with patch.dict(os.environ, {"OPENAI_API_KEY": "", "ALLOW_LOOPBACK_GUEST_AI": "false"}):
            response = await self.request(
                "POST", "/ai/task-breakdown",
                headers={"Authorization": "Bearer valid-id-token"},
                json=payload,
            )
        self.assertEqual(503, response.status_code)
        services.verify_id_token.assert_called_once_with("valid-id-token")


if __name__ == "__main__":
    unittest.main()
