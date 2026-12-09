#!/bin/bash
# Uso: start-front.sh <dir del front>
cd "$1"
export BACKEND_INTERNAL_URL=http://localhost:8150 NEXT_PUBLIC_API_URL=/api/v1 NEXT_TELEMETRY_DISABLED=1
exec npx next dev -p 3150
