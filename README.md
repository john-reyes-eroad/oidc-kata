# OIDC Kata

This project runs Keycloak locally and includes a small Quarkus callback endpoint for OIDC authorization code flow.

## Prerequisites

- Java 17+
- Maven
- Docker (for Keycloak)

## Run Keycloak

```bash
./run.sh
```

Keycloak runs on `http://localhost:8080`.

## Run Quarkus callback endpoint

```bash
mvn quarkus:dev
```

Quarkus runs on `http://localhost:8081`.

Callback endpoint:

```bash
http://localhost:8081/oidc/callback
```

## Try authorization code flow

Open this URL in your browser:

```text
http://localhost:8080/realms/my/protocol/openid-connect/auth?client_id=backend-service&response_type=code&redirect_uri=http://localhost:8081/oidc/callback&scope=openid%20profile%20email&state=random123
```

After login, Keycloak redirects to your Quarkus callback endpoint with `code`, `state`, and `session_state` query params.

Exchange `code` for tokens:

```bash
CODE="PASTE_CODE_HERE"

curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=authorization_code" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" \
  -d "code=$CODE" \
  -d "redirect_uri=http://localhost:8081/oidc/callback" \
  | json_pp
```

## Run tests

```bash
mvn test
```