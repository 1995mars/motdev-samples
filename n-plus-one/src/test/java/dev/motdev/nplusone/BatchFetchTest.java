package dev.motdev.nplusone;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

/** Lưới an toàn toàn cục: không sửa code, chỉ bật batch fetch. N+1 thành 1 + N/25. */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.default_batch_fetch_size=25")
@Testcontainers
class BatchFetchTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired OrderListService service;
    @Autowired QueryCounter queries;
    @Autowired Seed seed;

    @BeforeEach
    void data() { seed.ensure(); }

    @Test
    void batchFetchTurnsOnePlusNIntoOnePlusNOverBatch() {
        long n = queries.count(service::naive);
        System.out.println("batch 25: " + n + " queries");
        assertThat(n).isEqualTo(1 + Seed.ORDERS / 25); // 5
    }

    @Test
    void worksForCollectionsToo() {
        long n = queries.count(service::itemCountNaive);
        System.out.println("batch 25 items: " + n + " queries");
        assertThat(n).isEqualTo(1 + Seed.ORDERS / 25);
    }
}
