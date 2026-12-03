pub mod _entities;

pub use _entities::{
    inventories, inventory_movements, kafka_outbox, stock_reservation_items, stock_reservations,
};

pub mod reservation_status {
    pub const RESERVED: &str = "RESERVED";
    pub const CONFIRMED: &str = "CONFIRMED";
    pub const RELEASED: &str = "RELEASED";
    pub const FAILED: &str = "FAILED";
}

pub mod movement_type {
    pub const INITIALIZE: &str = "INITIALIZE";
    pub const RESERVE: &str = "RESERVE";
    pub const CONFIRM: &str = "CONFIRM";
    pub const RELEASE: &str = "RELEASE";
    pub const ADJUST: &str = "ADJUST";
}

pub mod outbox_status {
    pub const PENDING: &str = "PENDING";
    pub const PROCESSING: &str = "PROCESSING";
    pub const PUBLISHED: &str = "PUBLISHED";
    pub const FAILED: &str = "FAILED";
}
