package dev.motdev.nplusone;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** 100 khách, mỗi khách 1 đơn (3 món) và 1 hóa đơn: trang danh sách 100 đơn hàng. */
@Component
class Seed {
    static final int ORDERS = 100;

    private final OrderRepository orders;
    private final EntityManager em;

    Seed(OrderRepository orders, EntityManager em) {
        this.orders = orders;
        this.em = em;
    }

    @Transactional
    public void ensure() {
        if (orders.count() > 0) return;
        for (int i = 1; i <= ORDERS; i++) {
            Customer c = new Customer("Khách " + i);
            em.persist(c);
            PurchaseOrder o = new PurchaseOrder("DH-%03d".formatted(i), c);
            o.addItem("Bàn phím", 1, new BigDecimal("450000"));
            o.addItem("Chuột", 2, new BigDecimal("120000"));
            o.addItem("Lót chuột", 1, new BigDecimal("50000"));
            em.persist(o);
            em.persist(new Invoice("HD-%03d".formatted(i), c));
        }
    }
}
