package dev.motdev.nplusone;

import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/** Đếm số câu SQL (prepared statement) một đoạn code gửi xuống DB, dựa trên thống kê của Hibernate. */
@Component
class QueryCounter {
    private final Statistics stats;

    QueryCounter(EntityManagerFactory emf) {
        this.stats = emf.unwrap(SessionFactory.class).getStatistics();
    }

    long count(Runnable work) {
        stats.clear();
        work.run();
        return stats.getPrepareStatementCount();
    }

    <T> T run(Supplier<T> work) {
        stats.clear();
        return work.get();
    }

    long lastCount() { return stats.getPrepareStatementCount(); }

    long entitiesLoaded() { return stats.getEntityLoadCount(); }
}
