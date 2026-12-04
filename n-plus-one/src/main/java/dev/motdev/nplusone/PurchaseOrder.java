package dev.motdev.nplusone;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
public class PurchaseOrder {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String code;

    private BigDecimal total;

    // LAZY: tải đơn hàng không kéo theo khách hàng. Đây là mặc định nên dùng,
    // nhưng gọi getCustomer().getName() trong vòng lặp là sinh ra thêm N câu SQL.
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Customer customer;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();

    protected PurchaseOrder() {}

    public PurchaseOrder(String code, Customer customer) {
        this.code = code;
        this.customer = customer;
        this.total = BigDecimal.ZERO;
    }

    public void addItem(String product, int quantity, BigDecimal price) {
        items.add(new OrderItem(this, product, quantity, price));
        total = total.add(price.multiply(BigDecimal.valueOf(quantity)));
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public BigDecimal getTotal() { return total; }
    public Customer getCustomer() { return customer; }
    public List<OrderItem> getItems() { return items; }
}
