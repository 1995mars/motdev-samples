package dev.motdev.nplusone;

import java.math.BigDecimal;

/** Một dòng trên trang danh sách: chỉ ba cột trang cần, không phải cả entity. */
public record OrderRow(String code, String customerName, BigDecimal total) {}
