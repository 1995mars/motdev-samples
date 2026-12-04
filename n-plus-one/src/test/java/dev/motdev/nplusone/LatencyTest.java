package dev.motdev.nplusone;

import eu.rekawek.toxiproxy.Proxy;
import eu.rekawek.toxiproxy.ToxiproxyClient;
import eu.rekawek.toxiproxy.model.ToxicDirection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.Network;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.ToxiproxyContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Trên máy dev, DB nằm ngay cạnh ứng dụng nên mỗi round-trip gần như 0 ms và N+1 "không thấy chậm".
 * Ở production, ứng dụng và DB cách nhau một chặng mạng. Toxiproxy chèn 1 ms mỗi chiều (2 ms một round-trip)
 * để đo lại cùng đoạn code.
 */
@SpringBootTest
@Testcontainers
class LatencyTest {

    static final Network net = Network.newNetwork();

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withNetwork(net).withNetworkAliases("pg");

    @Container
    static ToxiproxyContainer toxiproxy = new ToxiproxyContainer("ghcr.io/shopify/toxiproxy:2.9.0")
            .withNetwork(net);

    static Proxy proxy;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws Exception {
        var client = new ToxiproxyClient(toxiproxy.getHost(), toxiproxy.getControlPort());
        proxy = client.createProxy("pg", "0.0.0.0:8666", "pg:5432");
        r.add("spring.datasource.url", () -> "jdbc:postgresql://%s:%d/%s".formatted(
                toxiproxy.getHost(), toxiproxy.getMappedPort(8666), postgres.getDatabaseName()));
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired OrderListService service;
    @Autowired Seed seed;

    @BeforeEach
    void data() { seed.ensure(); }

    static long millis(Supplier<?> work) {
        for (int i = 0; i < 3; i++) work.get(); // làm nóng JIT và connection pool
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            long t = System.nanoTime();
            work.get();
            best = Math.min(best, (System.nanoTime() - t) / 1_000_000);
        }
        return best;
    }

    @Test
    void sameCodeOnARealNetwork() throws Exception {
        long localNaive = millis(service::naive);
        long localFetch = millis(service::joinFetch);

        proxy.toxics().latency("down", ToxicDirection.DOWNSTREAM, 1);
        proxy.toxics().latency("up", ToxicDirection.UPSTREAM, 1);
        try {
            long netNaive = millis(service::naive);
            long netFetch = millis(service::joinFetch);
            System.out.printf("no latency : naive %d ms, join fetch %d ms%n", localNaive, localFetch);
            System.out.printf("2 ms RTT   : naive %d ms, join fetch %d ms%n", netNaive, netFetch);
            // 101 round-trip x 2 ms: ít nhất ~200 ms, còn JOIN FETCH chỉ một round-trip.
            assertThat(netNaive).isGreaterThan(200);
            assertThat(netFetch).isLessThan(netNaive / 10);
        } finally {
            proxy.toxics().get("down").remove();
            proxy.toxics().get("up").remove();
        }
    }
}
