#!/bin/bash
set -e

psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "postgres" <<-EOSQL
    CREATE DATABASE tenant1_db;
    CREATE DATABASE tenant2_db;
    CREATE DATABASE tenant3_db;
EOSQL

echo "Tenant databases created: tenant1_db, tenant2_db, tenant3_db"
