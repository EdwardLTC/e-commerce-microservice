use serde::{Deserialize, Serialize};
use utoipa::{IntoParams, ToSchema};

#[derive(Debug, Serialize, ToSchema)]
#[serde(rename_all = "camelCase")]
pub struct WalletSummaryResponse {
    pub id: String,
    pub user_id: String,
    pub currency: String,
    pub available_balance: f64,
    pub pending_balance: f64,
    pub status: String,
    pub created_at: Option<String>,
    pub updated_at: Option<String>,
}

#[derive(Debug, Deserialize, IntoParams)]
pub struct ListWalletTransactionsQuery {
    #[serde(default = "default_page")]
    pub page: i32,
    #[serde(default = "default_page_size")]
    pub page_size: i32,
}

fn default_page() -> i32 {
    1
}

fn default_page_size() -> i32 {
    20
}

#[derive(Debug, Serialize, ToSchema)]
#[serde(rename_all = "camelCase")]
pub struct WalletTransactionResponse {
    pub id: String,
    pub wallet_id: String,
    pub user_id: String,
    pub r#type: String,
    pub direction: String,
    pub amount: f64,
    pub balance_after: f64,
    pub reference_type: String,
    pub reference_id: String,
    pub description: String,
    pub created_at: Option<String>,
}

#[derive(Debug, Serialize, ToSchema)]
#[serde(rename_all = "camelCase")]
pub struct ListWalletTransactionsResponse {
    pub transactions: Vec<WalletTransactionResponse>,
    pub total_count: i32,
}
