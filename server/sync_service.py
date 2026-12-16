"""Firestore transactions for versioned, per-account study synchronization."""

from __future__ import annotations

import hashlib
import json
import logging
from urllib.parse import quote
from uuid import UUID

from firebase_admin import firestore

from sync_models import (
    PushResult,
    SubjectDeleteOperation,
    SubjectUpsertOperation,
    SyncOperation,
    TaskDeleteOperation,
    TaskUpsertOperation,
)

logger = logging.getLogger("study_sync")

# Leave room below Firestore's 1 MiB document limit for document metadata and
# future server-owned fields. The value is enforced before every document write.
MAX_SYNC_DOCUMENT_BYTES = 750 * 1024
MAX_SYNC_SNAPSHOT_BYTES = 10 * 1024 * 1024


class SyncConflictError(RuntimeError):
    def __init__(
        self,
        *,
        operation_id: UUID,
        code: str,
        message: str,
        current: dict | None,
    ) -> None:
        super().__init__(message)
        self.operation_id = operation_id
        self.code = code
        self.message = message
        self.current = current

    def detail(self) -> dict:
        return {
            "operationId": str(self.operation_id),
            "code": self.code,
            "message": self.message,
            "currentVersion": self.current.get("version") if self.current else None,
            "current": self.current,
        }


class SyncPayloadTooLarge(RuntimeError):
    pass


class SyncStoreUnavailable(RuntimeError):
    pass


def _json_bytes(value: object) -> bytes:
    return json.dumps(
        value,
        ensure_ascii=False,
        sort_keys=True,
        separators=(",", ":"),
    ).encode("utf-8")


def _fingerprint(operation: SyncOperation) -> str:
    canonical = operation.model_dump(mode="json", by_alias=True)
    return hashlib.sha256(_json_bytes(canonical)).hexdigest()


def _operation_result(operation: SyncOperation, version: int, deleted: bool) -> dict:
    return PushResult(
        operation_id=operation.operation_id,
        sync_id=operation.sync_id,
        version=version,
        deleted=deleted,
    ).model_dump(mode="json", by_alias=True)


def _snapshot_data(snapshot) -> dict | None:
    return snapshot.to_dict() if snapshot is not None and snapshot.exists else None


def _transaction_document(tx, reference):
    """Read one document from the transaction iterator returned by google-cloud."""
    return next(iter(tx.get(reference)), None)


def _raise_conflict(
    operation: SyncOperation,
    code: str,
    message: str,
    current: dict | None = None,
) -> None:
    raise SyncConflictError(
        operation_id=operation.operation_id,
        code=code,
        message=message,
        current=current,
    )


