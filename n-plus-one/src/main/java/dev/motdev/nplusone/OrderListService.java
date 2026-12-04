package dev.motdev.nplusone;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Cùng một trang "danh sách đơn hàng", viết theo nhiều cách để so số câu SQL. */
@Service
@Transactional(readOnly = true)
public class OrderListService {

    private final OrderRepository orders;
    private final InvoiceRepository invoices;

    public OrderListService(OrderRepository orders, InvoiceRepository invoices) {
        this.orders = orders;
        this.invoices = invoices;
    }

    /** Code trông vô hại: 1 câu lấy đơn + 1 câu cho MỖI khách hàng khi gọi getName(). */
    public List<OrderRow> naive() {
        return orders.findAll().stream()
                .map(o -> new OrderRow(o.getCode(), o.getCustomer().getName(), o.getTotal()))
                .toList();
    }

    /** Đổi sang EAGER: vẫn N+1, chỉ dời các câu SQL từ lúc dùng lên lúc tải. */
    public int eager() {
        return invoices.findAll().size();
    }

    public List<OrderRow> joinFetch() {
        return orders.findAllWithCustomer().stream()
                .map(o -> new OrderRow(o.getCode(), o.getCustomer().getName(), o.getTotal()))
                .toList();
    }

    public List<OrderRow> entityGraph() {
        return orders.findAllWithCustomerGraph().stream()
                .map(o -> new OrderRow(o.getCode(), o.getCustomer().getName(), o.getTotal()))
                .toList();
    }

    public List<OrderRow> projection() {
        return orders.findRows();
    }

    /** N+1 trên collection: đếm số món của từng đơn. */
    public int itemCountNaive() {
        return orders.findAll().stream().mapToInt(o -> o.getItems().size()).sum();
    }

    public List<String> pageWithItemsInMemory(int page, int size) {
        return orders.findPageWithItemsInMemory(PageRequest.of(page, size)).stream()
                .map(o -> o.getCode() + ":" + o.getItems().size())
                .toList();
    }

    public List<String> pageWithItemsTwoStep(int page, int size) {
        List<Long> ids = orders.findIdPage(PageRequest.of(page, size)).getContent();
        return orders.findWithItems(ids).stream()
                .map(o -> o.getCode() + ":" + o.getItems().size())
                .toList();
    }
}
