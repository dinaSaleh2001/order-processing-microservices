#!/bin/bash
# Runs once, when the data volume is empty: one database and one user for each service.
# No "set -u": without the execute bit, the image reads this file into its own shell.
set -eo pipefail

create_database() {
    local name="$1" password="$2"
    psql -v ON_ERROR_STOP=1 -v name="$name" -v password="$password" \
        --username "$POSTGRES_USER" --dbname postgres <<'SQL'
CREATE USER :"name" WITH PASSWORD :'password';
CREATE DATABASE :"name" OWNER :"name";
REVOKE CONNECT ON DATABASE :"name" FROM PUBLIC;
SQL
}

create_database orders "$ORDER_DB_PASSWORD"
create_database inventory "$INVENTORY_DB_PASSWORD"
create_database payments "$PAYMENT_DB_PASSWORD"
