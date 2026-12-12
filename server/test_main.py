import asyncio
import unittest
from datetime import date
from types import SimpleNamespace
from unittest.mock import AsyncMock, patch

from fastapi import HTTPException
from pydantic import ValidationError

import main


class AiContractTests(unittest.IsolatedAsyncioTestCase):
    async def test_breakdown_accepts_ordered_unique_ai_steps(self):
        request = main.BreakdownRequest(
            task_title="Hoàn thành bài tập lớn Android", subject="Lập trình Android"
        )
        with patch.object(main, "_generate_json", new=AsyncMock(return_value={
            "steps": ["Phân tích yêu cầu", "Thiết kế dữ liệu", "Kiểm thử ứng dụng"]
        })):
            response = await main.task_breakdown(request)
        self.assertEqual(3, len(response.steps))
        self.assertEqual("Phân tích yêu cầu", response.steps[0])

    async def test_breakdown_rejects_existing_or_duplicate_suggestions(self):
        request = main.BreakdownRequest(
            task_title="Bài lớn", existing_steps=["Thiết kế dữ liệu"]
        )
        with patch.object(main, "_generate_json", new=AsyncMock(return_value={
            "steps": ["Thiết kế dữ liệu", "Viết giao diện", "Kiểm thử"]
        })):
            with self.assertRaises(HTTPException) as caught:
                await main.task_breakdown(request)
        self.assertEqual(502, caught.exception.status_code)

    async def test_plan_requires_each_step_once_within_dates_and_daily_limit(self):
        request = main.PlanRequest(
            task_title="Bài lớn",
            today=date(2026, 12, 12),
            due_date=date(2026, 12, 13),
            daily_limit=2,
            steps=[main.PlanStep(id=10, title="Thiết kế"), main.PlanStep(id=11, title="Code")],
        )
        with patch.object(main, "_generate_json", new=AsyncMock(return_value={
            "assignments": [
                {"step_id": 2, "date": "2026-12-13"},
                {"step_id": 1, "date": "2026-12-12"},
            ]
        })):
            response = await main.study_plan(request)
        self.assertEqual([10, 11], [item.step_id for item in response.assignments])
        self.assertEqual([date(2026, 12, 12), date(2026, 12, 13)],
                         [item.date for item in response.assignments])

    async def test_plan_rejects_duplicates_out_of_range_and_over_capacity(self):
        request = main.PlanRequest(
            task_title="Bài lớn", today=date(2026, 12, 12),
            due_date=date(2026, 12, 13), daily_limit=1,
            steps=[main.PlanStep(id=10, title="A"), main.PlanStep(id=11, title="B")],
        )
        invalid_results = [
            {"assignments": [
                {"step_id": 1, "date": "2026-12-12"},
                {"step_id": 1, "date": "2026-12-13"},
            ]},
            {"assignments": [
                {"step_id": 1, "date": "2026-12-14"},
                {"step_id": 2, "date": "2026-12-13"},
            ]},
            {"assignments": [
                {"step_id": 1, "date": "2026-12-12"},
                {"step_id": 2, "date": "2026-12-12"},
            ]},
        ]
        for result in invalid_results:
            with patch.object(main, "_generate_json", new=AsyncMock(return_value=result)):
                with self.assertRaises(HTTPException) as caught:
                    await main.study_plan(request)
                self.assertEqual(502, caught.exception.status_code)

        with self.assertRaises(ValidationError):
            main.PlanRequest(
                task_title="Bài lớn", today=date(2026, 12, 12),
                due_date=date(2026, 12, 12), daily_limit=1,
                steps=[main.PlanStep(id=10, title="A"), main.PlanStep(id=11, title="B")],
            )

    async def test_incomplete_model_schedule_gets_one_repair_attempt(self):
        request = main.PlanRequest(
            task_title="Bài lớn", today=date(2026, 12, 12),
            due_date=date(2026, 12, 13), daily_limit=1,
            steps=[main.PlanStep(id=50, title="A"), main.PlanStep(id=90, title="B")],
        )
        generate = AsyncMock(side_effect=[
            {"assignments": [{"step_id": 1, "date": "2026-12-12"}]},
            {"assignments": [
                {"step_id": 1, "date": "2026-12-12"},
                {"step_id": 2, "date": "2026-12-13"},
            ]},
        ])
        with patch.object(main, "_generate_json", new=generate):
            response = await main.study_plan(request)
        self.assertEqual([50, 90], [item.step_id for item in response.assignments])
        self.assertEqual(2, generate.await_count)

    async def test_provider_call_has_a_hard_timeout(self):
        async def slow_create(**_):
            await asyncio.sleep(0.1)

        create = AsyncMock(side_effect=slow_create)
        fake_client = SimpleNamespace(
            chat=SimpleNamespace(completions=SimpleNamespace(create=create)),
            close=AsyncMock(),
        )
        with patch.object(main, "_client", return_value=fake_client), \
                patch.object(main, "AI_TIMEOUT_SECONDS", 0.01):
            with self.assertRaises(HTTPException) as caught:
                await main._generate_json("system", {"task_title": "test"})
        self.assertEqual(504, caught.exception.status_code)
        fake_client.close.assert_awaited_once()


if __name__ == "__main__":
    unittest.main()
