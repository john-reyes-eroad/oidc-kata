# OIDC Kata — Step-by-Step Tutorial

This tutorial walks you through **OpenID Connect (OIDC)** hands-on, using **Keycloak** as the Identity Provider (IdP) and plain `curl` commands so you can see exactly what's happening at the protocol level.

---

## 🗺️ The Big Picture

```
Your App (Client)  ──────────►  Keycloak (Identity Provider / Authorization Server)
                   ◄──────────
                   tokens (JWT)

Your App  ──► Resource Server  (validates JWT without calling Keycloak again)
```

**Key concepts:**

| Term | Meaning |
|------|---------|
| **Realm** | A tenant / namespace in Keycloak (here: `my`) |
| **Client** | An app registered in Keycloak (here: `backend-service`) |
| **User** | A human or machine that authenticates (here: `alice`) |
| **Access Token** | A short-lived JWT proving who you are and what you can do |
| **Refresh Token** | A long-lived token used to get new access tokens |
| **ID Token** | A JWT containing identity claims about the user |
| **Grant Type** | The "flow" used to get tokens (password, authorization_code, client_credentials…) |

---

## Step 0 — Start Keycloak

```bash
cd /path/to/oidc-kata
./run.sh        # runs: docker compose up
```

Wait until you see `Keycloak X.X.X on JVM (powered by Quarkus …) started`.  
Keycloak is now running on **http://localhost:8080** with the `my` realm pre-loaded.

> **Admin console:** http://localhost:8080  
> Username: `admin` / Password: `admin`

Open the admin console and explore:
- **Realm Settings** → see the `my` realm  
- **Clients** → see `backend-service`  
- **Users** → see `alice` (role: `user`)  
- **Realm Roles** → `user`, `admin`

---

## Step 1 — Discovery Endpoint (OIDC's "phone book")

Every OIDC provider publishes a **well-known discovery document**. It tells clients where all the endpoints are.

```bash
curl -s http://localhost:8080/realms/my/.well-known/openid-configuration | json_pp
```

Key fields to notice:

| Field | What it means |
|-------|--------------|
| `issuer` | The authoritative name of this IdP |
| `authorization_endpoint` | Where to send users to log in (browser-based flows) |
| `token_endpoint` | Where to exchange credentials/codes for tokens |
| `jwks_uri` | Public keys used to verify JWTs |
| `userinfo_endpoint` | Where to fetch user profile info with an access token |
| `introspection_endpoint` | Where a resource server can validate a token |

> **Key insight:** Your app only needs to know the `issuer` URL. Everything else is discovered automatically.

---

## Step 2 — Get Your First Token (Resource Owner Password Credentials)

This is the simplest flow — you send the username/password directly to Keycloak.

```bash
bash login.sh
```

Or manually:

```bash
curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=alice" \
  -d "password=alice" \
  -d "grant_type=password" \
  -d "scope=openid profile email" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" \
  | json_pp
```

You get back something like:

```json
{
  "access_token": "eyJhbGciOiJSUzI1NiIs...",
  "expires_in": 300,
  "refresh_expires_in": 1800,
  "refresh_token": "eyJhbGciOiJIUzUxMiIs...",
  "token_type": "Bearer",
  "id_token": "eyJhbGciOiJSUzI1NiIs...",
  "session_state": "...",
  "scope": "openid profile email"
}
```

> **⚠️ Note:** The Resource Owner Password flow is discouraged in production because your app sees the raw password. Use Authorization Code flow for real apps (Step 6).

Save the access token for the next steps:

```bash
TOKEN=$(curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=alice" \
  -d "password=alice" \
  -d "grant_type=password" \
  -d "scope=openid profile email" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" \
  | python3 -c "import sys,json; print(json.load(sys.stdin)['access_token'])")

echo $TOKEN
```

---

## Step 3 — Decode the JWT (Without Verifying)

A JWT has 3 base64url-encoded parts separated by dots: `header.payload.signature`

Decode the **header**:

```bash
echo $TOKEN | cut -d. -f1 | base64 -d 2>/dev/null | python3 -m json.tool
```

You'll see:
```json
{
    "alg": "RS256",
    "typ": "JWT",
    "kid": "some-key-id"
}
```

Decode the **payload** (the claims):

```bash
# Add padding and decode
echo $TOKEN | cut -d. -f2 | awk '{n=length($0)%4; if(n==2) print $0"=="; else if(n==3) print $0"="; else print $0}' | base64 -d 2>/dev/null | python3 -m json.tool
```

