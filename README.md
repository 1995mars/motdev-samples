# Mọt Dev code samples

Runnable code behind my articles on backend correctness. Each folder is a standalone Spring Boot 3.5 / Java 21 project, tested with Testcontainers against real databases.

| Folder | Article | What the tests prove |
| --- | --- | --- |
| [wallet-ledger](wallet-ledger) | [Building a Double-Entry Wallet Ledger with Idempotent Transfers](https://mot-dev-95.vercel.app/blog/vi-dien-tu-ledger-ghi-kep-idempotency-spring-boot-postgresql?lang=en) | the same idempotency key from 10 threads moves money once; 200 opposing transfers never deadlock and the books balance |
| [flash-sale](flash-sale) | [Preventing Oversell in a Flash Sale](https://mot-dev-95.vercel.app/blog/chong-ban-vuot-ton-kho-flash-sale-postgresql-redis?lang=en) | read-then-write oversells (400 orders for 100 units); a conditional update sells exactly 100; Redis losing writes on failover still cannot oversell |
| [idempotent-consumer](idempotent-consumer) | [Stop Chasing Exactly-Once Delivery](https://mot-dev-95.vercel.app/blog/consumer-idempotent-thay-vi-exactly-once-kafka?lang=en) | an inbox in the same transaction applies a redelivered message once; deduplicating outside the transaction loses it |
| [n-plus-one](n-plus-one) | [The N+1 query problem: a 100-order page that fires 101 SQL queries, and how to fix it for good](https://mot-dev-95.vercel.app/blog/n-plus-one-query-jpa-hibernate?lang=en) | a 100-order page runs 101 queries, and switching to EAGER still runs 101; JOIN FETCH, @EntityGraph and a DTO projection run 1; `default_batch_fetch_size=25` runs 5; JOIN FETCH a collection with paging loads 400 entities for 10 orders, two-step paging loads 40; with 1 ms of latency each way (Toxiproxy) N+1 takes ~287 ms vs ~6 ms |

## Running

You need Java 21, Maven and Docker.

```bash
cd flash-sale
mvn test
```

The articles are also available in Vietnamese on the [Mọt Dev blog](https://mot-dev-95.vercel.app) and [YouTube channel](https://www.youtube.com/@1995mars).
