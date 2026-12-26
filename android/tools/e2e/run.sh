#!/usr/bin/env bash
# Starts a real Hermes with a stand-in AI model on this computer and prints the settings the tests need. For CI.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
export HERMES_HOME=$(mktemp -d)
cat > "$HERMES_HOME/config.yaml" <<YAML
model: {default: stub, provider: custom, base_url: "http://127.0.0.1:9555/v1", api_key: local-test, context_length: 128000}
webapp: {enabled: true, host: 127.0.0.1, port: 9120, public_url: "http://hermes.test:9120"}
YAML
# An account that may use Hermes's connectors, behind which google.py pretends to be Gmail.
python3 - "$HERMES_HOME/auth.json" <<'P'
import base64, json, sys, time
part = lambda d: base64.urlsafe_b64encode(json.dumps(d).encode()).decode().rstrip("=")
token = ".".join([part({"alg": "none", "typ": "JWT"}), part({"sub": "tester", "org_id": "tests", "exp": int(time.time()) + 86400, "managed_tools": True, "paid_access": True}), "x"])
json.dump({"version": 1, "providers": {"nous": {"access_token": token, "refresh_token": "x", "expires_at": "2099-01-01T00:00:00Z", "portal_base_url": "http://127.0.0.1:9556"}}}, open(sys.argv[1], "w"))
P
export CONNECTOR_GATEWAY_URL=http://127.0.0.1:9556 TOOL_GATEWAY_URL=http://127.0.0.1:9556 OPENAI_AUDIO_GATEWAY_URL=http://127.0.0.1:9556 HERMES_PORTAL_BASE_URL=http://127.0.0.1:9556
grep -q hermes.test /etc/hosts || echo "127.0.0.1 hermes.test" | sudo tee -a /etc/hosts >/dev/null
pw=$(python3 -c "import secrets; print(secrets.token_urlsafe(16))")
printf %s "$pw" | hermes webapp password --username tester --password-stdin >/dev/null
cd "$HERMES_HOME"
nohup python3 "$here/model.py" >model.log 2>&1 &
nohup python3 "$here/google.py" "$HERMES_HOME" >google.log 2>&1 &
nohup hermes gateway run >gateway.log 2>&1 &
for _ in $(seq 60); do curl -sf http://hermes.test:9120/api/status >/dev/null && break; sleep 2; done
curl -s http://hermes.test:9120/api/status >/dev/null || { tail -30 gateway.log >&2; exit 1; }
echo "HERMES_E2E=http://hermes.test:9120"
echo "HERMES_E2E_LOGIN=$here/login.py"
echo "HERMES_E2E_HOME=$HERMES_HOME"
echo "HERMES_E2E_PW=$pw"
