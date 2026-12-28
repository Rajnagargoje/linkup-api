# LinkUp API on Render Free (512 MB)

This branch is tuned for one Render Free Docker web service: 512 MB RAM,
0.1 CPU, Singapore region, health check `/actuator/health`. Free services
sleep after inactivity and wake slowly; this is a beta setup, not a
high-traffic production setup.

## External free services

- PostgreSQL: Neon Free. Use the pooled JDBC URL.
- NoSQL/chat rooms: MongoDB Atlas Free cluster.
- Email OTP: Resend Free. `MAIL_FROM` must be a verified sender/domain.
- Images: Cloudinary Free.
- Push: Firebase FCM, disabled by default (`LINKUP_PUSH_ENABLED=false`).
- AI companion: disabled by default (`LINKUP_AI_ENABLED=false`).

Never commit real values. Enter secrets only in Render environment variables.

## MongoDB URI options

Append small pool/timeout options to the Atlas URI if they are not already
present:

```text
?retryWrites=true&w=majority&maxPoolSize=5&minPoolSize=0&maxIdleTimeMS=60000&connectTimeoutMS=10000&socketTimeoutMS=20000&serverSelectionTimeoutMS=10000
```

The application also caps the Mongo driver pool in code.

## RAM settings

- JVM: `-Xms64m -Xmx288m`, metaspace 96 MB, code cache 16 MB,
  direct memory 16 MB, thread stack 256 KB, SerialGC, one active processor.
- Tomcat: 20 worker threads, 200 max connections, 20 accept queue.
- Hikari/PostgreSQL: maximum 2 connections, minimum idle 0.
- MongoDB: maximum 5 pooled connections, minimum 0.
- JPA open-in-view off; actuator exposes only health/info.
- Multipart upload limit: 3 MB file / 4 MB request.
- Spring lazy initialization is enabled in prod.
- Swagger/springdoc and devtools dependencies were removed.

## Deploy steps

1. Create Neon, MongoDB Atlas, Resend and Cloudinary free accounts/projects.
2. In Render, create a Blueprint from this repository/branch, or create a
   Docker web service manually using `render.yaml` values.
3. Fill every `sync: false` environment variable in Render.
4. Keep AI and push disabled for the first beta boot.
5. Deploy and check `/actuator/health`, logs, signup, email OTP, photo upload,
   friend chat and random chat.
6. Watch Render metrics for memory. If it approaches 512 MB, reduce upload
   size/concurrency first; do not raise heap beyond the container limit.

## Known risks

- Render Free CPU is very small, so BCrypt, TLS, image handling and cold
  starts will be slow.
- A 3 MB upload can still spike memory while being processed.
- WebSocket connections hold Tomcat threads; 20 threads limits concurrency.
- Free external databases have their own storage/connection/pause limits.
- CI memory measurement boots with dummy local endpoints, so it is an
  approximation, not a production load test.

## Performance / region guidance

- Keep everything close: Render Singapore, Neon Singapore (or closest
  available), MongoDB Atlas Singapore/Mumbai, Cloudinary CDN delivery.
  Cross-region database calls were a likely cause of slow responses.
- Run `src/main/resources/db/performance-indexes.sql` once on Neon.
- Nearby people now uses a SQL bounding box + batch connection/block/report
  queries instead of loading every user and querying per person.
- Conversation list batches unread counts, friend status and intro counts.
- Gzip is enabled; public settings/legal/system-room responses are cached.
- `Server-Timing` header shows app time; requests over 500 ms are logged.
- Email OTP is sent asynchronously after DB commit; push delivery is already
  scheduled/async and polls every 5 seconds in prod.
- Cloudinary uploads are capped/transformed to max 1080px, auto quality/format.
  Frontend should still request small thumbnails (e.g. `w_200,h_200,c_fill`)
  for lists and larger images only on profile/detail screens.

## Frontend changes to do separately (not edited here)

- Parallelize independent calls with `Promise.all` (profile + counts +
  conversations), cache discovery/conversations briefly, and avoid refetching
  on every tab focus.
- Use pagination/infinite scroll with page size 20-50; do not fetch all
  messages/friends/notifications at once.
- Show cached/skeleton UI immediately, optimistic message send, and keep one
  WebSocket connection instead of reconnecting per screen.
- Compress/resize photos on device before upload; use Cloudinary thumbnail
  transformations in lists.
- Debounce search/location updates; send location only when moved materially.

## Honest limits

512 MB / 0.1 CPU cannot fix cold starts, BCrypt cost, many simultaneous
WebSocket users, large image processing, or cross-region DB latency. If beta
users feel slowness after indexes + same-region DB, the next step is a
1-2 GB always-on server, not more code tuning.
