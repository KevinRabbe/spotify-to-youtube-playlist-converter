import io
import socket
import unittest
from contextlib import redirect_stdout
from unittest import mock

import config
import run_server


class RunServerTests(unittest.TestCase):
    def test_reports_an_already_running_server_instead_of_starting_a_second_one(self):
        with socket.socket() as listener:
            listener.bind(("127.0.0.1", 0))
            listener.listen()
            output = io.StringIO()
            with mock.patch.multiple(config, APP_BIND_HOST="127.0.0.1", APP_PORT=listener.getsockname()[1]), \
                    mock.patch("uvicorn.run") as run, redirect_stdout(output):
                self.assertEqual(run_server.main(), 1)
        run.assert_not_called()
        self.assertIn("already using", output.getvalue())

    def test_starts_the_app_on_the_configured_address(self):
        with mock.patch.multiple(config, APP_BIND_HOST="127.0.0.1", APP_PORT=8123), \
                mock.patch.object(run_server, "port_in_use", return_value=False), \
                mock.patch("uvicorn.run") as run, redirect_stdout(io.StringIO()):
            self.assertEqual(run_server.main(), 0)
        run.assert_called_once_with("main:app", host="127.0.0.1", port=8123)


if __name__ == "__main__":
    unittest.main()
