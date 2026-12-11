# VYBES Real-Time Calling System — Architecture, Capacity & Deployment Report

## 1. Executive Summary

VYBES includes an independent, modular real-time voice, video, screen-sharing, and group calling subsystem built on **Chromium WebRTC** (`io.getstream:stream-webrtc-android:1.3.10`) with dual signaling (stateless distributed WebSocket signaling + zero-config Firebase Firestore signaling), an **SFU-ready LiveKit adapter**, ephemeral **coturn TURN** credentials, Android foreground service + `CallStyle` notifications, zero-trust Firestore security rules, and an **Admin Calling Monitor** inside the VYBES Admin Dashboard.

> **Honest Verification Boundary:**
> - **Implemented & Locally Verified:** Real WebRTC peer/media stack, Firestore signaling & zero-trust rules (17/17 emulator tests), all 15 automated calling test scenarios, and staged local WebSocket load tests up to **1,000 live concurrent connections** (`100%` success rate, `p99 = 55.84 ms`).
> - **Engineering Design Targets (NOT load-tested at 1M locally):** The 10,000 / 100,000 / 1,000,000 concurrent user tiers below represent production infrastructure sizing, capacity calculations, and Kubernetes/LiveKit/coturn deployment specs that require a multi-region cloud cluster and distributed load generators to validate at scale.

---

## 2. Multi-Region Production Architecture

```text
+---------------------------------------------------------------------------------------+
|                          VYBES Android Clients (WebRTC / Opus / VP8 / H.264)          |
|  - 1:1 P2P (ICE/STUN/TURN) & Group Calling (LiveKit SFU + P2P fallback)               |
|  - Foreground Service (microphone|camera|mediaProjection) + CallStyle Notifications   |
+---------------------+-------------------------------------------+---------------------+
                      | HTTPS / WSS (TLS 1.3 + Short-Lived JWT)   | UDP / TCP / TLS (DTLS-SRTP)
                      v                                           v
         +------------+------------+                 +------------+------------+
         |  GeoDNS / Anycast L7 LB |                 |   Regional Anycast UDP  |
         +------------+------------+                 +------------+------------+
                      |                                           |
     +----------------+----------------+         +----------------+----------------+
     |                |                |         |                |                |
     v                v                v         v                v                v
[us-east-1]     [eu-central-1]    [ap-south-1]  [LiveKit SFU]   [coturn TURN]   [STUN]
Stateless WSS   Stateless WSS     Stateless WSS Regional Mesh   Ephemeral HMAC  Pool
Signaling HPA   Signaling HPA     Signaling HPA (Simulcast/SVC) (20% NAT Relay)
 (6-120 pods)    (6-120 pods)      (6-120 pods)       |
     |                |                |              |
     +-------+--------+--------+-------+--------------+
             |                 |
             v                 v
  +--------------------+  +---------------------------------------------+
  | Redis Cluster 7.x  |  | Cloud Firestore (Zero-Trust Rules)          |
  | - Pub/Sub Signaling|  | - call_rooms, signals, call_history         |
  | - Online Presence  |  | - call_privacy, call_telemetry, abuse       |
  | - Rate-Limit State |  | - Admin Calling Monitor live streams        |
  +--------------------+  +---------------------------------------------+
```

---

## 3. SFU Evaluation & Selection Rationale

| Criterion | **LiveKit (Selected)** | mediasoup | Janus Gateway |
| :--- | :--- | :--- | :--- |
| **Language / Runtime** | Go (Pion WebRTC + native SIMD) | C++ worker + Node.js/Rust control | C monolith + plugin architecture |
| **Multi-Region Mesh & Auto-Scaling** | Built-in Redis-backed distributed routing & multi-region cascading | Requires custom control plane & pipe-transport orchestration | Requires custom cluster/edge proxy layer |
| **Simulcast & Dynacast** | First-class automatic layer switching & speaker pausing | Full manual control via consumer layers | Supported, requires plugin tuning |
| **JWT Token Auth & RBAC** | Native short-lived room/grant JWTs (`canPublish`, `roomAdmin`) | Custom implementation required | Custom auth plugin required |
| **Operational Complexity** | Low–Medium (single stateless binary + Redis) | High (custom orchestrator needed) | Medium–High |

**Decision:** **LiveKit SFU** is selected as the primary SFU target (`VybesLiveKitSfuAdapter` + `docker-compose.yml`), paired with `coturn` for NAT traversal and VYBES's stateless Node.js WebSocket signaling/token broker (`backend/calling-service/server.mjs`). When self-hosted SFU credentials are not yet configured, VYBES seamlessly falls back to live WebRTC peer connections with Firestore real-time signaling so calling works immediately out of the box.

---

## 4. Capacity Engineering for 1M Concurrent Users

