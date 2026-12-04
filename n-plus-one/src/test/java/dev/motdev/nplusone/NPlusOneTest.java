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

@SpringBootTest
@Testcontainers
class NPlusOneTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired OrderListService service;
    @Autowired QueryCounter queries;
    @Autowired Seed seed;

    @BeforeEach
    void data() { seed.ensure(); }

    @Test
    void naiveLoopFiresOnePlusNQueries() {
        long n = queries.count(service::naive);
        System.out.println("naive: " + n + " queries");
        assertThat(n).isEqualTo(1 + Seed.ORDERS); // 101
    }

    @Test
    void eagerDoesNotFixIt() {
        long n = queries.count(service::eager);
        System.out.println("eager: " + n + " queries");
        assertThat(n).isEqualTo(1 + Seed.ORDERS); // vẫn 101, dù không dòng code nào chạm vào customer
    }

    @Test
    void joinFetchIsOneQuery() {
        assertThat(queries.count(service::joinFetch)).isEqualTo(1);
    }

    @Test
    void entityGraphIsOneQuery() {
        assertThat(queries.count(service::entityGraph)).isEqualTo(1);
    }

    @Test
    void projectionIsOneQuery() {
        assertThat(queries.count(service::projection)).isEqualTo(1);
    }

    @Test
    void collectionsHaveTheSameProblem() {
        long n = queries.count(service::itemCountNaive);
        System.out.println("items naive: " + n + " queries");
        assertThat(n).isEqualTo(1 + Seed.ORDERS);
    }

    @Test
    void joinFetchCollectionWithPagingLoadsEverything() {
        var page = queries.run(() -> service.pageWithItemsInMemory(0, 10));
        System.out.println("paging in memory: " + queries.lastCount() + " queries, "
                + queries.entitiesLoaded() + " entities loaded for a page of " + page.size());
        assertThat(page).hasSize(10);
        // Chỉ cần 10 đơn nhưng Hibernate đã tải cả 100 đơn và 300 món vào bộ nhớ.
        assertThat(queries.entitiesLoaded()).isEqualTo(Seed.ORDERS * 4L);
    }

    @Test
    void twoStepPagingLoadsOnlyThePage() {
        var page = queries.run(() -> service.pageWithItemsTwoStep(0, 10));
        System.out.println("two-step paging: " + queries.lastCount() + " queries, "
                + queries.entitiesLoaded() + " entities loaded");
        assertThat(page).hasSize(10).allMatch(s -> s.endsWith(":3"));
        assertThat(queries.entitiesLoaded()).isEqualTo(10 * 4L);
        assertThat(queries.lastCount()).isEqualTo(3); // trang id + đếm tổng + fetch
    }
}
