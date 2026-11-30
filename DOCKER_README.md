# Local Docker banking simulation

See [DEPLOYMENT.md](DEPLOYMENT.md) for the complete instructions.

1. Copy .env.example to .env and set a local database password.
2. Run docker compose up --build -d.
3. Open http://localhost:8081.
4. Create a demo account or populate the local API using scripts/seed_local_demo.py.

The three containers are PostgreSQL, the Spring Boot backend and a Node preview serving Angular with the same session gateway used by Cloudflare. The database has its own persistent Docker volume. It is never the hosted Neon database.

Use docker compose stop to stop services without deleting data. Avoid removing the database volume unless you intentionally want to discard the local simulation.

The previous public notification-fix and balance-reset helpers have been retired.
