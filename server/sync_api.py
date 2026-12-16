"""Authenticated FastAPI routes for personal Firestore synchronization."""

from __future__ import annotations

from typing import Callable

from fastapi import APIRouter, Depends, HTTPException, Request

from sync_models import PullResponse, PushRequest, PushResponse
from sync_service import (
    FirestoreSyncService,
    SyncConflictError,
    SyncPayloadTooLarge,
    SyncStoreUnavailable,
)


def create_sync_router(identity_dependency: Callable) -> APIRouter:
    router = APIRouter(prefix="/v1/sync", tags=["personal synchronization"])

    def service_for(request: Request) -> FirestoreSyncService:
        services = getattr(request.app.state, "firebase", None)
        if services is None or getattr(services, "firestore", None) is None:
            raise HTTPException(
                status_code=503,
                detail=(
                    "Firestore is unavailable. Configure Firebase Admin SDK credentials "
                    "or the local Firestore Emulator before using sync routes."
                ),
            )
        return FirestoreSyncService(services.firestore)

    @router.post("/push", response_model=PushResponse)
    def push(
        payload: PushRequest,
        request: Request,
        identity: dict = Depends(identity_dependency),
    ) -> PushResponse:
        service = service_for(request)
        results = []
        conflicts = []
        for operation in payload.operations:
            try:
                results.append(service.apply(identity["uid"], operation))
            except SyncConflictError as exc:
                conflicts.append(exc.detail())
            except SyncPayloadTooLarge as exc:
                raise HTTPException(status_code=413, detail=str(exc)) from exc
            except SyncStoreUnavailable as exc:
                raise HTTPException(status_code=503, detail=str(exc)) from exc

        if conflicts:
            raise HTTPException(
                status_code=409,
                detail={
                    "code": "sync_conflict",
                    "results": [result.model_dump(mode="json", by_alias=True) for result in results],
                    "conflicts": conflicts,
                },
            )
        return PushResponse(results=results)

    @router.get("/pull", response_model=PullResponse)
    def pull(
        request: Request,
        identity: dict = Depends(identity_dependency),
    ) -> PullResponse:
        service = service_for(request)
        try:
            return PullResponse.model_validate(service.pull(identity["uid"]))
        except SyncPayloadTooLarge as exc:
            raise HTTPException(status_code=413, detail=str(exc)) from exc
        except SyncStoreUnavailable as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc

    return router
