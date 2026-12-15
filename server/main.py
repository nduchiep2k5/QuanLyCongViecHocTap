"""Small FastAPI proxy for study-task AI. Secrets stay in this process."""

from __future__ import annotations

import asyncio
import ipaddress
import json
import logging
import os
from contextlib import asynccontextmanager
from datetime import date
from typing import Annotated, AsyncIterator

from fastapi import APIRouter, Depends, FastAPI, HTTPException, Request
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from openai import APIError, AsyncOpenAI
from pydantic import BaseModel, Field, field_validator, model_validator
from sync_api import create_sync_router

from firebase_services import (
    FirebaseConfigurationError,
    FirebaseAuthenticationError,
    FirebaseInitializationError,
    FirebaseNotConfiguredError,
    FirebaseOperationError,
    FirebasePermissionError,
    FirebaseServices,
    initialize_firebase,
)

logger = logging.getLogger("study_ai")
AI_TIMEOUT_SECONDS = float(os.getenv("AI_TIMEOUT_SECONDS", "25"))
bearer_scheme = HTTPBearer(auto_error=False)
MAX_STEPS = 12
MIN_STEPS = 3


@asynccontextmanager
async def lifespan(application: FastAPI) -> AsyncIterator[None]:
    application.state.firebase: FirebaseServices | None = None
    try:
        application.state.firebase = initialize_firebase()
    except FirebaseNotConfiguredError:
        logger.info(
            "Firebase Admin SDK credentials are missing; authenticated routes will report setup guidance"
        )
    except (FirebaseConfigurationError, FirebaseInitializationError) as exc:
        # Keep the existing AI API available when optional Firebase setup is invalid.
        logger.warning("Firebase Admin SDK is unavailable (%s)", type(exc).__name__)
    yield


app = FastAPI(title="Study Planner AI", version="1.0.0", lifespan=lifespan)
auth_router = APIRouter(prefix="/v1", tags=["authentication"])


def _firebase_identity(
    request: Request,
    credentials: HTTPAuthorizationCredentials | None,
) -> dict:
    if credentials is None or credentials.scheme.lower() != "bearer":
        raise HTTPException(
            status_code=401,
            detail="A Firebase ID token is required",
            headers={"WWW-Authenticate": "Bearer"},
        )
    services: FirebaseServices | None = getattr(request.app.state, "firebase", None)
    if services is None:
        raise HTTPException(
            status_code=503,
            detail=(
                "Firebase Admin SDK is unavailable. Set GOOGLE_APPLICATION_CREDENTIALS "
                "to a readable service-account JSON file for this Firebase project."
            ),
        )
    try:
        claims = services.verify_id_token(credentials.credentials)
    except FirebaseAuthenticationError as exc:
        raise HTTPException(
            status_code=401,
            detail="Firebase ID token is invalid, expired, or revoked",
            headers={"WWW-Authenticate": "Bearer"},
        ) from exc
    except FirebasePermissionError as exc:
        raise HTTPException(status_code=403, detail="Firebase account is disabled") from exc
    except FirebaseOperationError as exc:
        logger.warning("Firebase authentication is unavailable (%s)", type(exc).__name__)
        raise HTTPException(status_code=503, detail="Firebase token verification is unavailable") from exc

    # The Admin SDK adds uid to verified claims. Never accept identity from request data.
    uid = claims.get("uid")
    if not isinstance(uid, str) or not uid.strip():
        raise HTTPException(status_code=401, detail="Firebase ID token has no user identity")
    return {"uid": uid}


def require_authenticated_identity(
    request: Request,
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer_scheme),
) -> dict:
    return _firebase_identity(request, credentials)


def _guest_ai_demo_enabled(request: Request) -> bool:
    if os.getenv("ALLOW_LOOPBACK_GUEST_AI", "false").strip().lower() not in {"1", "true", "yes"}:
        return False
    host = request.client.host if request.client is not None else ""
    try:
        return ipaddress.ip_address(host).is_loopback
    except ValueError:
        return False


def require_ai_identity(
    request: Request,
    credentials: HTTPAuthorizationCredentials | None = Depends(bearer_scheme),
) -> dict | None:
    if credentials is None and _guest_ai_demo_enabled(request):
        return None
    return _firebase_identity(request, credentials)


