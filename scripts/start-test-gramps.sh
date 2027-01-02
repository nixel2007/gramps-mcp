#!/bin/bash
# Starts a throwaway Gramps Web with the example tree at http://localhost:5555
# and the account that the tests use. The argument is a version, latest by default
set -euo pipefail

image=ghcr.io/gramps-project/grampsweb:${1:-latest}
url=http://localhost:5555/api

docker rm --force gramps-test > /dev/null 2>&1 || true
docker run --detach --name gramps-test --publish 127.0.0.1:5555:5000 \
  --env GRAMPSWEB_TREE=Test --env GRAMPSWEB_RATELIMIT_ENABLED=false \
  --env GRAMPSWEB_SECRET_KEY=only-for-local-tests-0123456789abcdef \
  "$image" > /dev/null

for _ in $(seq 60); do
  [ "$(curl --silent --output /dev/null --write-out '%{http_code}' "$url/metadata/")" = 401 ] && break
  sleep 2
done

docker exec gramps-test python3 -m gramps_webapi --config /app/config/config.cfg \
  user add tester tester-password --role 4

token=$(curl --silent --fail --header 'Content-Type: application/json' \
  --data '{"username": "tester", "password": "tester-password"}' "$url/token/" | jq --raw-output .access_token)
docker exec gramps-test cat /venv/share/doc/gramps/example/gramps/example.gramps \
  | curl --silent --fail --header "Authorization: Bearer $token" --data-binary @- \
    "$url/importers/gramps/file" > /dev/null

people=$(curl --silent --fail --header "Authorization: Bearer $token" "$url/metadata/" \
  | jq .object_counts.people)
echo "Gramps Web is ready, people in the tree: $people"
[ "$people" -gt 2000 ]
