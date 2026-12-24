# Oyla Docker deployment

`docker-compose.yml` remains the local development stack. Production uses `docker-compose.prod.yml`: PostgreSQL, Ktor and web are private services and Caddy is the only public service on 80/443.

```powershell
docker compose -f deploy/docker-compose.yml --env-file deploy/.env up -d --build
docker compose -f deploy/docker-compose.yml --env-file deploy/.env logs -f oyla-server
docker compose -f deploy/docker-compose.yml --env-file deploy/.env down
```

The local health endpoint is `http://localhost:8083/health`. Production additionally mounts the persistent `oyla-media-data` Docker volume at `/data/media`; never place uploaded media in the Git worktree.

For production, copy `.env.prod.example` to `.env.prod`, fill every placeholder, and follow [the production runbook](../docs/production-deployment.md). Never commit `.env.prod`; keep `OYLA_COOKIE_SECURE=true` and `ALLOW_PUBLIC_REGISTRATION=false`.

## Android app releases

Tablets look for updates at `https://<domain>/download/oyla.json`; `https://<domain>/download` always gives the latest APK. Caddy serves both from `/srv/apps/oyla/releases` on the host (`OYLA_RELEASES_DIR`), outside the Git checkout. Raise `versionCode` and `versionName`, build on the computer that holds the release key, then publish:

```bash
./gradlew :app:assembleRelease
deploy/scripts/publish-app.sh user@host
```
