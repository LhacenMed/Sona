#!/usr/bin/env bash
# Tells every Sona following a channel that a new version is out, through Firebase Cloud Messaging. The push
# carries nothing but its kind: each app then checks GitHub itself, as its scheduled check does - see UpdatePush.
#
#   FIREBASE_SERVICE_ACCOUNT=<the service account's JSON, or a path to it> scripts/push-update.sh stable|artifact
#
# The release pipelines run it once a release is published; run by hand, it is the way to test push. Needs curl,
# jq and openssl.
set -euo pipefail

channel="${1:-}"
case "$channel" in
  stable | artifact) ;;
  *) echo "usage: FIREBASE_SERVICE_ACCOUNT=<json or path> $0 stable|artifact" >&2; exit 2 ;;
esac
account="${FIREBASE_SERVICE_ACCOUNT:?FIREBASE_SERVICE_ACCOUNT is not set}"
[ -f "$account" ] && account="$(cat "$account")"

email="$(jq -r .client_email <<<"$account")"
project="$(jq -r .project_id <<<"$account")"

# A token for FCM, from a JWT the service account signs: what Google's client libraries do.
base64url() { openssl base64 -A | tr '+/' '-_' | tr -d '='; }
now="$(date +%s)"
header="$(printf '{"alg":"RS256","typ":"JWT"}' | base64url)"
claims="$(jq -nc --arg iss "$email" --argjson iat "$now" \
  '{iss: $iss, scope: "https://www.googleapis.com/auth/firebase.messaging", aud: "https://oauth2.googleapis.com/token", iat: $iat, exp: ($iat + 600)}' |
  base64url)"
signature="$(printf '%s.%s' "$header" "$claims" |
  openssl dgst -sha256 -sign <(jq -r .private_key <<<"$account") | base64url)"
token="$(curl -fsS https://oauth2.googleapis.com/token \
  --data-urlencode grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer \
  --data-urlencode "assertion=${header}.${claims}.${signature}" | jq -r .access_token)"

# High priority, so a sleeping phone wakes for it; kept a day for one that is off.
message="$(jq -nc --arg topic "updates-${channel}" \
  '{message: {topic: $topic, data: {kind: "update"}, android: {priority: "high", ttl: "86400s"}}}')"
curl -fsS "https://fcm.googleapis.com/v1/projects/${project}/messages:send" \
  -H "Authorization: Bearer ${token}" -H "Content-Type: application/json" -d "$message"
echo
echo "Pushed to updates-${channel}."
