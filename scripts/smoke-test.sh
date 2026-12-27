#!/usr/bin/env bash
# Places three orders against the running stack and checks how each one ends.
# Needs curl and jq.
set -euo pipefail

ORDERS=${ORDERS_URL:-http://localhost:8080}/api/v1/orders
PRODUCTS=${INVENTORY_URL:-http://localhost:8081}/api/v1/products
ATTEMPTS=60

fail() {
    echo "FAILED: $*" >&2
    exit 1
}

# place_order SKU QUANTITY -> prints the order ID
place_order() {
    curl -fsS "$ORDERS" -H "Content-Type: application/json" \
        -d "{\"customerId\":\"smoke-test\",\"items\":[{\"sku\":\"$1\",\"quantity\":$2}]}" | jq -r .id
}

# stock SKU -> prints "available reserved"
stock() {
    curl -fsS "$PRODUCTS" | jq -r --arg sku "$1" '.[] | select(.sku == $sku) | "\(.available) \(.reserved)"'
}

# wait_for_status ORDER_ID STATUS -> prints the finished order
wait_for_status() {
    local order status
    for _ in $(seq "$ATTEMPTS"); do
        order=$(curl -fsS "$ORDERS/$1")
        status=$(jq -r .status <<<"$order")
        if [[ $status != PENDING ]]; then
            [[ $status == "$2" ]] || fail "order $1 is $status, expected $2"
            echo "$order"
            return
        fi
        sleep 1
    done
    fail "order $1 is still PENDING"
}

# Stock changes through events, so it can lag behind the order status
wait_for_stock() {
    local actual
    for _ in $(seq "$ATTEMPTS"); do
        actual=$(stock "$1")
        [[ $actual == "$2" ]] && return
        sleep 1
    done
    fail "stock of $1 (available reserved) is $actual, expected $2"
}

echo "1. A normal order is confirmed"
read -r available reserved <<<"$(stock MOUSE-001)"
id=$(place_order MOUSE-001 2)
wait_for_status "$id" CONFIRMED >/dev/null
wait_for_stock MOUSE-001 "$((available - 2)) $reserved"

echo "2. A payment above the limit cancels the order and releases the stock"
before=$(stock LAPTOP-001)
id=$(place_order LAPTOP-001 2)
order=$(wait_for_status "$id" CANCELLED)
[[ $(jq -r .cancellationReason <<<"$order") == *"above the limit"* ]] || fail "wrong reason: $order"
wait_for_stock LAPTOP-001 "$before"

echo "3. An order for more than the stock is cancelled"
before=$(stock MONITOR-001)
id=$(place_order MONITOR-001 100)
order=$(wait_for_status "$id" CANCELLED)
[[ $(jq -r .cancellationReason <<<"$order") == "Not enough stock"* ]] || fail "wrong reason: $order"
wait_for_stock MONITOR-001 "$before"

echo "All three cases passed"
