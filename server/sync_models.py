"""Request and response models for the versioned personal sync API."""

from __future__ import annotations

from typing import Annotated, Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator


def _camel_case(value: str) -> str:
    first, *rest = value.split("_")
    return first + "".join(part[:1].upper() + part[1:] for part in rest)


class SyncModel(BaseModel):
    model_config = ConfigDict(
        alias_generator=_camel_case,
        populate_by_name=True,
        extra="forbid",
    )


class SubjectContent(SyncModel):
    subject_name: str = Field(min_length=1, max_length=120)
    color_hex: str = Field(pattern=r"^#[0-9a-fA-F]{6}$")

    @field_validator("subject_name")
    @classmethod
    def trim_subject_name(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("subjectName must not be blank")
        return value


class StepContent(SyncModel):
    sync_id: UUID
    title: str = Field(min_length=1, max_length=180)
    position: int = Field(ge=0, le=100_000)
    is_completed: bool

    @field_validator("title")
    @classmethod
    def trim_title(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("step title must not be blank")
        return value


class PlanEntryContent(SyncModel):
    sync_id: UUID
    step_sync_id: UUID | None = None
    planned_start_millis: int = Field(ge=0)
    planned_end_millis: int = Field(ge=0)
    note: str = Field(default="", max_length=1_000)

    @model_validator(mode="after")
    def validate_time_window(self) -> "PlanEntryContent":
        if self.planned_end_millis <= self.planned_start_millis:
            raise ValueError("plannedEndMillis must be after plannedStartMillis")
        return self


class TaskContent(SyncModel):
    subject_id: UUID
    title: str = Field(min_length=1, max_length=200)
    description: str = Field(default="", max_length=2_000)
    due_at_millis: int | None = Field(default=None, ge=0)
    priority: int = Field(ge=0, le=2)
    status: Literal["TODO", "IN_PROGRESS", "COMPLETED"]
    reminder_minutes: Literal[60, 1_440] | None = None
    steps: list[StepContent] = Field(default_factory=list, max_length=500)
    plan_entries: list[PlanEntryContent] = Field(default_factory=list, max_length=500)

    @field_validator("title")
    @classmethod
    def trim_task_title(cls, value: str) -> str:
        value = value.strip()
        if not value:
            raise ValueError("title must not be blank")
        return value

    @field_validator("description")
    @classmethod
    def trim_description(cls, value: str) -> str:
        return value.strip()

    @model_validator(mode="after")
    def validate_aggregate_relations(self) -> "TaskContent":
        step_ids = [step.sync_id for step in self.steps]
        step_positions = [step.position for step in self.steps]
        plan_ids = [entry.sync_id for entry in self.plan_entries]
        linked_step_ids = [
            entry.step_sync_id
            for entry in self.plan_entries
            if entry.step_sync_id is not None
        ]
        if len(step_ids) != len(set(step_ids)):
            raise ValueError("step syncId values must be unique within a task")
        if len(step_positions) != len(set(step_positions)):
            raise ValueError("step positions must be unique within a task")
        if len(plan_ids) != len(set(plan_ids)):
            raise ValueError("plan entry syncId values must be unique within a task")
        if len(linked_step_ids) != len(set(linked_step_ids)):
            raise ValueError("a step may have at most one plan entry")
        if not set(linked_step_ids).issubset(set(step_ids)):
            raise ValueError("plan entries may only reference steps in this task")

        if self.steps:
            completed_count = sum(step.is_completed for step in self.steps)
            expected_status = "COMPLETED" if completed_count == len(self.steps) else (
                "IN_PROGRESS" if completed_count else "TODO"
            )
            if self.status != expected_status:
                raise ValueError("status must match the task step completion state")
        return self


class SubjectUpsertOperation(SyncModel):
    operation_id: UUID
    type: Literal["subject.upsert"]
    sync_id: UUID
    base_version: int = Field(ge=0, le=9_223_372_036_854_775_807)
    content: SubjectContent


class SubjectDeleteContent(SyncModel):
    pass


class SubjectDeleteOperation(SyncModel):
    operation_id: UUID
    type: Literal["subject.delete"]
    sync_id: UUID
    base_version: int = Field(ge=0, le=9_223_372_036_854_775_807)
    content: SubjectDeleteContent


class TaskUpsertOperation(SyncModel):
    operation_id: UUID
    type: Literal["task.upsert"]
    sync_id: UUID
    base_version: int = Field(ge=0, le=9_223_372_036_854_775_807)
    content: TaskContent


class TaskDeleteContent(SyncModel):
    subject_id: UUID


class TaskDeleteOperation(SyncModel):
    operation_id: UUID
    type: Literal["task.delete"]
    sync_id: UUID
    base_version: int = Field(ge=0, le=9_223_372_036_854_775_807)
    content: TaskDeleteContent


SyncOperation = Annotated[
    SubjectUpsertOperation
    | SubjectDeleteOperation
    | TaskUpsertOperation
    | TaskDeleteOperation,
    Field(discriminator="type"),
]


class PushRequest(SyncModel):
    operations: list[SyncOperation] = Field(min_length=1, max_length=20)


class PushResult(SyncModel):
    operation_id: UUID
    sync_id: UUID
    version: int = Field(ge=1)
    deleted: bool
    replayed: bool = False


class PushResponse(SyncModel):
    results: list[PushResult]


class SubjectSnapshot(SyncModel):
    sync_id: UUID
    version: int = Field(ge=1)
    deleted: bool
    content: SubjectContent | None


class TaskSnapshot(SyncModel):
    sync_id: UUID
    subject_id: UUID | None
    version: int = Field(ge=1)
    deleted: bool
    content: TaskContent | None


class PullResponse(SyncModel):
    schema_version: Literal[1] = 1
    subjects: list[SubjectSnapshot]
    tasks: list[TaskSnapshot]
