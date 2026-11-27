#!/usr/bin/env bash
# Demo traffic generator, so the Grafana dashboard has something to show.
# It is a temporary tool: the Java simulator of Phase 5 replaces it.
#
# Usage:  ops/scripts/generate-traffic.sh [duration_in_seconds]     (default: 120)
# Env:    BASE_URL=http://localhost:8080   WORKERS=3   DEGRADED_PROVIDER=PAYSAFE

set -u

BASE_URL="${BASE_URL:-http://localhost:8080}"
DURATION="${1:-120}"
WORKERS="${WORKERS:-3}"
DEGRADED_PROVIDER="${DEGRADED_PROVIDER:-}"

rand_between() { echo $(( $1 + RANDOM % ($2 - $1 + 1) )); }

sleep_ms() { sleep "$(awk -v ms="$1" 'BEGIN { printf "%.3f", ms / 1000 }')"; }

# Sets FAIL_PCT, TIMEOUT_PCT, MIN_MS and MAX_MS for the given provider.
load_profile() {
  case "$1" in
    PAYFAST) FAIL_PCT=4; TIMEOUT_PCT=2; MIN_MS=150; MAX_MS=600 ;;
    PAYSAFE) FAIL_PCT=8; TIMEOUT_PCT=4; MIN_MS=400; MAX_MS=1500 ;;
    *)       FAIL_PCT=2; TIMEOUT_PCT=1; MIN_MS=80;  MAX_MS=300 ;;
  esac
  if [ "$1" = "$DEGRADED_PROVIDER" ]; then
    FAIL_PCT=35; TIMEOUT_PCT=15; MIN_MS=$((MIN_MS * 3)); MAX_MS=$((MAX_MS * 3))
  fi
}

pick_provider() {
  local roll=$((RANDOM % 100))
  if   [ "$roll" -lt 45 ]; then echo PAYFAST
  elif [ "$roll" -lt 80 ]; then echo PAYSAFE
  else echo QUICKPAY
  fi
}

pick_method() {
  local methods=(PIX CREDIT_CARD DEBIT_CARD BOLETO)
  echo "${methods[RANDOM % ${#methods[@]}]}"
}

# set_status <id> <status> [errorCode errorMessage]
set_status() {
  local body="{\"status\": \"$2\"}"
  if [ $# -ge 4 ]; then
    body="{\"status\": \"$2\", \"errorCode\": \"$3\", \"errorMessage\": \"$4\"}"
  fi
  curl -s -o /dev/null -X PATCH "$BASE_URL/api/v1/payments/$1/status" \
    -H "Content-Type: application/json" -d "$body"
}

one_payment() {
  local provider method key response id roll
  provider=$(pick_provider)
  method=$(pick_method)
  load_profile "$provider"
  key="demo-$BASHPID-$RANDOM-$RANDOM-$SECONDS"

  response=$(curl -s -X POST "$BASE_URL/api/v1/payments" \
    -H "Content-Type: application/json" -H "Idempotency-Key: $key" \
    -d "{\"amount\": $((RANDOM % 900 + 10)).00, \"currency\": \"BRL\", \"paymentMethod\": \"$method\", \"provider\": \"$provider\"}")
  id=$(echo "$response" | sed -n 's/.*"id":"\([^"]*\)".*/\1/p')

  if [ -z "$id" ]; then
    echo "registration failed: $response" >&2
    sleep 1
    return
  fi

  set_status "$id" PROCESSING
  sleep_ms "$(rand_between "$MIN_MS" "$MAX_MS")"   # the provider "working"

  roll=$((RANDOM % 100))
  if [ "$roll" -lt "$FAIL_PCT" ]; then
    set_status "$id" FAILED PROVIDER_ERROR "Upstream returned 502"
  elif [ "$roll" -lt $((FAIL_PCT + TIMEOUT_PCT)) ]; then
    sleep_ms 2500   # a real timeout takes ~15s; shortened for the demo
    set_status "$id" TIMEOUT GATEWAY_TIMEOUT "No response from provider"
  else
    set_status "$id" APPROVED
  fi
}

worker() {
  RANDOM=$((BASHPID + $1 * 7919))   # subshells inherit the same RANDOM sequence: reseed each worker
  local end=$((SECONDS + DURATION))
  while [ "$SECONDS" -lt "$end" ]; do
    one_payment
    sleep_ms "$(rand_between 100 400)"
  done
}

echo "Generating traffic for ${DURATION}s with ${WORKERS} workers against ${BASE_URL}"
[ -n "$DEGRADED_PROVIDER" ] && echo "Degraded provider: ${DEGRADED_PROVIDER}"

trap 'kill 0' INT TERM
for i in $(seq "$WORKERS"); do
  worker "$i" &
done
wait
echo "Done."