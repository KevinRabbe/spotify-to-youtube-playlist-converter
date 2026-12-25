# Remote access on Windows

## Selected first deployment

Use Tailscale on the Windows server and client devices, then publish the app with **Tailscale Serve**. Serve exposes the local web service only to devices allowed by the tailnet policy and provides an HTTPS URL. Keep FastAPI bound to `127.0.0.1`; do not use Tailscale Funnel, router port forwarding, or a public reverse proxy for this app.

Tailscale is the practical initial VPN choice because it avoids a self-managed VPN endpoint and router port-forwarding. It does use Tailscale's hosted coordination service, so this is not a fully self-hosted networking control plane. The music database, audio and app remain on the Windows PC. If eliminating that external coordination dependency becomes a requirement, evaluate self-managed WireGuard separately.

## Windows server setup

1. Install Tailscale on Windows and sign in to the private tailnet. Install the Tailscale client on each authorized device. Use the vendor's [Windows installation guide](https://tailscale.com/docs/install/windows).
2. In the Tailscale admin console, enable MagicDNS and HTTPS certificates. Tailscale documents that certificate hostnames are published in Certificate Transparency logs; choose a non-identifying machine name first.
3. Configure the app's ignored `.env` file:

   ```dotenv
   MODE=remote
   APP_BIND_HOST=127.0.0.1
   APP_PORT=8000
   TRUST_PROXY_HEADERS=1
   ENFORCE_HTTPS_IN_REMOTE=1
   SESSION_SECRET=<long-random-secret>
   ```

   Generate a secret with `.venv\Scripts\python.exe -c "import secrets; print(secrets.token_urlsafe(48))"`. Keep the `.env` file private. The app rejects remote mode if FastAPI is configured to bind beyond loopback or if HTTPS enforcement is disabled.
4. Start the server with `start_music_library.cmd`. Complete the one-time administrator setup at `http://127.0.0.1:8000` on the server PC. To start it at every Windows sign-in, run `autostart.cmd` once; run it again to turn that off. After moving or renaming the project folder, run it twice so the shortcut points to the new place.
5. In PowerShell, configure Tailscale Serve as a background service:

   ```powershell
   tailscale serve --bg 8000
   tailscale serve status
   ```

   Open the `https://<server>.<tailnet>.ts.net` URL reported by Serve. Serve proxies to the loopback FastAPI listener and continues after reboots. Its URL is tailnet-only; keep Funnel disabled. See the [Serve guide](https://tailscale.com/docs/features/tailscale-serve) and [CLI reference](https://tailscale.com/docs/reference/tailscale-cli/serve).
6. Restrict tailnet grants to the user's approved devices. Tailnet access does not replace the app's individual username and password. Add a separate app account for each person and revoke devices or sessions that should lose access.
7. Test from a device outside the home LAN with Tailscale connected. Verify login, library visibility, a seek/range request, and simultaneous playback. Confirm that `http://127.0.0.1:8000` is unavailable from another device and that the HTTPS Serve URL fails when the client is disconnected from the tailnet.

## Security behavior

- FastAPI remains on loopback and the launcher does not use Uvicorn reload mode.
- Remote mode requires HTTPS at the proxy and secure session cookies. The app trusts the forwarded HTTPS scheme only because the backend is loopback-only.
- Authentication and library-level permissions still apply to library data, audio, artwork and downloads.
- Audio supports HTTP byte ranges for seeking and resumed browser requests.
- The browser retries transient network errors up to three times and seeks back to the interrupted playback position.
- Future clients can inspect `/api/contract-version` and `/api/system/info` for the API version and supported capabilities; both endpoints still require a signed-in app account.
- Never expose the listener through a router, public proxy or Tailscale Funnel.

## Operational limits

Remote playback requires the Windows PC, app server and Tailscale to stay online. Tailscale Serve provides the private network HTTPS endpoint, but setup depends on a Tailscale account and its control plane. The tailnet HTTPS certificate process also publishes the device's chosen hostname in a public transparency log; do not use a personally identifying hostname.
