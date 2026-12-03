use axum::extract::{Query, State};
use axum::http::StatusCode;
use axum::Json;
use chrono::{DateTime, Utc};

use crate::error::AppError;
use crate::grpc::wallet_client::wallet::{TransactionDirection, TransactionType, WalletStatus};
use crate::middleware::AuthenticatedUser;
use crate::state::AppState;
use crate::wallet::dto::*;

#[utoipa::path(
    get,
    path = "/wallet",
    tag = "Wallet",
    responses(
        (status = 200, description = "Current user wallet summary", body = WalletSummaryResponse),
        (status = 401, description = "Unauthorized", body = crate::error::ErrorResponse),
    ),
)]
pub async fn get_wallet(
    State(state): State<AppState>,
    AuthenticatedUser(claims): AuthenticatedUser,
) -> Result<(StatusCode, Json<WalletSummaryResponse>), AppError> {
    let wallet = state.wallet_client.get_wallet(&claims.id).await?;
    let status = match WalletStatus::try_from(wallet.status).unwrap_or(WalletStatus::Unspecified) {
        WalletStatus::Active => "ACTIVE",
        WalletStatus::Frozen => "FROZEN",
        WalletStatus::Unspecified => "UNSPECIFIED",
    };

    Ok((
        StatusCode::OK,
        Json(WalletSummaryResponse {
            id: wallet.id,
            user_id: wallet.user_id,
            currency: wallet.currency,
            available_balance: wallet.available_balance,
            pending_balance: wallet.pending_balance,
            status: status.to_string(),
            created_at: format_timestamp(wallet.created_at),
            updated_at: format_timestamp(wallet.updated_at),
        }),
    ))
}

#[utoipa::path(
    get,
    path = "/wallet/transactions",
    tag = "Wallet",
    params(ListWalletTransactionsQuery),
    responses(
        (status = 200, description = "Wallet transaction history", body = ListWalletTransactionsResponse),
        (status = 401, description = "Unauthorized", body = crate::error::ErrorResponse),
    ),
)]
pub async fn list_wallet_transactions(
    State(state): State<AppState>,
    AuthenticatedUser(claims): AuthenticatedUser,
    Query(query): Query<ListWalletTransactionsQuery>,
) -> Result<(StatusCode, Json<ListWalletTransactionsResponse>), AppError> {
    let resp = state
        .wallet_client
        .list_wallet_transactions(&claims.id, query.page, query.page_size)
        .await?;

    let transactions = resp
        .transactions
        .into_iter()
        .map(|tx| {
            let tx_type =
                match TransactionType::try_from(tx.r#type).unwrap_or(TransactionType::Unspecified) {
                    TransactionType::Deposit => "DEPOSIT",
                    TransactionType::OrderPayment => "ORDER_PAYMENT",
                    TransactionType::OrderRefund => "ORDER_REFUND",
                    TransactionType::SellerPayout => "SELLER_PAYOUT",
                    TransactionType::Withdrawal => "WITHDRAWAL",
                    TransactionType::ManualAdjustment => "MANUAL_ADJUSTMENT",
                    TransactionType::Unspecified => "UNSPECIFIED",
                };
            let direction = match TransactionDirection::try_from(tx.direction)
                .unwrap_or(TransactionDirection::Unspecified)
            {
                TransactionDirection::Credit => "CREDIT",
                TransactionDirection::Debit => "DEBIT",
                TransactionDirection::Unspecified => "UNSPECIFIED",
            };

            WalletTransactionResponse {
                id: tx.id,
                wallet_id: tx.wallet_id,
                user_id: tx.user_id,
                r#type: tx_type.to_string(),
                direction: direction.to_string(),
                amount: tx.amount,
                balance_after: tx.balance_after,
                reference_type: tx.reference_type,
                reference_id: tx.reference_id,
                description: tx.description,
                created_at: format_timestamp(tx.created_at),
            }
        })
        .collect();

    Ok((
        StatusCode::OK,
        Json(ListWalletTransactionsResponse {
            transactions,
            total_count: resp.total_count,
        }),
    ))
}

fn format_timestamp(ts: Option<prost_types::Timestamp>) -> Option<String> {
    ts.and_then(|t| DateTime::<Utc>::from_timestamp(t.seconds, t.nanos as u32))
        .map(|dt| dt.to_rfc3339())
}