class BreakdownRequest(BaseModel):
    task_title: Annotated[str, Field(min_length=1, max_length=200)]
    subject: Annotated[str, Field(max_length=120)] = ""
    description: Annotated[str, Field(max_length=2000)] = ""
    existing_steps: list[Annotated[str, Field(min_length=1, max_length=180)]] = Field(
        default_factory=list, max_length=50
    )

    @field_validator("task_title", "subject", "description")
    @classmethod
    def trim_text(cls, value: str) -> str:
        return value.strip()


class BreakdownResponse(BaseModel):
    steps: list[str]


class PlanStep(BaseModel):
    id: int = Field(gt=0)
    title: str = Field(min_length=1, max_length=180)


class PlanRequest(BaseModel):
    task_title: str = Field(min_length=1, max_length=200)
    today: date
    due_date: date
    daily_limit: int = Field(ge=1, le=5)
    steps: list[PlanStep] = Field(min_length=1, max_length=100)

    @model_validator(mode="after")
    def validate_window_and_capacity(self) -> "PlanRequest":
        if self.due_date < self.today:
            raise ValueError("due_date must be today or later")
        if len({step.id for step in self.steps}) != len(self.steps):
            raise ValueError("step ids must be unique")
        capacity = (self.due_date - self.today).days + 1
        if len(self.steps) > capacity * self.daily_limit:
            raise ValueError("not enough days for the requested daily limit")
        return self


class PlanAssignment(BaseModel):
    step_id: int = Field(gt=0)
    date: date


class PlanResponse(BaseModel):
    assignments: list[PlanAssignment]


def _client() -> AsyncOpenAI:
    key = os.getenv("OPENAI_API_KEY", "").strip()
    if not key:
        raise HTTPException(status_code=503, detail="AI service is not configured")
    return AsyncOpenAI(api_key=key, timeout=AI_TIMEOUT_SECONDS, max_retries=0)


async def _generate_json(system: str, payload: dict) -> dict:
    client = _client()
    model = os.getenv("OPENAI_MODEL", "gpt-4o-mini").strip() or "gpt-4o-mini"
    try:
        completion = await asyncio.wait_for(
            client.chat.completions.create(
                model=model,
                temperature=0.2,
                response_format={"type": "json_object"},
                messages=[
                    {"role": "system", "content": system},
                    {"role": "user", "content": json.dumps(payload, ensure_ascii=False)},
                ],
            ),
            timeout=AI_TIMEOUT_SECONDS,
        )
    except asyncio.TimeoutError as exc:
        raise HTTPException(status_code=504, detail="AI request timed out") from exc
    except APIError as exc:
        # Keep provider payloads and credentials out of app responses and logs.
        logger.warning("AI provider request failed (%s)", type(exc).__name__)
        raise HTTPException(status_code=502, detail="AI provider request failed") from exc
    except Exception as exc:
        logger.warning("AI request failed (%s)", type(exc).__name__)
        raise HTTPException(status_code=502, detail="AI provider request failed") from exc
    finally:
        await client.close()

    content = completion.choices[0].message.content if completion.choices else None
    if not content:
        raise HTTPException(status_code=502, detail="AI returned an empty response")
    try:
        result = json.loads(content)
    except json.JSONDecodeError as exc:
        raise HTTPException(status_code=502, detail="AI returned invalid JSON") from exc
    if not isinstance(result, dict):
        raise HTTPException(status_code=502, detail="AI returned an invalid response")
    return result


@app.get("/health")
async def health(request: Request) -> dict[str, bool | str]:
    return {
        "status": "ok",
        "ai_configured": bool(os.getenv("OPENAI_API_KEY", "").strip()),
        "firebase_admin_initialized": getattr(request.app.state, "firebase", None) is not None,
    }


@auth_router.get("/me")
async def current_user(
    identity: dict = Depends(require_authenticated_identity),
) -> dict[str, str]:
    return {"uid": identity["uid"]}


app.include_router(auth_router)
app.include_router(create_sync_router(require_authenticated_identity))


