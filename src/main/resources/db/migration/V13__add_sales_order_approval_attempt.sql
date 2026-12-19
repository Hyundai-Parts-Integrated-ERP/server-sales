CREATE TABLE sales_order_approval_attempts
(
    so_number    VARCHAR(20) PRIMARY KEY REFERENCES sales_orders (so_number) ON DELETE CASCADE,
    performed_by VARCHAR(30) NOT NULL,
    retried      BOOLEAN NOT NULL DEFAULT FALSE
);