Key claims to notice:

| Claim | Meaning |
|-------|---------|
| `iss` | Issuer — which Keycloak realm issued this token |
| `sub` | Subject — unique user ID (UUID) |
| `exp` | Expiry timestamp (Unix epoch) |
| `iat` | Issued-at timestamp |
| `azp` | Authorized party — the client that requested the token |
| `realm_access.roles` | Roles granted in this realm (e.g., `user`) |
| `preferred_username` | Human-readable username (`alice`) |
| `email` | User's email |
| `session_state` | The Keycloak session this token belongs to |

> **Key insight:** The access token is **self-contained** — a resource server can validate it using Keycloak's public key, with **zero calls back to Keycloak**.

---

## Step 4 — Get the Public Keys (JWKS)

The `signature` part of a JWT is created with Keycloak's **private key**. Anyone can verify it using the matching **public key**.

```bash
curl -s http://localhost:8080/realms/my/protocol/openid-connect/certs | json_pp
```

This returns a **JSON Web Key Set (JWKS)**. The `kid` in the JWT header matches a key here. In production, libraries (like `jose`, `python-jose`, Quarkus OIDC) do this verification automatically.

---

## Step 5 — Call the UserInfo Endpoint

```bash
curl -s http://localhost:8080/realms/my/protocol/openid-connect/userinfo \
  -H "Authorization: Bearer $TOKEN" | json_pp
```

This returns the user's profile info. Notice it's the same data as in the token payload, but fetched live from Keycloak. This endpoint is useful when you need **up-to-date** user info (the token might be old).

---

## Step 6 — Token Introspection (How a Resource Server Validates Tokens)

A resource server (your API) can ask Keycloak "is this token still valid?":

```bash
curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token/introspect \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -u "backend-service:secret" \
  -d "token=$TOKEN" | json_pp
```

Look for `"active": true` — if the token has expired or been revoked, you'll get `"active": false`.

> **Key insight:** Modern resource servers prefer **local JWT verification** (Step 3+4) over introspection because it's faster (no network call). Introspection is useful when you need real-time revocation checking.

---

## Step 7 — Use the Refresh Token

Access tokens are short-lived (5 min by default). Use the **refresh token** to get a new access token without re-entering credentials:

```bash
# First, capture the full token response
RESPONSE=$(curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=alice" \
  -d "password=alice" \
  -d "grant_type=password" \
  -d "scope=openid profile email" \
  -d "client_id=backend-service" \
  -d "client_secret=secret")

REFRESH_TOKEN=$(echo $RESPONSE | python3 -c "import sys,json; print(json.load(sys.stdin)['refresh_token'])")

# Now use the refresh token to get a NEW access token
curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=refresh_token" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" \
  -d "refresh_token=$REFRESH_TOKEN" | json_pp
```

---

## Step 8 — Add a New User (Admin API)

Keycloak has a REST Admin API. First get an admin token:

```bash
ADMIN_TOKEN=$(curl -s -X POST http://localhost:8080/realms/master/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=admin" \
  -d "password=admin" \
  -d "grant_type=password" \
  -d "client_id=admin-cli" \
  | python3 -c "import sys,json; print(json.load(sys.stdin)['access_token'])")
```

Create user `bob`:

```bash
curl -s -X POST http://localhost:8080/admin/realms/my/users \
  -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "username": "bob",
    "email": "bob@example.com",
    "firstName": "Bob",
    "lastName": "Builder",
    "enabled": true,
    "credentials": [{"type": "password", "value": "bob", "temporary": false}],
    "realmRoles": ["user"]
  }'
```

Now log in as bob:

```bash
curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=bob" \
  -d "password=bob" \
  -d "grant_type=password" \
  -d "scope=openid profile email" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" | json_pp
```

---

## Step 9 — Authorization Code Flow (The "Real" Web Flow)

This is the flow used by real web applications. The user's credentials **never touch your app** — they go directly to Keycloak.

Start the Quarkus callback app first:

```bash
mvn quarkus:dev
```

**Step 9a — Open the authorization URL in your browser:**

```
http://localhost:8080/realms/my/protocol/openid-connect/auth?
  client_id=backend-service&
  response_type=code&
  redirect_uri=http://localhost:8081/oidc/callback&
  scope=openid profile email&
  state=random123
```

Paste this into your browser (as one URL, removing line breaks):