@app.post("/ai/task-breakdown", response_model=BreakdownResponse)
async def task_breakdown(
    request: BreakdownRequest,
    _identity: dict | None = Depends(require_ai_identity),
) -> BreakdownResponse:
    data = request.model_dump()
    result = await _generate_json(
        "Break a student's task into 3 to 12 concrete, ordered, achievable steps. "
        "Use the task subject and description. Do not repeat existing steps. "
        "Write concise Vietnamese titles. Return JSON only as {\"steps\":[\"...\"]}.",
        data,
    )
    raw_steps = result.get("steps")
    if not isinstance(raw_steps, list) or not MIN_STEPS <= len(raw_steps) <= MAX_STEPS:
        raise HTTPException(status_code=502, detail="AI returned an invalid step list")
    steps: list[str] = []
    seen = {step.strip().casefold() for step in request.existing_steps}
    for raw in raw_steps:
        if not isinstance(raw, str):
            raise HTTPException(status_code=502, detail="AI returned an invalid step")
        title = raw.strip()
        key = title.casefold()
        if not title or len(title) > 180 or key in seen:
            raise HTTPException(status_code=502, detail="AI returned duplicate or invalid steps")
        seen.add(key)
        steps.append(title)
    return BreakdownResponse(steps=steps)


@app.post("/ai/study-plan", response_model=PlanResponse)
async def study_plan(
    request: PlanRequest,
    _identity: dict | None = Depends(require_ai_identity),
) -> PlanResponse:
    index_to_step_id = {index: step.id for index, step in enumerate(request.steps, start=1)}
    model_payload = request.model_dump(mode="json")
    # Short sequential identifiers are easier for the model to copy accurately than Room IDs.
    model_payload["steps"] = [
        {"id": index, "title": step.title}
        for index, step in enumerate(request.steps, start=1)
    ]
    system = (
        "Create a practical study schedule for every supplied step. Spread work across "
        "the available dates when reasonable, respect the daily limit, and finish by due_date. "
        "The response must contain exactly one assignment for every supplied step_id, without "
        "omitting or repeating any id. Return JSON only as "
        "{\"assignments\":[{\"step_id\":1,\"date\":\"YYYY-MM-DD\"}]} ."
    )
    validation_error = ""
    assignments: list[PlanAssignment] = []
    for attempt in range(2):
        payload = dict(model_payload)
        if validation_error:
            payload["correction"] = (
                f"The previous schedule was invalid: {validation_error}. "
                f"There are {len(request.steps)} steps. Use every step_id from 1 through "
                f"{len(request.steps)} exactly once and obey the date window and daily_limit."
            )
        result = await _generate_json(system, payload)
        try:
            raw = result.get("assignments")
            if not isinstance(raw, list) or len(raw) != len(request.steps):
                raise ValueError(
                    f"expected {len(request.steps)} assignments, received "
                    f"{len(raw) if isinstance(raw, list) else 'no list'}"
                )
            assignments = [PlanAssignment.model_validate(item) for item in raw]
            expected_indexes = set(index_to_step_id)
            actual_indexes = [item.step_id for item in assignments]
            if set(actual_indexes) != expected_indexes or len(actual_indexes) != len(set(actual_indexes)):
                raise ValueError("every step_id must appear exactly once")
            daily_counts: dict[date, int] = {}
            for item in assignments:
                if not request.today <= item.date <= request.due_date:
                    raise ValueError("a date falls outside the allowed range")
                daily_counts[item.date] = daily_counts.get(item.date, 0) + 1
            if any(count > request.daily_limit for count in daily_counts.values()):
                raise ValueError("the daily limit is exceeded")
            validation_error = ""
            break
        except Exception as exc:
            validation_error = str(exc)
            if attempt == 1:
                logger.warning("Rejected AI study plan after one repair attempt: %s", validation_error)
                raise HTTPException(
                    status_code=502,
                    detail="AI could not return a complete plan within the requested limits",
                ) from exc
    assignments.sort(key=lambda item: (item.date, item.step_id))
    return PlanResponse(assignments=[
        PlanAssignment(step_id=index_to_step_id[item.step_id], date=item.date)
        for item in assignments
    ])
