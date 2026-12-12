-- 기존 행은 0부터 시작해야 첫 저장에서 버전 검사가 통과함
ALTER TABLE sales_orders ADD COLUMN version BIGINT NOT NULL DEFAULT 0;