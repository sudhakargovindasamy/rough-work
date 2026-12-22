# Linux Production Deployment Guide

## 1. Server Requirements

- Ubuntu 22.04/24.04 LTS or RHEL 9+
- 2+ vCPU, 4 GB+ RAM
- Java 21+ JRE/JDK
- PostgreSQL 15+ (metadata DB)
- Nginx (reverse proxy + TLS termination)

## 2. Create Service User & Directories

```bash
sudo useradd --system --home /opt/universal-db-gateway --shell /usr/sbin/nologin udg
sudo mkdir -p /opt/universal-db-gateway/frontend /etc/universal-db-gateway /var/log/universal-db-gateway
sudo chown -R udg:udg /opt/universal-db-gateway /var/log/universal-db-gateway
```

## 3. Build Artifacts

```bash
# Backend fat JAR
cd backend && mvn clean package -DskipTests
# Output: backend/target/universal-database-gateway-1.0.0.jar

# Frontend static bundle
cd ../frontend && npm ci && npm run build
# Output: frontend/dist/
```

Copy artifacts to `/opt/universal-db-gateway/` and `/opt/universal-db-gateway/frontend/`.

## 4. Configure Environment & Secrets

```bash
sudo cp deploy/.env.example /etc/universal-db-gateway/gateway.env
sudo chmod 600 /etc/universal-db-gateway/gateway.env
sudo chown root:udg /etc/universal-db-gateway/gateway.env
```

Edit `/etc/universal-db-gateway/gateway.env` and set strong random values for:
- `DB_PASSWORD`
- `GATEWAY_ENCRYPTION_KEY` (`openssl rand -base64 32`)
- `JWT_SECRET` (`openssl rand -base64 48`)
- `CORS_ALLOWED_ORIGINS` (your exact `https://` domain)
- `GATEWAY_ALLOWED_HOSTS` (restrict customer DB egress if applicable)

## 5. Set Up PostgreSQL

Run [deploy/setup-postgres.sql](../deploy/setup-postgres.sql) as `postgres`, with a strong password matching `DB_PASSWORD`.

## 6. Install systemd Service & Start

```bash
sudo cp deploy/universal-db-gateway.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now universal-db-gateway
sudo systemctl status universal-db-gateway
```

## 7. Configure Nginx & HTTPS

```bash
sudo cp deploy/nginx-udg.conf /etc/nginx/sites-available/universal-db-gateway.conf
sudo ln -s /etc/nginx/sites-available/universal-db-gateway.conf /etc/nginx/sites-enabled/
sudo nginx -t && sudo systemctl reload nginx
```

Issue TLS certificates via Certbot (`sudo certbot --nginx -d db-gateway.example.com`) or your corporate CA.

## 8. Health Checks & Logs

- Health endpoint: `curl https://db-gateway.example.com/actuator/health`
- Service logs: `sudo journalctl -u universal-db-gateway -f`
- Application log file: `/var/log/universal-db-gateway/application.log` (rotated at 50 MB, 30-day retention).

## 9. Backup & Recovery

Schedule [deploy/backup-postgres.sh](../deploy/backup-postgres.sh) via cron daily:
```cron
0 2 * * * /opt/universal-db-gateway/backup-postgres.sh >> /var/log/udg-backup.log 2>&1
```

Restore procedure:
```bash
pg_restore -h 127.0.0.1 -U udg_app -d universal_db_gateway --clean --if-exists /var/backups/universal-db-gateway/udg_<timestamp>.dump
```

> **Important:** Back up `GATEWAY_ENCRYPTION_KEY` separately in a secure secret manager (Vault, KMS, or encrypted offline backup). Losing it makes previously stored encrypted database passwords unrecoverable.

## 10. Rollback Procedure

1. Keep the previous JAR versioned (e.g., `universal-database-gateway-prev.jar`).
2. Stop service: `sudo systemctl stop universal-db-gateway`.
3. Restore previous JAR and frontend `dist/` bundle.
4. Restore database dump only if a breaking migration occurred.
5. Start service: `sudo systemctl start universal-db-gateway`.
6. Verify `/actuator/health` returns `{"status":"UP"}`.
