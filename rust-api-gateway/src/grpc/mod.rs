// gRPC clients for communicating with microservices
pub mod inventory_client;
pub mod order_client;
pub mod product_client;
pub mod user_client;
pub mod wallet_client;

/// Macro that wraps a gRPC call with automatic reconnect-and-retry on transient failures.
///
/// The `call` expression references the client variable declared in the init block.
/// It is evaluated twice (once for the initial call, once for the retry after reconnect).
/// Use `request.clone()` in the call expression so the retry can reuse the request.
///
/// # Usage
/// ```ignore
/// let result = grpc_call_with_retry!({
///     let mut client = self.get_client().await?,
///     client.get_order(tonic::Request::new(request.clone())).await,
///     client = self.connect().await?,
///     "Order"
/// });
/// ```

#[macro_export]
macro_rules! grpc_call_with_retry {
    ({
        $init_stmt:stmt,
        $call_expr:expr,
        $reconnect_stmt:stmt,
        $service_name:expr
    }) => {{
        $init_stmt
        match $call_expr {
            Ok(__resp) => Ok(__resp),

            Err(__status) => {
                if matches!(__status.code(), tonic::Code::Unavailable) {
                    ::tracing::warn!(
                        service = $service_name,
                        grpc_code = ?__status.code(),
                        details = %__status.message(),
                        "Downstream gRPC service unavailable, attempting reconnect and retry"
                    );

                    $reconnect_stmt

                    match $call_expr {
                        Ok(__resp) => Ok(__resp),
                        Err(__e) => {
                            let source = std::error::Error::source(&__e)
                                .map(|s| s.to_string())
                                .unwrap_or_default();
                            ::tracing::error!(
                                service = $service_name,
                                grpc_code = ?__e.code(),
                                details = %__e.message(),
                                source = %source,
                                "Downstream gRPC call failed after reconnect"
                            );
                            Err($crate::error::AppError::from_grpc($service_name, __e))
                        }
                    }
                } else {
                    let source = std::error::Error::source(&__status)
                        .map(|s| s.to_string())
                        .unwrap_or_default();
                    ::tracing::error!(
                        service = $service_name,
                        grpc_code = ?__status.code(),
                        details = %__status.message(),
                        source = %source,
                        "Downstream gRPC call failed"
                    );
                    Err($crate::error::AppError::from_grpc($service_name, __status))
                }
            }
        }
    }};
    }
