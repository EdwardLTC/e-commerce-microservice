use redis::{AsyncCommands, Script};

use crate::error::AppError;
use crate::state::{AppState, LoginSession};

pub enum RotationResult {
    Rotated,
    Invalid,
    Reused,
    Collision,
}

pub async fn get_session(
    state: &AppState,
    session_id: &str,
) -> Result<Option<LoginSession>, AppError> {
    let mut conn = state
        .redis_client
        .get_multiplexed_async_connection()
        .await
        .map_err(redis_error)?;
    let json: Option<String> = conn
        .get(session_key(session_id))
        .await
        .map_err(redis_error)?;

    json.map(|value| {
        serde_json::from_str(&value)
            .map_err(|error| AppError::Internal(format!("Invalid authentication session: {error}")))
    })
    .transpose()
}

pub async fn find_refresh_session(
    state: &AppState,
    refresh_hash: &str,
) -> Result<Option<(String, bool)>, AppError> {
    let mut conn = state
        .redis_client
        .get_multiplexed_async_connection()
        .await
        .map_err(redis_error)?;
    let active_session_id: Option<String> = conn
        .get(refresh_key(refresh_hash))
        .await
        .map_err(redis_error)?;
    if let Some(session_id) = active_session_id {
        return Ok(Some((session_id, false)));
    }

    let used_session_id: Option<String> = conn
        .get(used_refresh_key(refresh_hash))
        .await
        .map_err(redis_error)?;
    Ok(used_session_id.map(|session_id| (session_id, true)))
}

pub async fn create_session(
    state: &AppState,
    session: &LoginSession,
    ttl_seconds: u64,
) -> Result<(), AppError> {
    let session_json = serde_json::to_string(session)
        .map_err(|error| AppError::Internal(format!("Failed to serialize session: {error}")))?;
    let session_key = session_key(&session.session_id);
    let users_sessions_key = user_sessions_key(&session.user_id);
    let script = Script::new(
        r#"
        redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
        redis.call('SET', KEYS[2], ARGV[3], 'EX', ARGV[2])
        redis.call('SADD', KEYS[3], KEYS[1])
        redis.call('EXPIRE', KEYS[3], ARGV[2])
        return 1
        "#,
    );
    let mut conn = state
        .redis_client
        .get_multiplexed_async_connection()
        .await
        .map_err(redis_error)?;
    let _: i32 = script
        .key(session_key)
        .key(refresh_key(&session.refresh_token_hash))
        .key(users_sessions_key)
        .arg(session_json)
        .arg(ttl_seconds)
        .arg(&session.session_id)
        .invoke_async(&mut conn)
        .await
        .map_err(redis_error)?;
    Ok(())
}

pub async fn rotate_refresh_token(
    state: &AppState,
    session: &LoginSession,
    old_hash: &str,
    new_hash: &str,
) -> Result<RotationResult, AppError> {
    let session_json = serde_json::to_string(session)
        .map_err(|error| AppError::Internal(format!("Failed to serialize session: {error}")))?;
    let session_key = session_key(&session.session_id);
    let script = Script::new(
        r#"
        local session_json = redis.call('GET', KEYS[1])
        if not session_json then return 0 end
        local ttl = redis.call('TTL', KEYS[1])
        if ttl <= 0 then return 0 end
        local current_session = cjson.decode(session_json)
        if redis.call('GET', KEYS[2]) ~= ARGV[1] then
            if redis.call('GET', KEYS[4]) == ARGV[1] then
                redis.call('DEL', 'auth:refresh:' .. current_session.refresh_token_hash)
                redis.call('DEL', KEYS[1])
                redis.call('SREM', KEYS[5], KEYS[1])
                return -2
            end
            return 0
        end
        if current_session.status ~= 'active' or current_session.refresh_token_hash ~= ARGV[2] then
            return 0
        end
        local created = redis.call('SET', KEYS[3], ARGV[1], 'EX', ttl, 'NX')
        if not created then return -1 end
        redis.call('SET', KEYS[1], ARGV[3], 'EX', ttl)
        redis.call('DEL', KEYS[2])
        redis.call('SET', KEYS[4], ARGV[1], 'EX', ttl)
        return 1
        "#,
    );
    let mut conn = state
        .redis_client
        .get_multiplexed_async_connection()
        .await
        .map_err(redis_error)?;
    let result: i32 = script
        .key(session_key)
        .key(refresh_key(old_hash))
        .key(refresh_key(new_hash))
        .key(used_refresh_key(old_hash))
        .key(user_sessions_key(&session.user_id))
        .arg(&session.session_id)
        .arg(old_hash)
        .arg(session_json)
        .invoke_async(&mut conn)
        .await
        .map_err(redis_error)?;

    match result {
        1 => Ok(RotationResult::Rotated),
        -1 => Ok(RotationResult::Collision),
        -2 => Ok(RotationResult::Reused),
        _ => Ok(RotationResult::Invalid),
    }
}

pub async fn delete_session(state: &AppState, session_id: &str) -> Result<(), AppError> {
    let script = Script::new(
        r#"
        local session_json = redis.call('GET', KEYS[1])
        if session_json then
            local session = cjson.decode(session_json)
            redis.call('DEL', 'auth:refresh:' .. session.refresh_token_hash)
            redis.call('SREM', KEYS[2], KEYS[1])
        end
        redis.call('DEL', KEYS[1])
        return 1
        "#,
    );
    let mut conn = state
        .redis_client
        .get_multiplexed_async_connection()
        .await
        .map_err(redis_error)?;
    let _: i32 = script
        .key(session_key(session_id))
        .key(user_sessions_key_for_session(state, session_id).await?)
        .invoke_async(&mut conn)
        .await
        .map_err(redis_error)?;
    Ok(())
}

async fn user_sessions_key_for_session(
    state: &AppState,
    session_id: &str,
) -> Result<String, AppError> {
    Ok(get_session(state, session_id)
        .await?
        .map(|session| user_sessions_key(&session.user_id))
        .unwrap_or_else(|| user_sessions_key("unknown")))
}

pub async fn invalidate_user_sessions(state: &AppState, user_id: &str) -> Result<(), AppError> {
    let script = Script::new(
        r#"
        local sessions = redis.call('SMEMBERS', KEYS[1])
        for _, session_key in ipairs(sessions) do
            local session_json = redis.call('GET', session_key)
            if session_json then
                local session = cjson.decode(session_json)
                redis.call('DEL', 'auth:refresh:' .. session.refresh_token_hash)
                redis.call('DEL', session_key)
            end
        end
        redis.call('DEL', KEYS[1])
        return #sessions
        "#,
    );
    let mut conn = state
        .redis_client
        .get_multiplexed_async_connection()
        .await
        .map_err(redis_error)?;
    let _: i32 = script
        .key(user_sessions_key(user_id))
        .invoke_async(&mut conn)
        .await
        .map_err(redis_error)?;
    Ok(())
}

fn session_key(session_id: &str) -> String {
    format!("auth:session:{session_id}")
}

fn refresh_key(refresh_hash: &str) -> String {
    format!("auth:refresh:{refresh_hash}")
}

fn used_refresh_key(refresh_hash: &str) -> String {
    format!("auth:refresh:used:{refresh_hash}")
}

fn user_sessions_key(user_id: &str) -> String {
    format!("user:sessions:{user_id}")
}

fn redis_error(error: redis::RedisError) -> AppError {
    AppError::Internal(format!("Authentication session storage error: {error}"))
}
