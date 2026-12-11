#![forbid(unsafe_code)]

//! ETUZA HUB Rust engine foundation.
//!
//! The public-preview parser works without a Telegram user login. The Android
//! client can fetch the public Telegram embed HTML over the user's connection,
//! then pass the HTML into this crate for structured metadata extraction.
//! Telegram does not expose every attachment as a browser-playable URL; those
//! cases are reported as unsupported instead of inventing a download URL.

use scraper::{Html, Selector};

/// JNI entry point used by the Android Java client. Returns a JSON object
/// describing a parsed public Telegram post, or an error field.
#[no_mangle]
pub extern "system" fn Java_com_etuza_hub_TelegramRust_parsePublicPostUrl(
    mut env: jni::JNIEnv,
    _class: jni::objects::JClass,
    input: jni::objects::JString,
) -> jni::sys::jstring {
    let input_text: String = match env.get_string(&input) {
        Ok(value) => value.into(),
        Err(_) => return env.new_string(r#"{"ok":false,"error":"invalid_input"}"#)
            .expect("JNI string allocation failed")
            .into_raw(),
    };

    let result = match parse_public_post_url(&input_text) {
        Ok(post) => serde_json::json!({
            "ok": true,
            "username": post.username,
            "messageId": post.message_id,
            "embedUrl": public_embed_url(&post)
        }),
        Err(error) => serde_json::json!({
            "ok": false,
            "error": format!("{:?}", error)
        }),
    };

    env.new_string(result.to_string())
        .expect("JNI string allocation failed")
        .into_raw()
}


#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PublicTelegramPost {
    pub username: String,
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

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum MediaKind {
    Video,
    Photo,
    Document,
    Text,
    Unknown,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct TelegramPostPreview {
    pub username: String,
    pub message_id: u64,
    pub caption: String,
    pub media_kind: MediaKind,
    pub thumbnail_url: Option<String>,
    /// Present only when the public embed HTML exposes a browser-playable URL.
    pub playable_url: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum PreviewError {
    InvalidHtmlSelector,
    PostNotFound,
}

/// Parse a public Telegram post URL.
///
/// Accepted: https://t.me/channel_name/123,
/// https://t.me/s/channel_name/123, and telegram.me equivalents.
/// Private invite links and /c/ links are rejected.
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

/// Build Telegram's public single-post embed URL. No account login is needed
/// to request public channel previews.
pub fn public_embed_url(post: &PublicTelegramPost) -> String {
    format!("https://t.me/{}/{}?embed=1&mode=tme", post.username, post.message_id)
}

/// Parse a Telegram public embed HTML document.
///
/// This intentionally returns playable_url only if a video source URL is
/// actually present in the HTML. A thumbnail or "VIEW IN TELEGRAM" link is
/// not treated as a playable media URL.
pub fn parse_public_embed_html(
    post: &PublicTelegramPost,
    html: &str,
) -> Result<TelegramPostPreview, PreviewError> {
    let document = Html::parse_document(html);
    let post_selector = Selector::parse(".tgme_widget_message").map_err(|_| PreviewError::InvalidHtmlSelector)?;
    let caption_selector = Selector::parse(".tgme_widget_message_text").map_err(|_| PreviewError::InvalidHtmlSelector)?;
    let video_selector = Selector::parse("video").map_err(|_| PreviewError::InvalidHtmlSelector)?;
    let source_selector = Selector::parse("video source, video[src]").map_err(|_| PreviewError::InvalidHtmlSelector)?;
    let photo_selector = Selector::parse(".tgme_widget_message_photo_wrap").map_err(|_| PreviewError::InvalidHtmlSelector)?;
    let document_selector = Selector::parse(".tgme_widget_message_document").map_err(|_| PreviewError::InvalidHtmlSelector)?;

    let target = format!("{}/{}", post.username, post.message_id);
    let message = document
        .select(&post_selector)
        .find(|element| element.value().attr("data-post") == Some(target.as_str()))
        .ok_or(PreviewError::PostNotFound)?;

    let caption = message
        .select(&caption_selector)
        .next()
        .map(|element| element.text().collect::<Vec<_>>().join(" ").trim().to_string())
        .unwrap_or_default();

    let video = message.select(&video_selector).next();
    let photo = message.select(&photo_selector).next();
    let document_node = message.select(&document_selector).next();

    let (media_kind, thumbnail_url, playable_url) = if let Some(video) = video {
        let playable = message
            .select(&source_selector)
            .next()
            .and_then(|element| element.value().attr("src"))
            .or_else(|| video.value().attr("src"))
            .map(str::to_string);
        let poster = video.value().attr("poster").map(str::to_string);
        (MediaKind::Video, poster, playable)
    } else if let Some(photo) = photo {
        let style = photo.value().attr("style").unwrap_or_default();
        let thumb = style
            .split("url(")
            .nth(1)
            .and_then(|value| value.split(')').next())
            .map(|value| value.trim_matches(['"', '\'']).to_string());
        (MediaKind::Photo, thumb, None)
    } else if document_node.is_some() {
        (MediaKind::Document, None, None)
    } else if caption.is_empty() {
        (MediaKind::Unknown, None, None)
    } else {
        (MediaKind::Text, None, None)
    };

    Ok(TelegramPostPreview {
        username: post.username.clone(),
        message_id: post.message_id,
        caption,
        media_kind,
        thumbnail_url,
        playable_url,
    })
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
    fn builds_embed_url() {
        let post = PublicTelegramPost { username: "channel".into(), message_id: 9 };
        assert_eq!(public_embed_url(&post), "https://t.me/channel/9?embed=1&mode=tme");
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
    fn parses_video_embed_only_when_source_exists() {
        let post = PublicTelegramPost { username: "channel".into(), message_id: 12 };
        let html = r#"
          <div class="tgme_widget_message" data-post="channel/12">
            <div class="tgme_widget_message_text">A test clip</div>
            <video poster="https://cdn.example/thumb.jpg">
              <source src="https://cdn.example/video.mp4" type="video/mp4">
            </video>
          </div>
        "#;
        let preview = parse_public_embed_html(&post, html).unwrap();
        assert_eq!(preview.media_kind, MediaKind::Video);
        assert_eq!(preview.caption, "A test clip");
        assert_eq!(preview.playable_url.as_deref(), Some("https://cdn.example/video.mp4"));
        assert_eq!(preview.thumbnail_url.as_deref(), Some("https://cdn.example/thumb.jpg"));
    }

    #[test]
    fn does_not_invent_playable_url_for_video_without_source() {
        let post = PublicTelegramPost { username: "channel".into(), message_id: 13 };
        let html = r#"
          <div class="tgme_widget_message" data-post="channel/13">
            <video poster="https://cdn.example/thumb.jpg"></video>
          </div>
        "#;
        let preview = parse_public_embed_html(&post, html).unwrap();
        assert_eq!(preview.media_kind, MediaKind::Video);
        assert_eq!(preview.playable_url, None);
    }
}
