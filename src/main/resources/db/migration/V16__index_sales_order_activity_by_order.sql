CREATE INDEX idx_sales_order_activities_order_action_recent
    ON sales_order_activities (order_number, action, occurred_at DESC, id DESC);
