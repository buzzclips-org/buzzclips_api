<!-- PROJECT BANNER -->
<p align="center">
  <img src="banner.gif" alt="BuzzClips Banner" width="100%">
</p>

<h1 align="center">🎥 BuzzClips — Scalable Video Streaming Platform</h1>
<p align="center">
  <i>A YouTube-style video platform with adaptive streaming, creator tools, and an MCP server for AI assistants</i>
</p>

<p align="center">
  <a href="https://buzzclips.app"><img src="https://img.shields.io/badge/Live-buzzclips.app-blue?style=flat&logo=google-chrome" alt="Live at buzzclips.app"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-green?style=flat&logo=open-source-initiative" alt="License"></a>
  <img src="https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white" alt="Java 25">
  <img src="https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 3.5">
  <img src="https://img.shields.io/badge/Frontend-React-61DAFB?logo=react&logoColor=black" alt="Frontend">
  <img src="https://img.shields.io/badge/MCP-enabled-8A2BE2" alt="MCP enabled">
</p>

<p align="center">
  🌐 <b><a href="https://buzzclips.app">buzzclips.app</a></b> &nbsp;·&nbsp;
  🩺 <a href="https://buzzclips.app/api/health">API health</a> &nbsp;·&nbsp;
  🤖 MCP endpoint: <code>https://buzzclips.app/api/mcp</code>
</p>

---

## 📖 About the Project

