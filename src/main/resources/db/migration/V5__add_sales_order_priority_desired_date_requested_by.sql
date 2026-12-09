ALTER TABLE sales_orders
    ADD COLUMN priority     VARCHAR(10) NOT NULL DEFAULT 'NORMAL',
    ADD COLUMN desired_date DATE,
    ADD COLUMN requested_by VARCHAR(30) NOT NULL DEFAULT 'UNKNOWN';

UPDATE sales_orders
SET desired_date = requested_at;

ALTER TABLE sales_orders
    ALTER COLUMN desired_date SET NOT NULL,
ALTER COLUMN priority DROP DEFAULT,
    ALTER COLUMN requested_by DROP DEFAULT;