### 4.1 Baseline Workload Assumptions
- **Concurrent online users (signaling/presence):** `1,000,000`
- **Simultaneous active calls (10% concurrency):** `100,000` simultaneous 1:1 calls (`200,000` active media participants), plus peak group calls (e.g., `5,000` group rooms averaging `6` participants = `30,000` SFU participants).
- **Audio codec:** Opus @ `32 kbps` (DTX/FEC enabled).
- **Video codec:** Adaptive VP8/H.264 — High `720p30 @ 1.2 Mbps`, Medium `480p24 @ 600 kbps`, Low `360p15 @ 280 kbps` (assumed blend: `60%` voice-only, `40%` video averaging `750 kbps` per video stream).
- **TURN Relay Rate:** `20%` of peer media flows traverse coturn (strict symmetric NATs / corporate firewalls / "Always Relay Through TURN" privacy setting).

### 4.2 Bandwidth Calculations
1. **1:1 Calls (`100,000` active calls = `200,000` legs):**
   - `60,000` voice calls (`120,000` legs @ `32 kbps`) = `3.84 Gbps` total media; `20%` via TURN = **`0.77 Gbps`** TURN ingress + **`0.77 Gbps`** egress.
   - `40,000` video calls (`80,000` legs @ `782 kbps` audio+video) = `62.56 Gbps` total media; `20%` via TURN = **`12.51 Gbps`** TURN ingress + **`12.51 Gbps`** egress.
2. **Group Calls via LiveKit SFU (`5,000` rooms x `6` participants, `50%` video with simulcast active-speaker):**
   - Audio ingress/egress: `30,000 * 32 kbps` ingress (`0.96 Gbps`) -> fanned out `x5` (`4.80 Gbps` egress).
   - Video with dynacast/simulcast (`1` active HD speaker @ `1.0 Mbps` + `5` thumbnail tiles @ `200 kbps` = `2.0 Mbps` avg subscriber downlink across `15,000` video participants): **`11.25 Gbps`** ingress, **`30.0 Gbps`** egress.
3. **Total Peak Cluster Media Egress:**
   - **coturn TURN Pools:** `~13.3 Gbps` (provision `25 Gbps` with 2x N+1 headroom across 3 regions).
   - **LiveKit SFU Pools:** `~34.8 Gbps` (provision `60 Gbps` across 3 regions).
   - **Signaling WebSockets (`1M` online users):** `~1.2 Gbps` control-plane traffic (`~200 bytes` heartbeat every 25s + SDP/ICE bursts).

### 4.3 Compute & Memory Sizing (3 Regions: `us-east-1`, `eu-central-1`, `ap-south-1`)
- **Stateless Signaling Pods (`server.mjs`):**
  - Empirically measured locally: `1,000` active WebSocket connections consumed `~119.8 MB` RSS (~`120 KB`/conn including V8 baseline).
  - Target `20,000` connections per `2 vCPU / 4 GB RAM` pod -> **`50` pods baseline, `75–120` pods via HPA** (spread across 3 regions).
- **Redis Cluster (Presence + Pub/Sub + Rate Limits):**
  - `1M` online keys + room sets (`~250 bytes`/entry) = `~250 MB` working set -> `3` regional Redis Cluster shards (3 primary + 3 replica, `r6g.large` each) supporting `>300k ops/sec`.
- **LiveKit SFU Nodes:**
  - `16 vCPU / 32 GB RAM / 10 Gbps NIC` node handles `~1,500–2,000` subscribed streams (`~2.5–3 Gbps` safe ceiling per node) -> **`24–30` SFU nodes** globally (8–10 per region) with autoscaling.
- **coturn TURN Nodes:**
  - `8 vCPU / 16 GB RAM / 5 Gbps NIC` handles `~2 Gbps` sustained SRTP relay -> **`15–18` coturn nodes** globally (5–6 per region) behind Anycast/GeoDNS.

---

## 5. Security, Privacy & Honest E2EE Evaluation

1. **Active Transport & Media Security (Enabled Today):**
   - Signaling over **TLS 1.3** (`HTTPS`/`WSS`) with **Firebase Auth** + **short-lived HMAC-SHA256 JWT room tokens** (default 15-minute TTL, room-scoped).
   - Media encrypted hop-by-hop with **DTLS-SRTP** (AES-128-GCM / AEAD), enforced by Chromium WebRTC (`VybesWebRtcEngine`).
   - **Zero-Trust Firestore Rules** (`firestore.rules` Section 28) strictly isolate `call_rooms`, `signals`, `call_history`, `call_privacy`, `call_telemetry`, and `call_abuse_reports`.
   - **Client & Server Abuse Protections (`VybesCallSecurityGuard` + `server.mjs`):** Sliding-window rate limiting, anti-spam call-burst cooldown, blocked-user enforcement, call privacy policies (`EVERYONE` / `FOLLOWERS` / `NOBODY`), host mute/lock/kick controls, and in-call abuse reporting routed to Admin Dashboard.