**BuzzClips** ([buzzclips.app](https://buzzclips.app)) is a **YouTube-style** video streaming platform. This repository is the backend API, built with **Spring Boot on Java 25**, **PostgreSQL**, **Redis**, **RabbitMQ**, **AWS S3** and **Firebase Authentication**.

Creators upload videos straight to S3, a background worker transcodes them into a **multi-bitrate HLS ladder** with scrubbing thumbnails, and viewers stream them adaptively. The same API is exposed to AI assistants through a built-in **Model Context Protocol (MCP) server**.

---

## 🚀 Features

- 🔐 **Firebase Authentication**: email/password and Google sign-in, account linking, unique handles (Redis Bloom filter for fast availability checks)
- ⬆️ **Direct-to-S3 uploads**: presigned URLs skip the API server for large files; ownership and size are checked before transcoding
- 🎞️ **Adaptive bitrate streaming**: FFmpeg transcodes to a 720p / 480p / 360p HLS ladder with a `master.m3u8`
- 🖼️ **Hover scrubbing**: WebP storyboard spritesheet + WebVTT cues per video
- 📡 **Live transcoding progress** over Server-Sent Events
- 🔎 **Search & discovery**: PostgreSQL trigram fuzzy search, autocomplete suggestions, trending and related videos
- 💬 **Engagement**: comments with replies, pinning and timestamps, likes/dislikes, subscriptions, playlists, Watch Later, watch history and resume progress
- 📊 **Creator studio**: channel analytics and video metadata editing
- 👀 **View counting**: Redis buffers views with a cooldown and a scheduler flushes them to PostgreSQL
- 🧭 **SEO metadata**: slugs and structured metadata for video pages
- 🤖 **MCP server**: 27 tools so AI assistants can search, engage, manage playlists and upload, using personal API keys with scopes
- 🛡️ **Hardening**: per-user/IP rate limiting (Redis), ownership checks on every write, non-root container, upload size caps

---

## 🛠️ Tech Stack

| Logo | Technology | Purpose |
|------|------------|---------|
| ![Java](https://img.shields.io/badge/Java%2025-ED8B00?logo=openjdk&logoColor=white) | **Java 25 (Temurin)** | Runtime |
| ![Spring Boot](https://img.shields.io/badge/Spring%20Boot%203.5-6DB33F?logo=springboot&logoColor=white) | **Spring Boot 3.5** | REST API, security, scheduling |
| ![Spring AI](https://img.shields.io/badge/Spring%20AI%20MCP-6DB33F?logo=spring&logoColor=white) | **Spring AI MCP Server** | `/api/mcp` endpoint for AI assistants |
| ![Firebase](https://img.shields.io/badge/Firebase-FFCA28?logo=firebase&logoColor=black) | **Firebase Auth** | Sign-in and ID tokens |
| ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-316192?logo=postgresql&logoColor=white) | **PostgreSQL** | Users, videos, comments, playlists, API keys (with `pg_trgm` search) |
| ![Redis](https://img.shields.io/badge/Redis-DC382D?logo=redis&logoColor=white) | **Redis** | Metadata cache, view buffering, engagement counts, rate limits, handle Bloom filter |
| ![RabbitMQ](https://img.shields.io/badge/RabbitMQ-FF6600?logo=rabbitmq&logoColor=white) | **RabbitMQ** | Transcoding job queue |
| ![FFmpeg](https://img.shields.io/badge/FFmpeg-007808?logo=ffmpeg&logoColor=white) | **FFmpeg** | ABR HLS transcoding, thumbnails, storyboards |
| ![AWS S3](https://img.shields.io/badge/Amazon%20S3-569A31?logo=amazons3&logoColor=white) | **AWS S3 (SDK v2)** | Original uploads and HLS assets |
| ![Docker](https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white) | **Docker** | `eclipse-temurin:25-jre` container, non-root |
| ![Jenkins](https://img.shields.io/badge/Jenkins-D24939?logo=jenkins&logoColor=white) | **Jenkins** | CI/CD: test, package, deploy, health check |

---

## 📂 Architecture Overview

```mermaid
flowchart LR
    subgraph Clients
        W["🌐 buzzclips.app<br/>(React frontend)"]
        AI["🤖 AI assistants<br/>(MCP clients)"]
    end

    subgraph API["Spring Boot API (Java 25, Docker)"]
        F["Security filters<br/>API key → Firebase → rate limit"]
        R["REST /api/**"]
        M["MCP server /api/mcp<br/>27 tools"]
        Q["Transcode worker<br/>(RabbitMQ listener + FFmpeg)"]
        S["View sync scheduler"]
    end

    FB[("Firebase Auth")]
    PG[("PostgreSQL")]
    RD[("Redis")]
    MQ[["RabbitMQ"]]
    S3[("AWS S3<br/>uploads + HLS")]

    W -- "Firebase ID token" --> F
    AI -- "bzk_ API key / Firebase token" --> F
    F --> R & M
    F -. verify token .-> FB
    W -- "presigned PUT<br/>(direct upload)" --> S3
    W -- "HLS playback" --> S3
    R & M --> PG & RD
    R & M -- "queue job" --> MQ
    MQ --> Q
    Q -- "download original /<br/>upload HLS ladder" --> S3
    Q -- "progress (SSE)" --> R
    S -- "flush buffered views" --> PG
```

**Request path:** every request goes through three filters in order:
1. **`ApiKeyAuthFilter`**: personal API keys, `/api/mcp` only.
2. **`FirebaseTokenFilter`**: Firebase ID tokens from the header or a cookie.
3. **`RateLimitingFilter`**: Redis-backed limits per user or IP.

Controllers then call services, which use PostgreSQL with a Redis cache in front.

**Deployment:** Jenkins runs the tests, packages the jar and rebuilds the Docker image with `--pull` so Java and OS patches land. It restarts only the API container in docker compose on the cloud host, then checks `/api/health`. `ci/java-env.sh` makes sure the build agent has JDK 25.

---

## ⚙️ How It Works

### 1️⃣ Video Upload

1. The frontend calls `POST /api/vid/upload/presigned` and gets a short-lived S3 URL scoped to `uploads/<userId>/`.
2. The browser **PUTs the file directly to S3**, so the API server never handles video bytes.
3. `POST /api/vid/upload/complete-presigned` checks that the key belongs to the caller, that the object exists and is within the size cap, saves the metadata to **PostgreSQL** and queues a job on **RabbitMQ**.
4. The worker encodes with **FFmpeg**: a 720p base, then a **720p/480p/360p HLS ladder** with `master.m3u8`, a thumbnail, and a storyboard + WebVTT for scrubbing.
5. Assets are uploaded to **S3** with the right content types and cache headers (segments are immutable). The video record is marked `COMPLETED`.
6. The frontend shows live progress from `GET /api/vid/{id}/transcode-progress` (SSE).

### 2️⃣ Video Playback

1. Video metadata is served from the **Redis** cache, falling back to PostgreSQL.
2. The player streams `master.m3u8` from **S3** and switches renditions based on bandwidth.
3. Views are buffered in Redis with a per-viewer cooldown and flushed to PostgreSQL every minute.

### 3️⃣ AI Assistants (MCP)

1. A signed-in user creates a personal API key (`POST /api/keys`) with `READ`, `WRITE` and/or `UPLOAD` scopes.
2. Their MCP client connects to `https://buzzclips.app/api/mcp` with that key.
3. Tools act as that user, inside the key's scopes and the same rate limits as the REST API. See [MCP Server](#-mcp-server-ai-assistant-access) below.

---

## 💻 Local Development

### Prerequisites

Make sure you have the following installed:

- **Java 25** (Temurin recommended)
- **PostgreSQL** (for user & video metadata)
- **Redis** (for caching)
- **RabbitMQ** (for job queues)
- **AWS S3 bucket** (or **MinIO** for local testing)

---

### Steps to Run Locally

```bash
# Clone Backend repository
git clone https://github.com/buzzclips-org/buzzclips_api.git
1. Uncomment line 16 in SupportVariables
2. Uncomment line 30 in logback-spring.xml
3 In edit configurations, Modify Options > Add vm options. Then within VM options field, add this   -Dspring.profiles.active=dev
4. Use application-dev.properties with secret keys/values
5. Use service-account.json in resource folder

# Clone Frontend Rerpository
https://github.com/rajitk13/bideo_ui
In global.ts change https://buzzclips.app path to http://localhost:8080
```

---

### Docker Quick Start Commands

```bash
Redis
docker run -d --name my-redis -p 6379:6379 redis

Rabbitmq
docker run -d -p 5672:5672 -p 15672:15672 --name my-rabbit rabbitmq:3-management

PostgreSQL
docker run -d --name my-postgres -p 5432:5432 -e POSTGRES_PASSWORD=postgres -e POSTGRES_DB=buzzclips postgres:17

# FFmpeg is needed for transcoding (macOS)
brew install ffmpeg
```

Build and test:

```bash
./mvnw test
./mvnw clean package -DskipTests
```

---

### 🗝️ Environment Variables

`application.properties` reads these (use `application-dev.properties` locally):

```env
SERVER_PORT=8080
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/buzzclips
AWS_ACCESSKEYID=your_access_key
AWS_SECRETKEY=your_secret
AWS_S3_BUCKET=your_bucket_name
AWS_REGION=ap-southeast-2
FIREBASE_API_KEY=your_firebase_web_api_key
REDIS_PASSWORD=your_redis_password
```

The Firebase Admin service account is generated at container start from `service-account.template.json` using `PROJECT_ID`, `PRIVATE_KEY_ID`, `PRIVATE_KEY`, `CLIENT_EMAIL`, `CLIENT_ID` and related variables.

Useful settings:

| Property | Default | Purpose |
|----------|---------|---------|
| `buzzclips.mcp.upload-enabled` | `true` | Turn the MCP upload tools on/off |
| `buzzclips.mcp.max-upload-bytes` | `2147483648` | Max upload size (2 GB), enforced before transcoding |
| `views.cooldown.minutes` | `30` | Per-viewer cooldown before a view counts again |
| `views.sync.rate.ms` | `60000` | How often buffered views are flushed to PostgreSQL |

API docs (Swagger UI) are served at `/swagger-ui.html`.

---

## 🤖 MCP Server (AI assistant access)

The API also runs a [Model Context Protocol](https://modelcontextprotocol.io) server at `/api/mcp` (Streamable HTTP), so AI clients such as Claude can browse and act on BuzzClips.

**Auth:** use a personal API key (recommended) or a Firebase ID token. Either way, tools act as that user.

- **Personal API keys** (`bzk_…`) don't expire hourly like Firebase tokens, so they suit MCP clients with a fixed header. Create one with a Firebase token via `POST /api/keys` (`{"name": "Claude Desktop", "scopes": ["READ","WRITE","UPLOAD"], "expiresInDays": 90}`); the full key is shown once. List with `GET /api/keys`, revoke with `DELETE /api/keys/{id}`.
- Scopes: `READ` (browse, own playlists/analytics), `WRITE` (comments, likes, playlists, metadata edits), `UPLOAD` (video uploads). Default `READ`, expiry 1–365 days (default 90), max 10 active keys per user.
- Keys are **only accepted on `/api/mcp`**; the REST API stays Firebase-only, so a leaked key can't manage keys or reach other endpoints. Only a SHA-256 hash is stored.

**Tools**

| Area | Tools |
|------|-------|
| Discovery | `search_videos`, `list_latest_videos`, `get_trending_videos`, `get_related_videos`, `get_video`, `get_video_by_slug`, `list_channel_videos`, `get_search_suggestions` |
| Comments | `get_comments`, `get_comment_replies`, `add_comment`, `edit_comment` |
| Engagement | `get_video_engagement`, `toggle_like`, `toggle_dislike` |
| Playlists | `list_my_playlists`, `get_playlist`, `create_playlist`, `add_video_to_playlist`, `remove_video_from_playlist`, `toggle_watch_later` |
| Creator | `get_my_channel_analytics`, `list_my_videos`, `update_video_metadata` |
| Upload | `request_video_upload` → PUT file to the returned S3 URL → `complete_video_upload`, then `get_upload_status` |

Uploads default to `PRIVATE`, accept only video MIME types, are capped by `buzzclips.mcp.max-upload-bytes` (2 GB), and can be turned off with `buzzclips.mcp.upload-enabled=false`. Write tools are rate-limited per user (same limits as the REST API).

**Client config example**

```json
{
  "mcpServers": {
    "buzzclips": {
      "type": "http",
      "url": "https://buzzclips.app/api/mcp",
      "headers": { "Authorization": "Bearer bzk_your_api_key" }
    }
  }
}
```

Try it locally with `npx @modelcontextprotocol/inspector` pointed at `http://localhost:8080/api/mcp`.

---

## 📸 Screenshots

| Home Page                     | Video Player                       |
| ----------------------------- | ---------------------------------- |
| ![Home Page](assets/home.png) | ![Video Player](assets/player.png) |

---

## 🛠 Future Roadmap

- [ ] Add recommendation engine based on viewing history
- [ ] Enable real-time comments & chat
- [x] Build a creator analytics dashboard
- [x] MCP server for AI assistants
- [ ] Self-serve API key management page in the frontend
- [ ] Launch mobile app support

---

## 📜 License

Distributed under the **MIT License**. See [`LICENSE`](LICENSE) for details.

---

<p align="center">Creators <a href="https://github.com/rajitk13">Rajit</a> | <a href="https://github.com/Mist-AA">Ayushmaan</a></p>
