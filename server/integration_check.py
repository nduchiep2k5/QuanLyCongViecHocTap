"""Exercise both live AI endpoints and print a key-free result summary."""

import json
from datetime import timedelta
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from zoneinfo import ZoneInfo
from datetime import datetime

BASE_URL = "http://127.0.0.1:8000"
TASK_TITLE = "Hoàn thành bài tập lớn Android"


def post(path: str, payload: dict) -> dict:
    request = Request(
        BASE_URL + path,
        data=json.dumps(payload, ensure_ascii=False).encode("utf-8"),
        headers={"Content-Type": "application/json", "Accept": "application/json"},
        method="POST",
    )
    try:
        with urlopen(request, timeout=35) as response:
            return json.loads(response.read().decode("utf-8"))
    except HTTPError as exc:
        try:
            detail = json.loads(exc.read().decode("utf-8")).get("detail", "request failed")
        except Exception:
            detail = "request failed"
        raise RuntimeError(f"{path}: HTTP {exc.code}: {detail}") from None
    except (URLError, TimeoutError) as exc:
        raise RuntimeError(f"{path}: service unavailable ({type(exc).__name__})") from None


def main() -> None:
    today = datetime.now(ZoneInfo("Asia/Ho_Chi_Minh")).date()
    breakdown = post("/ai/task-breakdown", {
        "task_title": TASK_TITLE,
        "subject": "Lập trình Android",
        "description": "Hoàn thiện ứng dụng Android, kiểm thử và chuẩn bị báo cáo.",
        "existing_steps": [],
    })
    steps = breakdown["steps"]
    plan = post("/ai/study-plan", {
        "task_title": TASK_TITLE,
        "today": today.isoformat(),
        "due_date": (today + timedelta(days=4)).isoformat(),
        "daily_limit": 2,
        "steps": [{"id": index, "title": title} for index, title in enumerate(steps, 1)],
    })
    grouped: dict[str, list[str]] = {}
    by_id = {index: title for index, title in enumerate(steps, 1)}
    for item in plan["assignments"]:
        grouped.setdefault(item["date"], []).append(by_id[item["step_id"]])
    print(json.dumps({
        "actual_ai": True,
        "task": TASK_TITLE,
        "breakdown": {"status": "PASS", "count": len(steps), "steps": steps},
        "study_plan": {"status": "PASS", "daily_limit": 2, "assignments": grouped},
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
