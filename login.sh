curl -X POST http://localhost:8080/realms/my/protocol/openid-connect/token \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "username=alice" \
  -d "password=alice" \
  -d "grant_type=password" \
  -d "scope=openid profile email" \
  -d "client_id=backend-service" \
  -d "client_secret=secret" \
  | json_pp