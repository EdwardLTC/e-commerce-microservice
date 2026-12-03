use std::io::Cursor;
use std::sync::OnceLock;

use apache_avro::{from_avro_datum, from_value, to_avro_datum, to_value, Schema};
use serde::{Deserialize, Serialize};

const ORDER_CREATED_SCHEMA_STR: &str =
    include_str!("../../../.avro/order.created.avsc");
const PAYMENT_SUCCESS_SCHEMA_STR: &str =
    include_str!("../../../.avro/payment.success.avsc");
const PAYMENT_FAIL_SCHEMA_STR: &str =
    include_str!("../../../.avro/payment.fail.avsc");
const STOCK_REDUCTION_SUCCESS_SCHEMA_STR: &str =
    include_str!("../../../.avro/stock.reduction.success.avsc");
const STOCK_REDUCTION_FAIL_SCHEMA_STR: &str =
    include_str!("../../../.avro/stock.reduction.fail.avsc");

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct OrderCreatedItem {
    pub variant_id: String,
    pub quantity: i32,
    pub unit_price: f64,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct OrderCreatedEvent {
    pub order_id: String,
    pub status: String,
    pub temporary_price: f64,
    pub customer_id: String,
    pub items: Vec<OrderCreatedItem>,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct PaymentSuccessEvent {
    pub order_id: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct PaymentFailedEvent {
    pub order_id: String,
    pub fail_reason: String,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct StockReductionSuccessEvent {
    pub order_id: String,
    pub price: f64,
}

#[derive(Debug, Clone, Deserialize, Serialize)]
pub struct StockReductionFailedEvent {
    pub order_id: String,
    pub message: String,
}

fn order_created_schema() -> &'static Schema {
    static SCHEMA: OnceLock<Schema> = OnceLock::new();
    SCHEMA.get_or_init(|| {
        Schema::parse_str(ORDER_CREATED_SCHEMA_STR).expect("Invalid order.created.avsc")
    })
}

fn payment_success_schema() -> &'static Schema {
    static SCHEMA: OnceLock<Schema> = OnceLock::new();
    SCHEMA.get_or_init(|| {
        Schema::parse_str(PAYMENT_SUCCESS_SCHEMA_STR).expect("Invalid payment.success.avsc")
    })
}

fn payment_fail_schema() -> &'static Schema {
    static SCHEMA: OnceLock<Schema> = OnceLock::new();
    SCHEMA.get_or_init(|| {
        Schema::parse_str(PAYMENT_FAIL_SCHEMA_STR).expect("Invalid payment.fail.avsc")
    })
}

fn stock_reduction_success_schema() -> &'static Schema {
    static SCHEMA: OnceLock<Schema> = OnceLock::new();
    SCHEMA.get_or_init(|| {
        Schema::parse_str(STOCK_REDUCTION_SUCCESS_SCHEMA_STR)
            .expect("Invalid stock.reduction.success.avsc")
    })
}

fn stock_reduction_fail_schema() -> &'static Schema {
    static SCHEMA: OnceLock<Schema> = OnceLock::new();
    SCHEMA.get_or_init(|| {
        Schema::parse_str(STOCK_REDUCTION_FAIL_SCHEMA_STR)
            .expect("Invalid stock.reduction.fail.avsc")
    })
}

pub fn deserialize_order_created(bytes: &[u8]) -> Result<OrderCreatedEvent, apache_avro::Error> {
    let mut cursor = Cursor::new(bytes);
    let value = from_avro_datum(order_created_schema(), &mut cursor, None)?;
    from_value::<OrderCreatedEvent>(&value)
}

pub fn deserialize_payment_success(
    bytes: &[u8],
) -> Result<PaymentSuccessEvent, apache_avro::Error> {
    let mut cursor = Cursor::new(bytes);
    let value = from_avro_datum(payment_success_schema(), &mut cursor, None)?;
    from_value::<PaymentSuccessEvent>(&value)
}

pub fn deserialize_payment_failed(bytes: &[u8]) -> Result<PaymentFailedEvent, apache_avro::Error> {
    let mut cursor = Cursor::new(bytes);
    let value = from_avro_datum(payment_fail_schema(), &mut cursor, None)?;
    from_value::<PaymentFailedEvent>(&value)
}

pub fn serialize_stock_reduction_success(
    event: &StockReductionSuccessEvent,
) -> Result<Vec<u8>, apache_avro::Error> {
    let value = to_value(event)?;
    to_avro_datum(stock_reduction_success_schema(), value)
}

pub fn serialize_stock_reduction_failed(
    event: &StockReductionFailedEvent,
) -> Result<Vec<u8>, apache_avro::Error> {
    let value = to_value(event)?;
    to_avro_datum(stock_reduction_fail_schema(), value)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn roundtrip_order_created_avro() {
        let evt = OrderCreatedEvent {
            order_id: "11111111-1111-1111-1111-111111111111".to_string(),
            status: "CREATED".to_string(),
            temporary_price: 99.5,
            customer_id: "22222222-2222-2222-2222-222222222222".to_string(),
            items: vec![OrderCreatedItem {
                variant_id: "33333333-3333-3333-3333-333333333333".to_string(),
                quantity: 2,
                unit_price: 49.75,
            }],
        };

        let val = to_value(&evt).unwrap();
        let bytes = to_avro_datum(order_created_schema(), val).unwrap();
        let decoded = deserialize_order_created(&bytes).unwrap();
        assert_eq!(decoded.order_id, evt.order_id);
        assert_eq!(decoded.items.len(), 1);
        assert_eq!(decoded.items[0].quantity, 2);
    }

    #[test]
    fn roundtrip_payment_events_avro() {
        let ok_evt = PaymentSuccessEvent {
            order_id: "order-1".to_string(),
        };
        let ok_bytes = to_avro_datum(payment_success_schema(), to_value(&ok_evt).unwrap()).unwrap();
        assert_eq!(deserialize_payment_success(&ok_bytes).unwrap().order_id, "order-1");

        let fail_evt = PaymentFailedEvent {
            order_id: "order-2".to_string(),
            fail_reason: "insufficient funds".to_string(),
        };
        let fail_bytes =
            to_avro_datum(payment_fail_schema(), to_value(&fail_evt).unwrap()).unwrap();
        let decoded_fail = deserialize_payment_failed(&fail_bytes).unwrap();
        assert_eq!(decoded_fail.order_id, "order-2");
        assert_eq!(decoded_fail.fail_reason, "insufficient funds");
    }

    #[test]
    fn serialize_stock_events_avro() {
        let s = serialize_stock_reduction_success(&StockReductionSuccessEvent {
            order_id: "order-3".to_string(),
            price: 120.0,
        })
        .unwrap();
        assert!(!s.is_empty());

        let f = serialize_stock_reduction_failed(&StockReductionFailedEvent {
            order_id: "order-4".to_string(),
            message: "out of stock".to_string(),
        })
        .unwrap();
        assert!(!f.is_empty());
    }
}