2. **Honest End-to-End Encryption (E2EE) Assessment:**
   - **Current Status:** `DTLS-SRTP` encrypts media in transit. For **1:1 P2P calls**, media terminates directly on peers (or relays opaque SRTP packets through TURN). For **multi-party SFU calls**, the SFU terminates DTLS-SRTP to inspect RTP headers for simulcast forwarding — therefore **SFU group calls are NOT true end-to-end encrypted unless WebRTC Insertable Streams (`FrameCryptor`) + MLS (Messaging Layer Security) key ratcheting is layered on top**.
   - VYBES surfaces this transparently in the UI (`E2EEAssessment` in Call Privacy & Network Diagnostics) and never falsely claims E2EE for SFU group calls.

---

## 6. Empirical Local Staged Load-Test Results

Executed on `2026-12-08` via `node backend/calling-service/load-test/staged-load-test.mjs` against the real RFC 6455 WebSocket server (`backend/calling-service/server.mjs`) inside this single container:

| Stage / Check | Result | Measured Details |
| :--- | :--- | :--- |
| **Unauthorized WS Upgrade Rejection** | **PASS** | Rejected with `HTTP 401` |
| **Expired Short-Lived JWT Rejection** | **PASS** | Rejected with `HTTP 401` |
| **Room Participant Cap Enforcement (16 max)** | **PASS** | 17th participant rejected with `HTTP 403` |
| **Server Restart Reconnection** | **PASS** | Clean graceful drain + immediate reconnect on restarted server |
| **Stage 1: 100 Concurrent WS Sessions** | **PASS (100%)** | `100/100` connected, `p50=42.54ms`, `p95=57.79ms`, `p99=59.35ms`, `100` SDP frames delivered, CPU `220ms`, RSS `84.22 MB` |
| **Stage 2: 1,000 Concurrent WS Sessions** | **PASS (100%)** | `1000/1000` connected, `p50=35.11ms`, `p95=51.25ms`, `p99=55.84ms`, `1,008` SDP frames delivered, CPU `1,640ms`, RSS `119.78 MB` |
| **Stages 3–5: 10K / 100K / 1M Sessions** | **Not Executed Locally** | Requires multi-node distributed load generators & production Kubernetes cluster |

---

## 7. Deployment Guide & External Services Cost Estimate

### 7.1 Required External Credentials (AI Studio Secrets Panel / Server Env Vars)
Do **not** hardcode secrets or place them in `local.properties`. Configure optional calling infrastructure endpoints in the **AI Studio Secrets panel** (Android client) and Kubernetes Secrets (backend):
- Android (`BuildConfig` via AI Studio Secrets):
  - `VYBES_CALL_SIGNALING_WSS_URL` (e.g. `wss://signal.yourdomain.com`)
  - `VYBES_CALL_TOKEN_ENDPOINT` (e.g. `https://signal.yourdomain.com/v1/calling/token`)
  - `VYBES_LIVEKIT_WSS_URL` (e.g. `wss://sfu.yourdomain.com`)
  - `VYBES_TURN_URLS` (comma-separated `turn:`/`turns:` URIs)
- Backend (`backend/calling-service/docker-compose.yml` & `k8s-deployment.yaml`):
  - `VYBES_CALL_JWT_SECRET`, `VYBES_TURN_SHARED_SECRET`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET`, `REDIS_HOST`

### 7.2 Local Docker Quick Start
```bash
cd backend/calling-service
export VYBES_CALL_JWT_SECRET="$(openssl rand -hex 32)"
export VYBES_TURN_SHARED_SECRET="$(openssl rand -hex 32)"
export LIVEKIT_API_KEY="vybes_lk_key"
export LIVEKIT_API_SECRET="$(openssl rand -hex 24)"
docker compose up -d
```

### 7.3 Estimated Monthly Cloud Infrastructure Cost (Order-of-Magnitude)
| Deployment Tier | Target Concurrency | Infrastructure Footprint | Estimated Monthly Cost (USD) |
| :--- | :--- | :--- | :--- |
| **Starter / Beta** | Up to 1,000 online / 100 calls | 1x Signaling + Redis + 1x LiveKit + 1x coturn (managed VPS/cloud) | **$120 – $350 / mo** |
| **Growth** | 50,000 online / 5,000 calls | 6x Signaling pods, Redis HA, 3x LiveKit, 3x coturn, ~15 TB egress | **$2,500 – $5,500 / mo** |
| **Global Scale (1M Target)** | 1,000,000 online / 100,000 calls | 3 regions, 75x Signaling pods, 3x Redis Clusters, 30x LiveKit, 18x coturn, multi-PB egress (Cloudflare/Oracle/AWS Direct negotiated egress) | **$45,000 – $140,000+ / mo** (bandwidth egress dominates ~70%) |
