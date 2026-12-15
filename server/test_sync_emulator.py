"""Integration tests against a local Firestore Emulator, never production."""

from __future__ import annotations

import os
import asyncio
import unittest
from types import SimpleNamespace
from urllib.parse import quote
from uuid import uuid4

import firebase_admin
import httpx
from firebase_admin import credentials, firestore
from google.auth.credentials import AnonymousCredentials

import main


class _EmulatorCredential(credentials.Base):
    def get_credential(self):
        return AnonymousCredentials()


@unittest.skipUnless(
    os.getenv("FIRESTORE_EMULATOR_HOST"),
    "set FIRESTORE_EMULATOR_HOST to run Firestore integration tests",
)
class FirestoreSyncEmulatorTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        project_id = os.getenv("GCLOUD_PROJECT", "demo-study-sync")
        if not project_id.startswith("demo-"):
            self.fail("sync emulator tests require a demo-* Firebase project ID")

        self.previous_firebase = getattr(main.app.state, "firebase", None)
        self.previous_override = main.app.dependency_overrides.get(
            main.require_authenticated_identity
        )
        self.uid_a = f"test-a-{uuid4().hex}"
        self.uid_b = f"test-b-{uuid4().hex}"
        self.active_uid = [self.uid_a]
        self.app_name = f"sync-test-{uuid4().hex}"
        self.admin_app = firebase_admin.initialize_app(
            _EmulatorCredential(),
            options={"projectId": project_id},
            name=self.app_name,
        )
        self.db = firestore.client(app=self.admin_app)
        main.app.state.firebase = SimpleNamespace(firestore=self.db)

        def trusted_test_uid():
            return {"uid": self.active_uid[0]}

        main.app.dependency_overrides[main.require_authenticated_identity] = trusted_test_uid
        self.transport = httpx.ASGITransport(app=main.app, client=("127.0.0.1", 43210))
        self.client = httpx.AsyncClient(transport=self.transport, base_url="http://testserver")

    async def asyncTearDown(self):
        await self.client.aclose()
        for uid in (self.uid_a, self.uid_b):
            user_ref = self.db.collection("syncUsers").document(quote(uid, safe=""))
            for collection in ("operations", "tasks", "subjects"):
                for snapshot in user_ref.collection(collection).stream():
                    snapshot.reference.delete()
        main.app.state.firebase = self.previous_firebase
        if self.previous_override is None:
            main.app.dependency_overrides.pop(main.require_authenticated_identity, None)
        else:
            main.app.dependency_overrides[main.require_authenticated_identity] = self.previous_override
        firebase_admin.delete_app(self.admin_app)

    async def push(self, uid: str, operations: list[dict]) -> httpx.Response:
        self.active_uid[0] = uid
        return await self.client.post(
            "/v1/sync/push",
            json={"operations": operations},
        )

    async def pull(self, uid: str) -> httpx.Response:
        self.active_uid[0] = uid
        return await self.client.get("/v1/sync/pull")

    @staticmethod
    def subject_operation(operation_id: str, sync_id: str, name: str) -> dict:
        return {
            "operationId": operation_id,
            "type": "subject.upsert",
            "syncId": sync_id,
            "baseVersion": 0,
            "content": {"subjectName": name, "colorHex": "#5146E5"},
        }

    @staticmethod
    def task_operation(
        operation_id: str,
        sync_id: str,
        subject_id: str,
        base_version: int,
        title: str,
    ) -> dict:
        return {
            "operationId": operation_id,
            "type": "task.upsert",
            "syncId": sync_id,
            "baseVersion": base_version,
            "content": {
                "subjectId": subject_id,
                "title": title,
                "description": "",
                "dueAtMillis": None,
                "priority": 1,
                "status": "TODO",
                "reminderMinutes": None,
                "steps": [],
                "planEntries": [],
            },
        }

    async def test_uid_isolation_duplicate_receipt_and_stale_version_conflict(self):
        subject_id = str(uuid4())
        task_id = str(uuid4())
        subject_a = self.subject_operation(str(uuid4()), subject_id, "Môn của A")
        subject_b = self.subject_operation(str(uuid4()), subject_id, "Môn của B")

        created = await self.push(self.uid_a, [subject_a])
        self.assertEqual(200, created.status_code, created.text)
        self.assertEqual(1, created.json()["results"][0]["version"])

        emulator_host = os.getenv("FIRESTORE_EMULATOR_HOST", "127.0.0.1:8080")
        direct_path = (
            f"/v1/projects/{os.getenv('GCLOUD_PROJECT', 'demo-study-sync')}"
            f"/databases/(default)/documents/syncUsers/{quote(self.uid_a, safe='')}"
            f"/subjects/{subject_id}"
        )
        async with httpx.AsyncClient() as direct_client:
            direct_read = await direct_client.get(f"http://{emulator_host}{direct_path}")
        self.assertEqual(403, direct_read.status_code, direct_read.text)

        replay = await self.push(self.uid_a, [subject_a])
        self.assertEqual(200, replay.status_code, replay.text)
        self.assertTrue(replay.json()["results"][0]["replayed"])

        task_a = self.task_operation(str(uuid4()), task_id, subject_id, 0, "Nhiệm vụ A")
        self.assertEqual(200, (await self.push(self.uid_a, [task_a])).status_code)

        foreign_task = self.task_operation(
            str(uuid4()), str(uuid4()), subject_id, 0, "Không thuộc B"
        )
        foreign = await self.push(self.uid_b, [foreign_task])
        self.assertEqual(409, foreign.status_code)
        self.assertEqual("parent_deleted", foreign.json()["detail"]["conflicts"][0]["code"])

        self.assertEqual(200, (await self.push(self.uid_b, [subject_b])).status_code)
        task_b = self.task_operation(str(uuid4()), task_id, subject_id, 0, "Nhiệm vụ B")
        self.assertEqual(200, (await self.push(self.uid_b, [task_b])).status_code)

        pulled_a = (await self.pull(self.uid_a)).json()
        pulled_b = (await self.pull(self.uid_b)).json()
        self.assertEqual("Môn của A", pulled_a["subjects"][0]["content"]["subjectName"])
        self.assertEqual("Môn của B", pulled_b["subjects"][0]["content"]["subjectName"])
        self.assertEqual("Nhiệm vụ A", pulled_a["tasks"][0]["content"]["title"])
        self.assertEqual("Nhiệm vụ B", pulled_b["tasks"][0]["content"]["title"])

        update = self.task_operation(str(uuid4()), task_id, subject_id, 1, "Nhiệm vụ A mới")
        applied = await self.push(self.uid_a, [update])
        self.assertEqual(2, applied.json()["results"][0]["version"])
        stale = self.task_operation(str(uuid4()), task_id, subject_id, 1, "Sửa từ bản cũ")
        conflict = await self.push(self.uid_a, [stale])
        self.assertEqual(409, conflict.status_code)
        detail = conflict.json()["detail"]["conflicts"][0]
        self.assertEqual("version_conflict", detail["code"])
        self.assertEqual(2, detail["currentVersion"])
        self.assertEqual("Nhiệm vụ A mới", detail["current"]["content"]["title"])

    async def test_task_tombstone_is_idempotent_and_prevents_resurrection(self):
        subject_id = str(uuid4())
        task_id = str(uuid4())
        self.assertEqual(200, (await self.push(
            self.uid_a,
            [self.subject_operation(str(uuid4()), subject_id, "Android")],
        )).status_code)
        self.assertEqual(200, (await self.push(
            self.uid_a,
            [self.task_operation(str(uuid4()), task_id, subject_id, 0, "Cần xóa")],
        )).status_code)
        deletion = {
            "operationId": str(uuid4()),
            "type": "task.delete",
            "syncId": task_id,
            "baseVersion": 1,
            "content": {"subjectId": subject_id},
        }
        deleted = await self.push(self.uid_a, [deletion])
        self.assertEqual(2, deleted.json()["results"][0]["version"])
        replay = await self.push(self.uid_a, [deletion])
        self.assertTrue(replay.json()["results"][0]["replayed"])

        resurrection = self.task_operation(str(uuid4()), task_id, subject_id, 2, "Không được sống lại")
        rejected = await self.push(self.uid_a, [resurrection])
        self.assertEqual(409, rejected.status_code)
        self.assertEqual("entity_deleted", rejected.json()["detail"]["conflicts"][0]["code"])
        pulled = await self.pull(self.uid_a)
        self.assertEqual(2, pulled.json()["tasks"][0]["version"])
        self.assertTrue(pulled.json()["tasks"][0]["deleted"])

    async def test_deleted_subject_tombstones_children_and_rejects_late_task_edit(self):
        subject_id = str(uuid4())
        task_id = str(uuid4())
        self.assertEqual(200, (await self.push(
            self.uid_a,
            [self.subject_operation(str(uuid4()), subject_id, "Android")],
        )).status_code)
        self.assertEqual(200, (await self.push(
            self.uid_a,
            [self.task_operation(str(uuid4()), task_id, subject_id, 0, "Con")],
        )).status_code)
        deletion = {
            "operationId": str(uuid4()),
            "type": "subject.delete",
            "syncId": subject_id,
            "baseVersion": 1,
            "content": {},
        }
        self.assertEqual(200, (await self.push(self.uid_a, [deletion])).status_code)

        pulled = (await self.pull(self.uid_a)).json()
        self.assertTrue(pulled["subjects"][0]["deleted"])
        self.assertTrue(pulled["tasks"][0]["deleted"])
        self.assertEqual(2, pulled["tasks"][0]["version"])

        late_edit = self.task_operation(str(uuid4()), task_id, subject_id, 1, "Sửa cũ")
        rejected = await self.push(self.uid_a, [late_edit])
        self.assertEqual(409, rejected.status_code)
        self.assertEqual("parent_deleted", rejected.json()["detail"]["conflicts"][0]["code"])
        self.assertIsNone(rejected.json()["detail"]["conflicts"][0]["current"])

    async def test_reusing_operation_id_with_different_content_is_rejected(self):
        subject_id = str(uuid4())
        operation_id = str(uuid4())
        original = self.subject_operation(operation_id, subject_id, "Android")
        self.assertEqual(200, (await self.push(self.uid_a, [original])).status_code)
        changed = self.subject_operation(operation_id, subject_id, "Khác")
        response = await self.push(self.uid_a, [changed])
        self.assertEqual(409, response.status_code)
        self.assertEqual("operation_id_reused", response.json()["detail"]["conflicts"][0]["code"])

    async def test_concurrent_edits_of_one_version_apply_only_one_change(self):
        subject_id = str(uuid4())
        task_id = str(uuid4())
        self.assertEqual(200, (await self.push(
            self.uid_a,
            [self.subject_operation(str(uuid4()), subject_id, "Android")],
        )).status_code)
        self.assertEqual(200, (await self.push(
            self.uid_a,
            [self.task_operation(str(uuid4()), task_id, subject_id, 0, "Gốc")],
        )).status_code)

        edits = [
            self.task_operation(str(uuid4()), task_id, subject_id, 1, "Sửa từ D1"),
            self.task_operation(str(uuid4()), task_id, subject_id, 1, "Sửa từ D2"),
        ]
        first, second = await asyncio.gather(
            self.push(self.uid_a, [edits[0]]),
            self.push(self.uid_a, [edits[1]]),
        )
        self.assertEqual([200, 409], sorted([first.status_code, second.status_code]))
        conflict = first if first.status_code == 409 else second
        self.assertEqual(2, conflict.json()["detail"]["conflicts"][0]["currentVersion"])
        pulled = await self.pull(self.uid_a)
        self.assertEqual(2, pulled.json()["tasks"][0]["version"])

    async def test_oversized_aggregate_is_rejected_without_truncating_or_writing(self):
        subject_id = str(uuid4())
        self.assertEqual(200, (await self.push(
            self.uid_a,
            [self.subject_operation(str(uuid4()), subject_id, "Android")],
        )).status_code)
        steps = [
            {
                "syncId": str(uuid4()),
                "title": "x" * 180,
                "position": position,
                "isCompleted": False,
            }
            for position in range(500)
        ]
        plan_entries = [
            {
                "syncId": str(uuid4()),
                "stepSyncId": step["syncId"],
                "plannedStartMillis": 1_800_000_000_000,
                "plannedEndMillis": 1_800_086_400_000,
                "note": "ế" * 1_000,
            }
            for step in steps
        ]
        oversized = self.task_operation(
            str(uuid4()), str(uuid4()), subject_id, 0, "Lưu nguyên văn"
        )
        oversized["content"].update({"steps": steps, "planEntries": plan_entries})
        response = await self.push(self.uid_a, [oversized])
        self.assertEqual(413, response.status_code)
        self.assertEqual([], (await self.pull(self.uid_a)).json()["tasks"])


if __name__ == "__main__":
    unittest.main()
