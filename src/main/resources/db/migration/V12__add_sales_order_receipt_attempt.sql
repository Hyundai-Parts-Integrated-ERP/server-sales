CREATE TABLE sales_order_receipt_attempts
(
    so_number    VARCHAR(20) PRIMARY KEY REFERENCES sales_orders (so_number) ON DELETE CASCADE,
    request_hash VARCHAR(64) NOT NULL,
    performed_by VARCHAR(30) NOT NULL,
    received_at  DATE NOT NULL
);
