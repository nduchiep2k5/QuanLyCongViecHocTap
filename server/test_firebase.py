import os
import tempfile
import unittest
from unittest.mock import Mock, patch, sentinel

import firebase_services
import main


class FirebaseServiceTests(unittest.TestCase):
    def setUp(self):
        self.previous_services = firebase_services._services
        firebase_services._services = None

    def tearDown(self):
        firebase_services._services = self.previous_services

    def test_missing_credentials_disables_firebase_configuration(self):
        with patch.dict(os.environ, {}, clear=True):
            with self.assertRaises(firebase_services.FirebaseNotConfiguredError):
                firebase_services.initialize_firebase()

    def test_missing_credential_file_is_a_sanitized_configuration_error(self):
        with patch.dict(
            os.environ,
            {"GOOGLE_APPLICATION_CREDENTIALS": "/missing/firebase-admin-key.json"},
            clear=True,
        ):
            with self.assertRaises(firebase_services.FirebaseConfigurationError) as caught:
                firebase_services.initialize_firebase()
        self.assertNotIn("/missing", str(caught.exception))

    def test_admin_app_and_three_clients_are_created_only_once(self):
        with tempfile.NamedTemporaryFile() as credential_file:
            with patch.dict(
                os.environ,
                {"GOOGLE_APPLICATION_CREDENTIALS": credential_file.name},
                clear=True,
            ), patch.object(
                firebase_services.credentials, "Certificate", return_value=sentinel.credential
            ) as certificate, patch.object(
                firebase_services.firebase_admin, "get_app", side_effect=ValueError("missing")
            ), patch.object(
                firebase_services.firebase_admin,
                "initialize_app",
                return_value=sentinel.app,
            ) as initialize_app, patch.object(
                firebase_services.firebase_auth, "Client", return_value=sentinel.auth
            ) as auth_client, patch.object(
                firebase_services.firestore, "client", return_value=sentinel.firestore
            ) as firestore_client:
                services = firebase_services.initialize_firebase()
                same_services = firebase_services.initialize_firebase()

        self.assertIs(services, same_services)
        self.assertIs(services.app, sentinel.app)
        self.assertIs(services.auth, sentinel.auth)
        self.assertIs(services.firestore, sentinel.firestore)
        self.assertIsInstance(services.messaging, firebase_services.FirebaseMessagingClient)
        certificate.assert_called_once_with(credential_file.name)
        initialize_app.assert_called_once_with(sentinel.credential)
        auth_client.assert_called_once_with(sentinel.app)
        firestore_client.assert_called_once_with(app=sentinel.app)

    def test_messaging_client_binds_the_initialized_app_and_sanitizes_errors(self):
        client = firebase_services.FirebaseMessagingClient(sentinel.app)
        send = Mock(return_value="message-id")
        with patch.object(firebase_services.firebase_messaging, "send", send):
            self.assertEqual("message-id", client.send(sentinel.message))
        send.assert_called_once_with(sentinel.message, app=sentinel.app, dry_run=False)

        with patch.object(
            firebase_services.firebase_messaging, "send", side_effect=RuntimeError("details")
        ):
            with self.assertRaises(firebase_services.FirebaseOperationError) as caught:
                client.send(sentinel.message)
        self.assertNotIn("details", str(caught.exception))

    def test_client_setup_errors_are_reported_without_leaking_provider_details(self):
        with tempfile.NamedTemporaryFile() as credential_file:
            with patch.dict(
                os.environ,
                {"GOOGLE_APPLICATION_CREDENTIALS": credential_file.name},
                clear=True,
            ), patch.object(
                firebase_services.credentials, "Certificate", return_value=sentinel.credential
            ), patch.object(
                firebase_services.firebase_admin, "get_app", side_effect=ValueError("missing")
            ), patch.object(
                firebase_services.firebase_admin,
                "initialize_app",
                return_value=sentinel.app,
            ), patch.object(
                firebase_services.firebase_auth,
                "Client",
                side_effect=RuntimeError("provider response detail"),
            ):
                with self.assertRaises(firebase_services.FirebaseInitializationError) as caught:
                    firebase_services.initialize_firebase()
        self.assertNotIn("provider response detail", str(caught.exception))


class FirebaseLifespanTests(unittest.IsolatedAsyncioTestCase):
    async def test_missing_firebase_configuration_does_not_block_app_startup(self):
        with patch.object(
            main, "initialize_firebase", side_effect=firebase_services.FirebaseNotConfiguredError()
        ):
            async with main.lifespan(main.app):
                self.assertIsNone(main.app.state.firebase)


if __name__ == "__main__":
    unittest.main()
