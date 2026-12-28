# LinkUp free deployment: Oracle VM + managed free services

Target beta stack (₹0 within free limits):

| Part | Service | Notes |
| --- | --- | --- |
| Backend API + WebSocket | Oracle Cloud Always Free VM (Docker) | Always-on; card verification at signup; capacity may be unavailable in a region |
| SQL database | Neon PostgreSQL free | Use pooled JDBC URL; free storage/compute limits apply |
| NoSQL/chat data | MongoDB Atlas free cluster | Small free cluster; restrict network access where possible |
| Email OTP | Resend free | Daily/monthly caps; verified sender domain for real users |
| Images | Cloudinary free | Monthly credits for storage/bandwidth/transformations |
| Push | Firebase Cloud Messaging | Optional at first; keep disabled until service-account credentials are ready |
| AI companion | Groq free (optional) | Keep disabled or tightly capped for beta |
| HTTPS/domain | Caddy + your domain/subdomain | Caddy gets/renews Let's Encrypt certificates automatically |

Nothing in this guide authorises paid upgrades. If a provider asks for a paid
plan, stop and reassess. Oracle signup may require a card for identity
verification even for Always Free resources; only create Always Free shapes
and check the cost estimate shows ₹0 before confirming.

## 1. Create the free service accounts

These account/identity steps must be done by the account owner; never share
passwords or API keys in chat. Put secrets only in the VM `.env` file.

1. **Neon**: create a project/database. Copy the **pooled** connection
   details. Convert to JDBC form:
   `jdbc:postgresql://<pooler-host>/<database>?sslmode=require`
   Keep username/password separate for `DATABASE_USERNAME` /
   `DATABASE_PASSWORD`.
2. **MongoDB Atlas**: create a free cluster and a database user. In Network
   Access, allow the Oracle VM public IP (`<VM_IP>/32`) rather than
   `0.0.0.0/0` when the VM IP is known. Copy the `mongodb+srv://...` URI and
   URL-encode special characters in the password.
3. **Resend**: create an API key. For real users, verify a sending domain
   (DNS records in Resend) and set `MAIL_FROM` on that domain. Without a
   verified domain, OTP email deliverability/branding will be limited.
4. **Cloudinary**: copy cloud name, API key and API secret from the dashboard.
5. **Firebase** (optional): use the existing Firebase project if available.
   Keep `LINKUP_PUSH_ENABLED=false` until the Admin SDK service-account JSON
   is stored safely on the VM and referenced by
   `GOOGLE_APPLICATION_CREDENTIALS` or `FIREBASE_CREDENTIALS_BASE64`.
6. **Groq** (optional): keep `LINKUP_AI_ENABLED=false` for first beta. Enable
   later with a model name, API key and conservative daily caps.

## 2. Create the Oracle Always Free VM

1. Sign up for Oracle Cloud and choose the home region carefully; Always Free
   compute is tied to the home region.
2. Create a Compute instance with an **Always Free-eligible** shape only:
   Ampere A1 Flex within the current Always Free allowance, Ubuntu image,
   public IPv4 address, and your SSH public key.
3. Before clicking Create, confirm the shape/image are marked Always Free and
   estimated cost is ₹0. If A1 capacity is unavailable, retry later or use a
   smaller Always Free shape; do not switch to a paid shape.
