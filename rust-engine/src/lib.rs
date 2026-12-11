#![forbid(unsafe_code)]

//! ETUZA HUB Rust engine foundation.
//! This milestone validates public Telegram post links only. It does not
//! authenticate to Telegram or download/stream media yet.

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PublicTelegramPost {
    /// Public channel/group username, without '@'.
    pub username: String,
    /// Telegram message identifier.
    pub message_id: u64,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum LinkError {
    UnsupportedScheme,
    UnsupportedHost,
    PrivateOrInviteLink,
    InvalidPath,
    InvalidUsername,
    InvalidMessageId,
}

/// Parse a public Telegram post URL.
///
/// Accepted: https://t.me/channel_name/123,
/// https://t.me/s/channel_name/123, and telegram.me equivalents.
/// Private invite links and /c/ private-channel links are rejected.
pub fn parse_public_post_url(input: &str) -> Result<PublicTelegramPost, LinkError> {
    let trimmed = input.trim();
    let without_scheme = if let Some(rest) = trimmed.strip_prefix("https://") {
        rest
    } else if let Some(rest) = trimmed.strip_prefix("http://") {
        rest
    } else {
        return Err(LinkError::UnsupportedScheme);
    };

    let (authority, path_and_query) = without_scheme
        .split_once('/')
        .ok_or(LinkError::InvalidPath)?;

    let host = authority.split(':').next().unwrap_or(authority).to_ascii_lowercase();
    if host != "t.me" && host != "www.t.me" && host != "telegram.me" && host != "www.telegram.me" {
        return Err(LinkError::UnsupportedHost);
    }

    let path = path_and_query.split(['?', '#']).next().unwrap_or("");
    let mut parts = path.split('/').filter(|part| !part.is_empty());
    let first = parts.next().ok_or(LinkError::InvalidPath)?;

    if first == "+" || first == "joinchat" || first == "c" {
        return Err(LinkError::PrivateOrInviteLink);
    }

    let username = if first == "s" {
        parts.next().ok_or(LinkError::InvalidPath)?
    } else {
        first
    };
    let message_id_text = parts.next().ok_or(LinkError::InvalidPath)?;

    if parts.next().is_some() {
        return Err(LinkError::InvalidPath);
    }
    if username.is_empty()
        || username.len() > 32
        || !username.chars().all(|ch| ch.is_ascii_alphanumeric() || ch == '_')
    {
        return Err(LinkError::InvalidUsername);
    }

    let message_id = message_id_text
        .parse::<u64>()
        .ok()
        .filter(|id| *id > 0)
        .ok_or(LinkError::InvalidMessageId)?;

    Ok(PublicTelegramPost { username: username.to_string(), message_id })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_standard_public_post() {
        let parsed = parse_public_post_url("https://t.me/etuza_channel/42").unwrap();
        assert_eq!(parsed, PublicTelegramPost { username: "etuza_channel".into(), message_id: 42 });
    }

    #[test]
    fn parses_web_preview_link() {
        let parsed = parse_public_post_url("https://t.me/s/etuza_channel/77?single").unwrap();
        assert_eq!(parsed.username, "etuza_channel");
        assert_eq!(parsed.message_id, 77);
    }

    #[test]
    fn accepts_telegram_me_domain() {
        let parsed = parse_public_post_url("https://telegram.me/channel/5").unwrap();
        assert_eq!(parsed.message_id, 5);
    }

    #[test]
    fn rejects_private_channel_link() {
        assert_eq!(parse_public_post_url("https://t.me/c/123456/9"), Err(LinkError::PrivateOrInviteLink));
    }

    #[test]
    fn rejects_invite_link() {
        assert_eq!(parse_public_post_url("https://t.me/+AbCdEf"), Err(LinkError::PrivateOrInviteLink));
    }

    #[test]
    fn rejects_non_telegram_host() {
        assert_eq!(parse_public_post_url("https://example.com/channel/9"), Err(LinkError::UnsupportedHost));
    }
}