class FirestoreSyncService:
    """Owns the Firestore schema; callers provide only a verified Firebase UID."""

    def __init__(self, client) -> None:
        self._db = client

    def _user_ref(self, uid: str):
        # Firebase UIDs are trusted claims, but quoting keeps every valid UID in
        # exactly one document path even if it contains a path separator.
        encoded_uid = quote(uid, safe="")
        return self._db.collection("syncUsers").document(encoded_uid)

    @staticmethod
    def _check_document_size(record: dict) -> None:
        if len(_json_bytes(record)) > MAX_SYNC_DOCUMENT_BYTES:
            raise SyncPayloadTooLarge(
                "A subject or task aggregate exceeds the 750 KiB synchronization limit"
            )

    @staticmethod
    def _check_base_version(
        operation: SyncOperation,
        current: dict | None,
    ) -> None:
        current_version = current.get("version", 0) if current else 0
        if operation.base_version != current_version:
            _raise_conflict(
                operation,
                "version_conflict",
                "The record changed on another device. Pull the current version before retrying.",
                current,
            )

    def apply(self, uid: str, operation: SyncOperation) -> PushResult:
        user_ref = self._user_ref(uid)
        operation_ref = user_ref.collection("operations").document(str(operation.operation_id))
        fingerprint = _fingerprint(operation)

        try:
            transaction = self._db.transaction(max_attempts=5)

            @firestore.transactional
            def apply_transaction(tx):
                operation_snapshot = _transaction_document(tx, operation_ref)
                previous_operation = _snapshot_data(operation_snapshot)
                if previous_operation is not None:
                    if previous_operation.get("fingerprint") != fingerprint:
                        _raise_conflict(
                            operation,
                            "operation_id_reused",
                            "operationId was already used with different data.",
                        )
                    receipt = dict(previous_operation["receipt"])
                    receipt["replayed"] = True
                    return PushResult.model_validate(receipt)

                if isinstance(operation, (SubjectUpsertOperation, SubjectDeleteOperation)):
                    return self._apply_subject(tx, user_ref, operation_ref, fingerprint, operation)
                return self._apply_task(tx, user_ref, operation_ref, fingerprint, operation)

            return apply_transaction(transaction)
        except (SyncConflictError, SyncPayloadTooLarge):
            raise
        except Exception as exc:
            logger.warning("Firestore sync write failed (%s)", type(exc).__name__)
            raise SyncStoreUnavailable("Firestore synchronization is unavailable") from exc

    def _apply_subject(
        self,
        tx,
        user_ref,
        operation_ref,
        fingerprint: str,
        operation: SubjectUpsertOperation | SubjectDeleteOperation,
    ) -> PushResult:
        subject_ref = user_ref.collection("subjects").document(str(operation.sync_id))
        current = _snapshot_data(_transaction_document(tx, subject_ref))

        if isinstance(operation, SubjectUpsertOperation):
            if current is not None and current.get("deleted"):
                _raise_conflict(
                    operation,
                    "entity_deleted",
                    "A deleted subject cannot be recreated with the same syncId.",
                    current,
                )
            self._check_base_version(operation, current)
            version = (current.get("version", 0) if current else 0) + 1
            record = {
                "syncId": str(operation.sync_id),
                "version": version,
                "deleted": False,
                "content": operation.content.model_dump(mode="json", by_alias=True),
            }
            self._check_document_size(record)
            tx.set(subject_ref, record)
            result = _operation_result(operation, version, deleted=False)
        else:
            if current is None:
                self._check_base_version(operation, None)
                version = 1
                record = {
                    "syncId": str(operation.sync_id),
                    "version": version,
                    "deleted": True,
                    "content": None,
                }
                tx.set(subject_ref, record)
            elif current.get("deleted"):
                self._check_base_version(operation, current)
                version = current["version"]
            else:
                self._check_base_version(operation, current)
                version = current["version"] + 1
                record = {
                    "syncId": str(operation.sync_id),
                    "version": version,
                    "deleted": True,
                    "content": None,
                }
                tx.set(subject_ref, record)
            result = _operation_result(operation, version, deleted=True)

        tx.set(
            operation_ref,
            {"fingerprint": fingerprint, "receipt": result},
        )
        return PushResult.model_validate(result)

    def _apply_task(
        self,
        tx,
        user_ref,
        operation_ref,
        fingerprint: str,
        operation: TaskUpsertOperation | TaskDeleteOperation,
    ) -> PushResult:
        task_ref = user_ref.collection("tasks").document(str(operation.sync_id))
        current = _snapshot_data(_transaction_document(tx, task_ref))

        if isinstance(operation, TaskUpsertOperation):
            requested_subject_id = str(operation.content.subject_id)
        else:
            requested_subject_id = str(operation.content.subject_id)
            if current is not None and current.get("subjectId") != requested_subject_id:
                _raise_conflict(
                    operation,
                    "relationship_mismatch",
                    "The delete request does not match the task's current subject.",
                    current,
                )

        requested_subject_ref = user_ref.collection("subjects").document(requested_subject_id)
        requested_subject = _snapshot_data(_transaction_document(tx, requested_subject_ref))

        # Moving a task between subjects is valid only while both relationships
        # still exist. A deleted source subject makes the old aggregate terminal.
        current_subject = None
        if current is not None:
            current_subject_id = current.get("subjectId")
            if current_subject_id and current_subject_id != requested_subject_id:
                current_subject_ref = user_ref.collection("subjects").document(current_subject_id)
                current_subject = _snapshot_data(_transaction_document(tx, current_subject_ref))
            elif current_subject_id == requested_subject_id:
                current_subject = requested_subject

        if requested_subject is None or requested_subject.get("deleted"):
            _raise_conflict(
                operation,
                "parent_deleted",
                "The task's subject does not exist or has been deleted.",
                current if current_subject is not None and not current_subject.get("deleted") else None,
            )
        if current is not None and (
            current_subject is None or current_subject.get("deleted")
        ):
            _raise_conflict(
                operation,
                "parent_deleted",
                "A task whose previous subject was deleted cannot be changed or restored.",
            )

        if isinstance(operation, TaskUpsertOperation):
            if current is not None and current.get("deleted"):
                _raise_conflict(
                    operation,
                    "entity_deleted",
                    "A deleted task cannot be recreated with the same syncId.",
                    current,
                )
            self._check_base_version(operation, current)
            version = (current.get("version", 0) if current else 0) + 1
            content = operation.content.model_dump(mode="json", by_alias=True)
            record = {
                "syncId": str(operation.sync_id),
                "subjectId": requested_subject_id,
                "version": version,
                "deleted": False,
                "content": content,
            }
            self._check_document_size(record)
            tx.set(task_ref, record)
            result = _operation_result(operation, version, deleted=False)
        else:
            if current is None:
                self._check_base_version(operation, None)
                version = 1
                record = {
                    "syncId": str(operation.sync_id),
                    "subjectId": requested_subject_id,
                    "version": version,
                    "deleted": True,
                    "content": None,
                }
                tx.set(task_ref, record)
            elif current.get("deleted"):
                self._check_base_version(operation, current)
                version = current["version"]
            else:
                self._check_base_version(operation, current)
                version = current["version"] + 1
                record = {
                    "syncId": str(operation.sync_id),
                    "subjectId": requested_subject_id,
                    "version": version,
                    "deleted": True,
                    "content": None,
                }
                tx.set(task_ref, record)
            result = _operation_result(operation, version, deleted=True)

        tx.set(
            operation_ref,
            {"fingerprint": fingerprint, "receipt": result},
        )
        return PushResult.model_validate(result)

    def pull(self, uid: str) -> dict:
        user_ref = self._user_ref(uid)
        subjects_ref = user_ref.collection("subjects")
        tasks_ref = user_ref.collection("tasks")

        try:
            transaction = self._db.transaction(max_attempts=5)

            @firestore.transactional
            def pull_transaction(tx):
                subject_snapshots = list(tx.get(subjects_ref.order_by("__name__")))
                task_snapshots = list(tx.get(tasks_ref.order_by("__name__")))
                subject_records = [
                    snapshot.to_dict() for snapshot in subject_snapshots if snapshot.exists
                ]
                task_records = [
                    snapshot.to_dict() for snapshot in task_snapshots if snapshot.exists
                ]

                subject_records.sort(key=lambda record: record["syncId"])
                active_subjects = {
                    record["syncId"]: record
                    for record in subject_records
                    if not record.get("deleted", False)
                }

                visible_tasks = []
                for record in task_records:
                    if record.get("deleted", False):
                        visible_tasks.append(record)
                        continue
                    parent_id = record.get("subjectId")
                    if parent_id not in active_subjects:
                        # Subject deletion is terminal. Return a stable derived
                        # child tombstone so Room can cascade it without allowing
                        # a delayed task write to resurrect it.
                        visible_tasks.append({
                            "syncId": record["syncId"],
                            "subjectId": parent_id,
                            "version": record["version"] + 1,
                            "deleted": True,
                            "content": None,
                        })
                    else:
                        visible_tasks.append(record)

                visible_tasks.sort(key=lambda record: record["syncId"])
                result = {
                    "schemaVersion": 1,
                    "subjects": subject_records,
                    "tasks": visible_tasks,
                }
                if len(_json_bytes(result)) > MAX_SYNC_SNAPSHOT_BYTES:
                    raise SyncPayloadTooLarge(
                        "The complete account snapshot exceeds the 10 MiB response limit"
                    )
                return result

            return pull_transaction(transaction)
        except SyncPayloadTooLarge:
            raise
        except Exception as exc:
            logger.warning("Firestore sync read failed (%s)", type(exc).__name__)
            raise SyncStoreUnavailable("Firestore synchronization is unavailable") from exc