4. In the VCN security list / network security group, allow inbound:
   - TCP 22 only from your current IP where possible
   - TCP 80 from anywhere (Let's Encrypt + HTTP redirect)
   - TCP 443 from anywhere (public HTTPS/WebSocket)
   Do **not** open 8081 publicly; Docker binds it to `127.0.0.1` and Caddy is
   the public entry point.
5. Note the VM public IP. Point DNS for the API hostname to it:
   `api.<your-domain>` A record → VM public IP. A free subdomain can work for
   beta, but a real domain is better for Resend sender verification and app
   store review.

## 3. Prepare the VM

SSH in as the Ubuntu user, then install Docker and Caddy:

```bash
sudo apt-get update
sudo apt-get install -y ca-certificates curl git ufw
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker "$USER"
# log out and back in so docker group membership applies

sudo apt-get install -y debian-keyring debian-archive-keyring apt-transport-https
curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/gpg.key' | sudo gpg --dearmor -o /usr/share/keyrings/caddy-stable-archive-keyring.gpg
curl -1sLf 'https://dl.cloudsmith.io/public/caddy/stable/debian.deb.txt' | sudo tee /etc/apt/sources.list.d/caddy-stable.list
sudo apt-get update
sudo apt-get install -y caddy
```

Firewall on the VM (Oracle security list must also allow 80/443):

```bash
sudo ufw allow OpenSSH
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo ufw status
```

Note: some Oracle Ubuntu images also have iptables rules. If 80/443 are open
in OCI and UFW but unreachable, inspect `sudo iptables -L INPUT -n` before
changing rules.

## 4. Deploy the backend

```bash
git clone https://github.com/Rajnagargoje/linkup-api.git
cd linkup-api
git checkout free-hosting-oracle   # or master after this branch is merged
cp .env.oracle.example .env
chmod 600 .env
nano .env
```

Fill `.env` from section 1. Generate `JWT_SECRET` on the VM, for example:

```bash
openssl rand -base64 48
```

Then build and start:

```bash
docker compose -f docker-compose.prod.yml up -d --build
docker compose -f docker-compose.prod.yml ps
docker compose -f docker-compose.prod.yml logs -f backend
curl -fsS http://127.0.0.1:8081/actuator/health
```

First boot with an empty Neon database needs `DDL_AUTO=update` so Hibernate
creates tables. After the schema exists and backups are verified, prefer
versioned migrations and `DDL_AUTO=validate` for safer deploys.

If the backend exits, read logs first. Common causes: wrong Neon JDBC URL,
Mongo Atlas IP allowlist missing the VM IP, missing Cloudinary/Resend values,
or `CORS_ALLOWED_ORIGINS` unset.

## 5. Put Caddy in front (HTTPS + WebSocket)

The repo `Caddyfile` uses `{$LINKUP_DOMAIN}` and proxies to
`127.0.0.1:8081`. WebSocket/SockJS traffic passes through the same reverse
proxy.

```bash
sudo cp Caddyfile /etc/caddy/Caddyfile
sudo mkdir -p /etc/systemd/system/caddy.service.d
printf '[Service]\nEnvironment=LINKUP_DOMAIN=api.example.com\n' | sudo tee /etc/systemd/system/caddy.service.d/override.conf
sudo systemctl daemon-reload
sudo systemctl enable --now caddy
sudo systemctl status caddy
curl -fsS https://api.example.com/actuator/health
```

Replace `api.example.com` with the real API hostname. DNS must resolve to the
VM before Caddy can obtain a certificate.

## 6. Point the frontend at the API

Frontend production builds fail fast without an HTTPS API origin. Build with:

```bash
VITE_API_BASE_URL=https://api.example.com
```

REST and SockJS derive from that origin. Add the real web frontend origin to
`CORS_ALLOWED_ORIGINS` in the backend `.env`, then restart:

```bash
docker compose -f docker-compose.prod.yml up -d
```

## 7. Smoke test before inviting users

- `GET https://<api-domain>/actuator/health` returns UP.
- Signup/login works; email OTP arrives from the verified Resend sender.
- Profile photo upload lands in Cloudinary and displays in the app.
- Discovery, friend chat, random chat and room chat connect over HTTPS/WSS.
- AI companion stays off unless explicitly enabled; when enabled it is
  labelled as AI in the UI and respects daily caps.
- Report/block and admin moderation work with the operator account listed in
  `LINKUP_ADMIN_EMAILS` (register first, set env, restart, sign in again).
- Restart the VM once and confirm Docker/Caddy bring the API back.

## 8. Backups and safety notes

- **Neon**: free-tier restore/history is limited. Before real users, schedule
  logical exports (`pg_dump`) to private storage and test a restore. Never
  store dumps in the git repo.
- **Mongo Atlas**: free clusters have limited/no backup options. Export
  critical collections periodically (`mongodump`) to private storage.
- **Cloudinary**: images are the source of truth for uploads; keep the
  Cloudinary account credentials backed up in a password manager and monitor
  monthly credits.
- **VM**: keep `.env` permission `600`, SSH key-only login, OS updates
  applied, and only 22/80/443 open. Back up `/etc/caddy/Caddyfile` and the
  systemd override (no secrets in either).
- **Secrets**: rotate any key that was ever pasted into chat, screenshots or
  git history. `.env` must never be committed.
- **Free-limit monitoring**: check Neon compute/storage, Atlas storage,
  Resend daily count, Cloudinary credits and Groq requests weekly during
  beta. Hitting a cap should pause a feature, not create a bill — do not add
  payment methods to providers that are meant to stay free, except Oracle
  identity verification if required.

## 9. Update / rollback

```bash
cd ~/linkup-api
git fetch origin
git checkout <branch-or-tag>
docker compose -f docker-compose.prod.yml up -d --build
curl -fsS https://<api-domain>/actuator/health
```

Rollback is checking out the previous known-good commit and rebuilding.
Database schema changes are not rolled back by git; take Neon/Mongo exports
before risky releases.

## Known blockers before public launch

- Oracle account/card verification and A1 capacity are owner steps.
- A real domain is needed for clean Resend sender verification, stable API
  hostname and store-review privacy/support URLs.
- Firebase push stays off until service-account credentials are installed.
- Groq free limits are small; AI companion needs caps or paid credits at scale.
- Play Store release still needs target SDK upgrade, signing, privacy policy,
  account-deletion verification and closed-beta testing.
