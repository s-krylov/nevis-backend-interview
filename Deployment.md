# Deployment

## Prerequisites

- Docker with Docker Compose.
- JDK 21 to build the API image.
- OpenSSL to generate secrets.
- Network access to download Docker images and the DJL model on first startup.

## 1. Generate credentials

Run from the project root:

```bash
AUTHELIA_DB_PASSWORD="$(openssl rand -hex 32)"
./deploy/setup.sh demo authelia "$AUTHELIA_DB_PASSWORD"
unset AUTHELIA_DB_PASSWORD
```

Here, `demo` is the API username. The script generates its password and prints it **once at the end of the terminal output**:

```text
API username: demo
API password: <generated-password>
```

Save the password from this terminal output securely. It is not written to `.env.deploy` or `deploy/secrets`; `deploy/authelia/users_database.yml` contains only its Argon2id hash, so the original password cannot be recovered later. The script also creates `.env.deploy` and the required Authelia configuration and secrets. Existing files are not overwritten, so skip this step if credentials already exist.

## 2. Build and start

```bash
./gradlew jibDockerBuild

docker compose --env-file .env.deploy \
  -f docker-compose.deploy.yml up -d
```

Check the containers:

```bash
docker compose --env-file .env.deploy \
  -f docker-compose.deploy.yml ps
```

The first API startup may take longer while DJL downloads the model. By default, nginx listens on `127.0.0.1:8080`. To use another port, set `HTTP_PORT` in `.env.deploy` and restart the stack.

## 3. Use the API credentials

Pass the generated password when `curl` prompts for it:

```bash
curl --user demo 'http://127.0.0.1:8080/search?q=NevisWealth'
```

Expected result: `200 OK` with a JSON array. A request without valid credentials returns `401 Unauthorized`.

Swagger UI is available at `http://127.0.0.1:8080/swagger-ui.html` using the same credentials.

For remote access, configure the actual domain in `deploy/authelia/configuration.yml`, set `HTTP_BIND=0.0.0.0` in `.env.deploy`, and enable HTTPS on nginx or an external TLS terminator.
