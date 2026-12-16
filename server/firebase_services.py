"""Firebase Admin SDK setup for the FastAPI process.

Set GOOGLE_APPLICATION_CREDENTIALS to a service-account JSON path to enable
Firebase-backed authentication and the shared Admin SDK clients. Local AI guest
access is separately controlled by an explicit loopback-only setting.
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

logger = logging.getLogger("firebase_admin")


class FirebaseNotConfiguredError(RuntimeError):
    """Raised when Firebase credentials have not been configured."""


class FirebaseConfigurationError(RuntimeError):
    """Raised when Firebase credentials cannot be loaded safely."""


class FirebaseInitializationError(RuntimeError):
    """Raised when one or more Firebase Admin clients cannot be constructed."""


class FirebaseOperationError(RuntimeError):
    """Raised when a Firebase Admin service operation fails."""


class FirebaseAuthenticationError(RuntimeError):
    """Raised when a supplied Firebase ID token is invalid or expired."""


class FirebasePermissionError(RuntimeError):
    """Raised when Firebase identifies a disabled account."""


@dataclass(frozen=True)
class FirebaseServices:
    """Initialized Admin SDK handles for Firebase Authentication and Firestore."""

    app: App
    auth: firebase_auth.Client
    firestore: firestore.Client

    def verify_id_token(self, id_token: str) -> dict:
        """Verify a Firebase ID token and return its trusted claims."""
        try:
            return firebase_auth.verify_id_token(
                id_token,
                app=self.app,
                check_revoked=True,
            )
        except firebase_auth.UserDisabledError as exc:
            raise FirebasePermissionError("Firebase account is disabled") from exc
        except (
            firebase_auth.InvalidIdTokenError,
            firebase_auth.ExpiredIdTokenError,
            firebase_auth.RevokedIdTokenError,
            firebase_auth.UserNotFoundError,
        ) as exc:
            raise FirebaseAuthenticationError("Firebase ID token is invalid") from exc
        except Exception as exc:
            logger.warning("Firebase ID token verification failed (%s)", type(exc).__name__)
            raise FirebaseOperationError("Firebase ID token verification failed") from exc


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
            )
        except Exception as exc:
            logger.warning("Firebase Admin SDK initialization failed (%s)", type(exc).__name__)
            raise FirebaseInitializationError(
                "Firebase Admin SDK initialization failed"
            ) from exc

        _services = services
        return services
