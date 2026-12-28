#!/usr/bin/env bash
set -euo pipefail

IMAGE_NAME="financial-tracker:0.0.1-SNAPSHOT"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

SKIP_BUILD=false
ENVIRONMENT="local"

for arg in "$@"; do
  case "$arg" in
    --skip-build)
      SKIP_BUILD=true
      ;;
    --env)
      shift
      ENVIRONMENT="$1"
      ;;
    --env=*)
      ENVIRONMENT="${arg#*=}"
      ;;
    -h|--help)
      echo "Usage: $0 [--skip-build] [--env <environment>]"
      echo ""
      echo "Deploys the financial-tracker application locally via Docker Compose."
      echo ""
      echo "Options:"
      echo "  --skip-build      Skip 'mvn clean package' and reuse existing JAR"
      echo "  --env <env>       Environment to use (local, prod). Default: local"
      echo "  -h, --help        Show this help message"
      exit 0
      ;;
    *)
      echo "Unknown option: $arg"
      echo "Usage: $0 [--skip-build] [--env <environment>]"
      exit 1
      ;;
  esac
done

# --- 1. Build the application JAR ---
if [ "$SKIP_BUILD" = false ]; then
  echo "==> Building application (mvn clean package)..."
  if ! ./mvnw clean package -pl app; then
    echo "ERROR: Build failed. Aborting deployment."
    exit 1
  fi

  echo "==> Building Docker image (${IMAGE_NAME})..."
  if ! docker build -t "$IMAGE_NAME" -f app/Dockerfile .; then
    echo "ERROR: Docker build failed. Aborting deployment."
    exit 1
  fi
else
  echo "==> Skipping build (--skip-build), reusing existing JAR and Docker image."
fi

# --- 2. Load environment variables and deploy ---
ENV_FILE=".env.${ENVIRONMENT}"
echo "==> Loading environment variables from ${ENV_FILE}..."
export $(grep -v '^#' "$ENV_FILE" | xargs)

echo "==> Deploying application via Docker Compose..."
docker compose -f docker-compose/docker-compose.yaml up --force-recreate financial-tracker