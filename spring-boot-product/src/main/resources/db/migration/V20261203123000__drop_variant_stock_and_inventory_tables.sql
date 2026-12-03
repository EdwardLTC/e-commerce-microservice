-- Inventory is now owned by rust-inventory (inventory schema).
-- Remove stock column, stock-status trigger, and legacy reversal/outbox tables from products schema.

DROP TRIGGER IF EXISTS trg_update_variant_status ON variants;
DROP FUNCTION IF EXISTS update_variant_status_to_out_of_stock();
ALTER TABLE variants DROP COLUMN IF EXISTS stock;

DROP TABLE IF EXISTS stock_reversal_items;
DROP TABLE IF EXISTS stock_reversals;
DROP TYPE IF EXISTS stock_reversal_status;

DROP TABLE IF EXISTS kafka_outbox;
DROP TYPE IF EXISTS kafka_outbox_status;
