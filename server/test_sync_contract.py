import unittest
from pydantic import ValidationError

from sync_models import PushRequest, TaskContent


class SyncContractTests(unittest.TestCase):
    def task_payload(self, **overrides):
        payload = {
            "subjectId": "00000000-0000-0000-0000-000000000001",
            "title": "Bài tập Room",
            "description": "",
            "dueAtMillis": None,
            "priority": 2,
            "status": "TODO",
            "reminderMinutes": 1_440,
            "steps": [
                {
                    "syncId": "00000000-0000-0000-0000-000000000002",
                    "title": "Thiết kế",
                    "position": 0,
                    "isCompleted": False,
                }
            ],
            "planEntries": [
                {
                    "syncId": "00000000-0000-0000-0000-000000000003",
                    "stepSyncId": "00000000-0000-0000-0000-000000000002",
                    "plannedStartMillis": 1_800_000_000_000,
                    "plannedEndMillis": 1_800_086_400_000,
                    "note": "",
                }
            ],
        }
        payload.update(overrides)
        return payload

    def test_operation_contract_uses_camel_case_and_validates_subject_content(self):
        request = PushRequest.model_validate({
            "operations": [{
                "operationId": "10000000-0000-0000-0000-000000000001",
                "type": "subject.upsert",
                "syncId": "10000000-0000-0000-0000-000000000002",
                "baseVersion": 0,
                "content": {"subjectName": "  Android  ", "colorHex": "#5146E5"},
            }]
        })
        operation = request.operations[0]
        self.assertEqual("Android", operation.content.subject_name)
        self.assertEqual("subject.upsert", operation.type)
        self.assertEqual(0, operation.base_version)

    def test_task_aggregate_keeps_historical_plan_without_step(self):
        payload = self.task_payload(planEntries=[{
            "syncId": "00000000-0000-0000-0000-000000000004",
            "stepSyncId": None,
            "plannedStartMillis": 1_800_000_000_000,
            "plannedEndMillis": 1_800_086_400_000,
            "note": "Kế hoạch lịch sử",
        }])
        task = TaskContent.model_validate(payload)
        self.assertIsNone(task.plan_entries[0].step_sync_id)
        self.assertEqual("Kế hoạch lịch sử", task.plan_entries[0].note)

    def test_task_status_matches_partial_step_progress(self):
        payload = self.task_payload(status="IN_PROGRESS")
        payload["steps"][0]["isCompleted"] = True
        # One completed step out of two is represented as in progress.
        payload["steps"].append({
            "syncId": "00000000-0000-0000-0000-000000000005",
            "title": "Kiểm thử",
            "position": 1,
            "isCompleted": False,
        })
        task = TaskContent.model_validate(payload)
        self.assertEqual("IN_PROGRESS", task.status)

    def test_task_rejects_invalid_relationships_and_progress(self):
        invalid_payloads = [
            self.task_payload(planEntries=[{
                "syncId": "00000000-0000-0000-0000-000000000003",
                "stepSyncId": "00000000-0000-0000-0000-000000000099",
                "plannedStartMillis": 1_800_000_000_000,
                "plannedEndMillis": 1_800_086_400_000,
                "note": "",
            }]),
            self.task_payload(status="COMPLETED"),
            self.task_payload(reminderMinutes=30),
        ]
        for payload in invalid_payloads:
            with self.subTest(payload=payload):
                with self.assertRaises(ValidationError):
                    TaskContent.model_validate(payload)


if __name__ == "__main__":
    unittest.main()