```
http://localhost:8080/realms/my/protocol/openid-connect/auth?client_id=backend-service&response_type=code&redirect_uri=http://localhost:8081/oidc/callback&scope=openid%20profile%20email&state=random123
```

Log in as `alice / alice`. You'll be redirected to your local callback endpoint with a `code` parameter:

```
http://localhost:8081/oidc/callback?code=XXXXXX&state=random123&session_state=...
```

**Step 9b — Exchange the code for tokens:**

```bash
# Replace XXXXXX with the actual code from the URL
CODE="XXXXXX"

curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=authorization_code" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" \
  -d "code=$CODE" \
  -d "redirect_uri=http://localhost:8081/oidc/callback" | json_pp
```

> **Key insight:** The `code` is single-use and very short-lived (~1 min). This two-step exchange keeps tokens out of browser history/logs.

---

## Step 10 — Client Credentials Flow (Machine-to-Machine)

When there's no human user — just a service calling another service:

```bash
curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "grant_type=client_credentials" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" | json_pp
```

Note: there is no `sub` user claim here — the token represents the **service itself**, not a user.

---

## Step 11 — Logout (Revoke the Session)

```bash
# Get a full token response first
RESPONSE=$(curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=alice" \
  -d "password=alice" \
  -d "grant_type=password" \
  -d "scope=openid profile email" \
  -d "client_id=backend-service" \
  -d "client_secret=secret")

REFRESH_TOKEN=$(echo $RESPONSE | python3 -c "import sys,json; print(json.load(sys.stdin)['refresh_token'])")

# Logout (revoke the session using the refresh token)
curl -s -X POST http://localhost:8080/realms/my/protocol/openid-connect/logout \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" \
  -d "refresh_token=$REFRESH_TOKEN"
```

After logout, the refresh token is revoked. Try using it again — you'll get an error.

---

## Step 12 — Why Refresh Tokens Exist (And What If One Is Stolen?)

If you are thinking "why not just request a new access token every time?" you are asking the right question.

In this kata, you use the `password` grant in [Step 2](#step-2--get-your-first-token-resource-owner-password-credentials), so it looks easy to recreate tokens by resending username/password. In real apps, that is usually not acceptable.

| Topic | This kata (`password`) | Production (`authorization_code` + PKCE) |
|------|-------------------------|-------------------------------------------|
| Who sees user password? | Client app | Identity provider (Keycloak) only |
| Can app silently get new access token? | Yes (re-post credentials) | Yes (use refresh token), no password reuse |
| User experience | Simple demo, not ideal security | Secure + smooth session continuity |
| Recommended for production? | No | Yes |

### If a refresh token is stolen

A stolen refresh token can be exchanged for new access tokens until it expires or is revoked. Treat it like a high-value secret.

### Production mitigations

1. Use `authorization_code` + PKCE (see [Step 9](#step-9--authorization-code-flow-the-real-web-flow)).
2. Enable refresh token rotation (one-time refresh tokens) and reuse detection.
3. Keep refresh token lifetimes bounded (idle + max session timeouts).
4. Store refresh tokens securely (HTTP-only secure cookies on web, OS keychain on mobile).
5. Revoke on logout and risk events (see [Step 11](#step-11--logout-revoke-the-session)).
6. Keep access tokens short-lived and scopes minimal.

---

## 🧠 Summary — OIDC Grant Types Cheatsheet

| Grant Type | Who uses it | When |
|------------|------------|------|
| `authorization_code` | Web apps, mobile apps | User-facing login (most secure) |
| `password` | Legacy / trusted apps only | Direct credential exchange (avoid!) |
| `client_credentials` | Backend services | M2M, no human user |
| `refresh_token` | Any client | Renew an expired access token |

## 🔑 Token Types Cheatsheet

| Token | Format | Validated by | Lifetime |
|-------|--------|-------------|---------|
| **Access Token** | JWT | Resource Server (local verify) | Short (5 min) |
| **Refresh Token** | Opaque or JWT | Keycloak only | Long (30 min) |
| **ID Token** | JWT | Client app | Short (5 min) |

---

## 🧩 What to Explore Next

1. **Add a Quarkus REST API** that validates JWTs using `quarkus-oidc` extension
2. **Role-based access control** — protect endpoints by role (`@RolesAllowed("admin")`)
3. **PKCE** (Proof Key for Code Exchange) — security enhancement for public clients
4. **Token exchange** — swap one token for another (impersonation, delegation)
5. **Keycloak Events** — audit log of all login/logout events in the admin console

