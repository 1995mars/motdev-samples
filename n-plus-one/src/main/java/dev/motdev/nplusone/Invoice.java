package dev.motdev.nplusone;

import jakarta.persistence.*;

/** Hóa đơn của khách, khai báo EAGER, chỉ để chứng minh EAGER không sửa được N+1. */
@Entity
public class Invoice {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String code;

    // EAGER không có nghĩa là JOIN. Với findAll() (một câu JPQL), Hibernate vẫn tải
    // danh sách trước rồi bắn thêm một câu cho mỗi khách hàng, kể cả khi code không dùng tới.
    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    private Customer customer;

    protected Invoice() {}

    public Invoice(String code, Customer customer) {
        this.code = code;
        this.customer = customer;
    }

    public String getCode() { return code; }
    public Customer getCustomer() { return customer; }
}
