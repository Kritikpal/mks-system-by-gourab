# Deployment

Every push to `main` builds both Docker images, then the server pulls the code and restarts the app.

```
push to main → GitHub Actions: build backend + frontend images
             → SSH to server → git pull --ff-only origin main
             → docker compose up -d --build
```

Files:
- `backend/Dockerfile`, `frontend/Dockerfile` – the two images.
- `docker-compose.yml` – PostgreSQL, API (port 9090) and web app (port 3000).
- `.env.example` – every value the server needs. The real `.env` lives only on the server.
- `.github/workflows/deploy.yml` – the pipeline.

## 1. One-time server setup

Install Docker with the Compose plugin and git. Then:

```bash
git clone https://github.com/Kritikpal/mks-system-by-gourab.git /opt/mks
cd /opt/mks
git checkout main
cp .env.example .env
nano .env          # fill in every value; see below
docker compose up -d --build
```

The deploy user runs Docker with `sudo -n` (no password prompt). Allow only Docker for that user:

```bash
sudo visudo -f /etc/sudoers.d/mks-deploy
```

Add this line, replacing `deploy` with your SSH user (check the path with `which docker`):

```
deploy ALL=(root) NOPASSWD: /usr/bin/docker
```
If the repository is private, give the server a read-only deploy key for GitHub.

Values to set in `.env`:
- `DB_PASSWORD`, `JWT_SECRET` (32+ random characters), `ADMIN_EMAIL`, `ADMIN_PASSWORD`.
- `NEXT_PUBLIC_API_URL` – the address **browsers** use to reach the API, e.g. `http://your-server:9090`. It is built into the web app, so changing it means rebuilding (the next deploy does that).
- `CORS_ORIGINS` – the web app address, e.g. `http://your-server:3000`.
- Mail and `ANTHROPIC_API_KEY` are optional; leave them empty to turn those features off.

## 2. GitHub secrets

In the repository: **Settings → Secrets and variables → Actions**. Create a `production` environment too (**Settings → Environments**) if you want approvals.

| Secret | Value |
|---|---|
| `DEPLOY_HOST` | server address |
| `DEPLOY_USER` | SSH user on the server |
| `DEPLOY_SSH_KEY` | private key whose public half is in that user's `~/.ssh/authorized_keys` |
| `DEPLOY_PATH` | where the repo is cloned, e.g. `/opt/mks` |
| `DEPLOY_PORT` | optional, defaults to 22 |
| `NEXT_PUBLIC_API_URL` | optional, only used by the CI build check |

## 3. Check a deploy

Push to `main` (or run the workflow from the Actions tab with **Run workflow**). On the server:

```bash
cd /opt/mks
docker compose ps          # all services should be Up; db should be healthy
docker compose logs -f backend
```

## Notes and things to fix

- **Secrets in the repository.** `backend/src/main/resources/application.properties` contains real-looking defaults for the mail password, the Groq API key and the JWT secret. They are in git history, so **rotate them** and remove the defaults from that file. The compose file already overrides all three with values from `.env`.
- **Database data** lives in the `mks_pgdata` Docker volume. `docker compose down -v` deletes it; plain `docker compose down` does not. Back it up with `docker compose exec db pg_dump -U postgres dam > backup.sql`.
- **HTTPS.** The app is served on plain HTTP ports. For a public domain, put a reverse proxy with TLS (Caddy or nginx) in front of ports 3000 and 9090, then set `NEXT_PUBLIC_API_URL` and `CORS_ORIGINS` to the `https://` addresses.
- **Migrations** run automatically when the backend starts (Flyway).
- The pipeline deploys from `main`. To deploy from another branch, change `branches:` in `.github/workflows/deploy.yml`.
