"""Firebase Admin SDK setup for the FastAPI process.

Firebase is optional for the existing AI endpoints. Set
GOOGLE_APPLICATION_CREDENTIALS to a service-account JSON path to enable it.
"""

from __future__ import annotations

import logging
import os
from dataclasses import dataclass
from pathlib import Path
from threading import Lock

import firebase_admin
from firebase_admin import App
from firebase_admin import auth as firebase_auth
from firebase_admin import credentials, firestore
from firebase_admin import messaging as firebase_messaging

logger = logging.getLogger("firebase_admin")


class FirebaseNotConfiguredError(RuntimeError):
    """Raised when Firebase credentials have not been configured."""


class FirebaseConfigurationError(RuntimeError):
    """Raised when Firebase credentials cannot be loaded safely."""


class FirebaseInitializationError(RuntimeError):
    """Raised when one or more Firebase Admin clients cannot be constructed."""


class FirebaseOperationError(RuntimeError):
    """Raised when a Firebase Admin service operation fails."""


class FirebaseMessagingClient:
    """FCM sender bound to the initialized Firebase app."""

    def __init__(self, app: App) -> None:
        self._app = app

    def send(self, message: firebase_messaging.Message, *, dry_run: bool = False) -> str:
        try:
            return firebase_messaging.send(message, app=self._app, dry_run=dry_run)
        except Exception as exc:
            logger.warning("Firebase Cloud Messaging request failed (%s)", type(exc).__name__)
            raise FirebaseOperationError("Firebase Cloud Messaging request failed") from exc


@dataclass(frozen=True)
class FirebaseServices:
    """Initialized Admin SDK handles for Auth, Firestore, and FCM."""

    app: App
    auth: firebase_auth.Client
    firestore: firestore.Client
    messaging: FirebaseMessagingClient


_services: FirebaseServices | None = None
_initialization_lock = Lock()


def _load_credentials() -> credentials.Certificate:
    configured_path = os.getenv("GOOGLE_APPLICATION_CREDENTIALS", "").strip()
    if not configured_path:
        raise FirebaseNotConfiguredError(
            "Set GOOGLE_APPLICATION_CREDENTIALS to enable Firebase Admin SDK"
        )

    expanded_path = Path(os.path.expandvars(os.path.expanduser(configured_path)))
    if not expanded_path.is_file():
        raise FirebaseConfigurationError(
            "GOOGLE_APPLICATION_CREDENTIALS does not point to a readable file"
        )
    try:
        return credentials.Certificate(str(expanded_path))
    except Exception as exc:
        # Do not include the credential path or parser details in logs/errors.
        raise FirebaseConfigurationError(
            "Firebase service-account credentials could not be loaded"
        ) from exc


def initialize_firebase() -> FirebaseServices:
    """Initialize Firebase once and return the shared Admin SDK clients."""
    global _services

    if _services is not None:
        return _services

    with _initialization_lock:
        if _services is not None:
            return _services

        credential = _load_credentials()
        try:
            try:
                app = firebase_admin.get_app()
            except ValueError:
                app = firebase_admin.initialize_app(credential)

            services = FirebaseServices(
                app=app,
                auth=firebase_auth.Client(app),
                firestore=firestore.client(app=app),
                messaging=FirebaseMessagingClient(app),
            )
        except Exception as exc:
            logger.warning("Firebase Admin SDK initialization failed (%s)", type(exc).__name__)
            raise FirebaseInitializationError(
                "Firebase Admin SDK initialization failed"
            ) from exc

        _services = services
        return services
