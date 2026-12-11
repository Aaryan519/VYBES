#!/usr/bin/env bash
# Production Deployment Script for Google Cloud Run (asia-south1)
# Architecture:
#   VYBES Android App (Firebase Auth ID Token)
#     -> vybes-music-gateway (Public HTTPS, dedicated SA, Direct VPC Egress)
#        - X-Serverless-Authorization: Bearer <Google OIDC ID Token> (Cloud Run IAM roles/run.invoker)
#        - Authorization: Bearer <SAAVN_PLAY_SERVICE_TOKEN> (Dart constant-time bearer auth)
#     -> vybes-saavn-play (Private --ingress=internal --no-allow-unauthenticated)
#
# Run from the repository root after authenticating with `gcloud auth login`.

set -euo pipefail

PROJECT_ID="${PROJECT_ID:-gen-lang-client-0495321550}"
REGION="${REGION:-asia-south1}"
VPC_NETWORK="${VPC_NETWORK:-default}"
VPC_SUBNET="${VPC_SUBNET:-default}"

GATEWAY_SERVICE="vybes-music-gateway"
SAAVN_SERVICE="vybes-saavn-play"
GATEWAY_SA_NAME="vybes-music-gateway-sa"
SAAVN_SA_NAME="vybes-saavn-play-sa"
SECRET_NAME="saavn-play-service-token"

GATEWAY_SA_EMAIL="${GATEWAY_SA_NAME}@${PROJECT_ID}.iam.gserviceaccount.com"
SAAVN_SA_EMAIL="${SAAVN_SA_NAME}@${PROJECT_ID}.iam.gserviceaccount.com"

echo "==> [1/8] Selecting project ${PROJECT_ID} and enabling required Google Cloud APIs..."
gcloud config set project "${PROJECT_ID}"
gcloud services enable \
  run.googleapis.com \
  cloudbuild.googleapis.com \
  artifactregistry.googleapis.com \
  secretmanager.googleapis.com \
  compute.googleapis.com \
  iam.googleapis.com

echo "==> [2/8] Ensuring Private Google Access on subnet ${VPC_SUBNET} (${REGION}) for Direct VPC Egress..."
gcloud compute networks subnets update "${VPC_SUBNET}" \
  --region="${REGION}" \
  --enable-private-ip-google-access

echo "==> [3/8] Creating dedicated least-privilege service accounts..."
gcloud iam service-accounts describe "${GATEWAY_SA_EMAIL}" >/dev/null 2>&1 || \
  gcloud iam service-accounts create "${GATEWAY_SA_NAME}" \
    --display-name="VYBES Music Gateway Service Account"

gcloud iam service-accounts describe "${SAAVN_SA_EMAIL}" >/dev/null 2>&1 || \
  gcloud iam service-accounts create "${SAAVN_SA_NAME}" \
    --display-name="VYBES saavn_play Private Microservice Account"

echo "==> [4/8] Storing high-entropy SAAVN_PLAY_SERVICE_TOKEN in Secret Manager (never printed)..."
if ! gcloud secrets describe "${SECRET_NAME}" >/dev/null 2>&1; then
  gcloud secrets create "${SECRET_NAME}" --replication-policy="automatic"
  openssl rand -hex 32 | tr -d '\n' | gcloud secrets versions add "${SECRET_NAME}" --data-file=-
fi

gcloud secrets add-iam-policy-binding "${SECRET_NAME}" \
  --member="serviceAccount:${GATEWAY_SA_EMAIL}" \
  --role="roles/secretmanager.secretAccessor" >/dev/null

gcloud secrets add-iam-policy-binding "${SECRET_NAME}" \
  --member="serviceAccount:${SAAVN_SA_EMAIL}" \
  --role="roles/secretmanager.secretAccessor" >/dev/null

echo "==> [5/8] Deploying private Dart microservice (${SAAVN_SERVICE}) in ${REGION}..."
gcloud run deploy "${SAAVN_SERVICE}" \
  --source ./saavn_play_service \
  --region="${REGION}" \
  --service-account="${SAAVN_SA_EMAIL}" \
  --ingress=internal \
  --no-allow-unauthenticated \
  --port=8080 \
  --set-env-vars="SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED=false,TRUST_PROXY=true" \
  --set-secrets="SAAVN_PLAY_SERVICE_TOKEN=${SECRET_NAME}:latest"

PRIVATE_SAAVN_URL="$(gcloud run services describe "${SAAVN_SERVICE}" \
  --region="${REGION}" \
  --format='value(status.url)')"

echo "==> [6/8] Granting roles/run.invoker to ${GATEWAY_SA_EMAIL} on ${SAAVN_SERVICE}..."
gcloud run services add-iam-policy-binding "${SAAVN_SERVICE}" \
  --region="${REGION}" \
  --member="serviceAccount:${GATEWAY_SA_EMAIL}" \
  --role="roles/run.invoker" >/dev/null

echo "==> [7/8] Deploying public HTTPS VYBES Music Gateway (${GATEWAY_SERVICE}) with Direct VPC Egress..."
gcloud run deploy "${GATEWAY_SERVICE}" \
  --source ./backend/music-gateway \
  --region="${REGION}" \
  --service-account="${GATEWAY_SA_EMAIL}" \
  --ingress=all \
  --allow-unauthenticated \
  --port=8081 \
  --network="${VPC_NETWORK}" \
  --subnet="${VPC_SUBNET}" \
  --vpc-egress=all-traffic \
  --set-env-vars="FIREBASE_PROJECT_ID=${PROJECT_ID},SAAVN_PLAY_SERVICE_URL=${PRIVATE_SAAVN_URL},CLOUD_RUN_IAM_AUTH_ENABLED=true,CLOUD_RUN_INVOKER_AUDIENCE=${PRIVATE_SAAVN_URL},SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED=false,TRUST_PROXY=true" \
  --set-secrets="SAAVN_PLAY_SERVICE_TOKEN=${SECRET_NAME}:latest"

PUBLIC_GATEWAY_URL="$(gcloud run services describe "${GATEWAY_SERVICE}" \
  --region="${REGION}" \
  --format='value(status.url)')"

echo "==> [8/8] Verifying live HTTPS deployment..."
echo "Private Dart service URL:  ${PRIVATE_SAAVN_URL}"
echo "Public Music Gateway URL:  ${PUBLIC_GATEWAY_URL}"
echo ""
echo "Checking gateway /livez:"
curl -fsS "${PUBLIC_GATEWAY_URL}/livez"
echo ""
echo "Checking unauthenticated /health rejection (expected HTTP 401):"
curl -s -o /dev/null -w "HTTP %{http_code}\n" "${PUBLIC_GATEWAY_URL}/health"
echo ""
echo "Next step: Set VYBES_MUSIC_BACKEND_URL=${PUBLIC_GATEWAY_URL} in AI Studio Secrets."
