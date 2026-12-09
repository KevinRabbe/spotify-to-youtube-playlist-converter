from fastapi.testclient import TestClient

import main


class AuthenticatedTestClient(TestClient):
    """Test client that completes first-run setup before protected requests."""

    def request(self, method, url, **kwargs):
        path = str(url).split("?", 1)[0]
        if path not in {"/api/health", "/auth/setup", "/auth/login"} and not self.cookies.get("session"):
            scheme = "https" if main.config.MODE == "remote" else "http"
            old_base_url = self.base_url
            self.base_url = f"{scheme}://testserver"
            try:
                setup = super().request(
                    "POST",
                    "/auth/setup",
                    json={"username": "owner", "password": "test-password-123", "confirm_password": "test-password-123"},
                    follow_redirects=False,
                )
            finally:
                self.base_url = old_base_url
            if setup.status_code not in (200, 303, 409):
                raise AssertionError(f"Test account setup failed: {setup.status_code} {setup.text}")
        return super().request(method, url, **kwargs)
