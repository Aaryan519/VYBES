# VYBES Music — Single Firebase-Authenticated `saavn_play` 1.2.0 Backend

Single Dart 3 HTTPS REST backend wrapping [`saavn_play: 1.2.0`](https://pub.dev/packages/saavn_play) for the native Android VYBES app.

## Architecture

```
VYBES Android App (existing VYBES Firebase Auth RS256 ID Token)
  └── HTTPS Authorization: Bearer <Firebase ID Token>
        └── /saavn_play_service/ (Dart 3 + Shelf + pointycastle RS256 verifier + saavn_play 1.2.0)
```

- **No extra proxy gateway** and **no static service secrets** in the Android APK or `.env.example`.
- Verifies existing VYBES Firebase ID tokens natively in Dart against Google's official X.509 signing certificates (`securetoken@system.gserviceaccount.com`) for `FIREBASE_PROJECT_ID` (`gen-lang-client-0495321550`).
- Keeps `SAAVN_PLAY_LICENSED_PLAYBACK_ENABLED=false` by default — zero unauthorized playback or download URLs are ever returned without an attested licensed playback agreement.

## Endpoints

| Method | Path | Auth | Description |
|---|---|---|---|
| `GET` | `/livez` | None | Lightweight container liveness check |
| `GET` | `/health` | Firebase ID Token | Service status, `saavn_play 1.2.0` version, playback gate state |
| `GET` | `/v1/home?lang=` | Firebase ID Token | Trending, popular, new releases, charts, playlists, albums, artists, radio, podcasts |
| `GET` | `/v1/search/songs\|albums\|artists\|playlists` | Firebase ID Token | Paginated search with language filtering |
| `GET` | `/v1/songs?ids=id1,id2` | Firebase ID Token | Batch song details (up to 25 IDs) |
| `GET` | `/v1/songs/:id` | Firebase ID Token | Single song details & bitrate metadata |
| `GET` | `/v1/albums/:id` | Firebase ID Token | Album details & tracklist by ID |
| `GET` | `/v1/albums/by-token/:token` | Firebase ID Token | Album details & tracklist by perma token |
| `GET` | `/v1/artists/:id` | Firebase ID Token | Artist bio, verified badge, followers, top songs, albums, latest releases |
| `GET` | `/v1/artists/:id/songs?page=` | Firebase ID Token | Paginated artist songs |
| `GET` | `/v1/artists/:id/albums?page=` | Firebase ID Token | Paginated artist albums |
| `GET` | `/v1/featured-playlists?page=&limit=&lang=&category=` | Firebase ID Token | Featured playlists |
| `GET` | `/v1/playlists/:id` | Firebase ID Token | Playlist details & tracks |
| `GET` | `/v1/lyrics/:id` | Firebase ID Token | Song lyrics & copyright metadata |
| `GET` | `/v1/radio` | Firebase ID Token | Featured radio stations |
| `POST` | `/v1/radio/create` | Firebase ID Token | Create mood/language radio station & return initial songs |
| `GET` | `/v1/radio/:id/songs?limit=` | Firebase ID Token | Radio station tracks |
| `GET` | `/v1/podcasts?page=&limit=` | Firebase ID Token | Top podcast shows |
| `GET` | `/v1/podcasts/:token` | Firebase ID Token | Podcast show details & episodes |

## Configuration

Set `VYBES_MUSIC_BACKEND_URL` in the AI Studio Secrets panel to the deployed HTTPS URL of this service.

## Local Verification

```bash
cd saavn_play_service
dart pub get
dart analyze
dart test
```
