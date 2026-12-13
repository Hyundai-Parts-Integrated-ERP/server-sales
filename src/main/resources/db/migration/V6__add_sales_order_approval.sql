ALTER TABLE sales_orders
    ADD COLUMN approved_by VARCHAR(30),
    ADD COLUMN approved_at DATE;