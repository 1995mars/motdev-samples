package dev.motdev.nplusone;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface OrderRepository extends JpaRepository<PurchaseOrder, Long> {

    // Cách 1: JOIN FETCH, một câu SQL kéo cả khách hàng.
    @Query("select o from PurchaseOrder o join fetch o.customer order by o.id")
    List<PurchaseOrder> findAllWithCustomer();

    // Cách 2: @EntityGraph, cùng kết quả nhưng khai báo bằng annotation.
    @EntityGraph(attributePaths = "customer")
    @Query("select o from PurchaseOrder o order by o.id")
    List<PurchaseOrder> findAllWithCustomerGraph();

    // Cách 3: DTO projection, chỉ lấy đúng cột trang cần. Không entity, không proxy, không lazy.
    @Query("""
           select new dev.motdev.nplusone.OrderRow(o.code, c.name, o.total)
           from PurchaseOrder o join o.customer c
           order by o.id
           """)
    List<OrderRow> findRows();

    // Bẫy: JOIN FETCH một collection kèm phân trang. Hibernate không thể LIMIT ở SQL
    // (mỗi đơn có nhiều dòng item) nên tải HẾT rồi cắt trang trong bộ nhớ (cảnh báo HHH90003004).
    @Query(value = "select o from PurchaseOrder o left join fetch o.items order by o.id",
           countQuery = "select count(o) from PurchaseOrder o")
    Page<PurchaseOrder> findPageWithItemsInMemory(Pageable pageable);

    // Sửa bẫy trên bằng hai bước: phân trang trên id trước...
    @Query(value = "select o.id from PurchaseOrder o order by o.id",
           countQuery = "select count(o) from PurchaseOrder o")
    Page<Long> findIdPage(Pageable pageable);

    // ...rồi fetch collection cho đúng những id đó.
    @Query("select distinct o from PurchaseOrder o left join fetch o.items where o.id in :ids order by o.id")
    List<PurchaseOrder> findWithItems(List<Long> ids);
}
