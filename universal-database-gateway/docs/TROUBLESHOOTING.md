# Troubleshooting Guide

## Connection Errors

| Error Code | Cause | Fix |
| --- | --- | --- |
| `INVALID_HOST` | Hostname cannot be resolved | Verify DNS spelling or IP address |
| `INVALID_CREDENTIALS` | Wrong DB username or password | Verify credentials directly on the target DB server |
| `SERVER_UNAVAILABLE` | Connection refused | Ensure DB service is running and firewall allows the port |
| `CONNECTION_TIMEOUT` | Network unreachable or packet drop | Check VPN/VPC routing, security groups, and timeout setting |
| `SSL_ERROR` | TLS handshake or cert validation failed | Verify SSL mode matches server certificate/CA chain |
| `DATABASE_NOT_FOUND` | Unknown DB, Oracle service name, or SID | Confirm exact name; for Oracle check `SERVICE_NAME` vs `SID` |
| `POOL_EXHAUSTED` | All pooled connections busy | Retry shortly, close unused tabs, or raise `maxPoolSize` |
| `LOOPBACK_BLOCKED` / `PRIVATE_NETWORK_BLOCKED` | Production SSRF policy blocked IP | Add approved target or adjust `GATEWAY_ALLOW_PRIVATE_RANGES` only inside trusted private networks |
| `PORT_NOT_ALLOWED` | Non-standard DB port blocked | Add port to `GATEWAY_ALLOWED_PORTS` |

## Startup Issues

### `GATEWAY_ENCRYPTION_KEY environment variable must be configured in production`
Generate a 32-byte Base64 key:
```bash
openssl rand -base64 32
```
Set it in `/etc/universal-db-gateway/gateway.env`.

### `JWT_SECRET environment variable must be set in production`
Generate a 48-byte Base64 secret:
```bash
openssl rand -base64 48
```

### `Failed to decrypt database credential`
The active `GATEWAY_ENCRYPTION_KEY` does not match the key used when the connection was saved. Restore the matching key or re-enter and save the database password.

### Windows PowerShell: `npm.ps1 cannot be loaded`
PowerShell script execution policy is restricted. Run `npm.cmd` instead of `npm`.

### Maven not found
Install Apache Maven 3.9+ or ensure `JAVA_HOME` points to JDK 21+.
