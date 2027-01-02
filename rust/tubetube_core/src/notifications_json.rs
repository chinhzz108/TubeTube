//! Zero-DOM streaming InnerTube JSON parser for YouTube Bell Notifications (`TTNF` v1).
//!
//! Supports both YouTube's Android full inbox (`/youtubei/v1/browse`, `FEnotifications_inbox`)
//! and Web/Android bell menu (`/youtubei/v1/notification/get_notification_menu`), plus
//! `/youtubei/v1/notification/get_unseen_count`.
//!
//! Built directly on `crate::json_scan::Scanner`: zero DOM allocation, zero regex backtracking,
//! strict byte/count caps, and O(N) iterative skipping on malformed or deeply nested payloads.

use std::collections::HashSet;

use crate::json_scan::Scanner;

pub const TTNF_MAGIC: &[u8; 4] = b"TTNF";
pub const FORMAT_VERSION: u8 = 1;

pub const FLAG_UNREAD: u8 = 1;
pub const FLAG_COMMENT: u8 = 2;
pub const FLAG_LIVE: u8 = 4;
pub const FLAG_HEART_OR_MENTION: u8 = 8;
pub const FLAG_RECOMMENDED: u8 = 16;
pub const FLAG_SHORTS: u8 = 32;

pub const MAX_NOTIFICATIONS: usize = 200;
const MAX_JSON_INPUT_BYTES: usize = 6 * 1024 * 1024;

#[derive(Debug, Clone, Default)]
pub struct BellNotification {
    pub id: String,
    pub message: String,
    pub sent_time: String,
    pub avatar_url: String,
    pub video_thumb_url: String,
    pub video_id: String,
    pub linked_comment_id: String,
    pub channel_id: String,
    pub hide_token: String,
    pub flags: u8,
}

#[derive(Debug, Clone, Default)]
pub struct ParsedNotificationsPage {
    pub items: Vec<BellNotification>,
    pub next_token: String,
    pub mark_seen_token: String,
}

/// Parses a YouTube InnerTube notifications response into compact `TTNF` v1 flat bytes:
/// `[4B "TTNF"][1B ver=1][nextToken: u32+bytes][markSeenToken: u32+bytes][u32 itemCount]`
/// per item: `[u8 flags][9x (u32+bytes): id, msg, sentTime, avatarUrl, thumbUrl, videoId, commentId, channelId, hideToken]`
pub fn parse_notifications_flat(json: &[u8]) -> Vec<u8> {
    let page = parse_notifications(json);
    let mut out = Vec::with_capacity(
        16 + page.next_token.len() + page.mark_seen_token.len() + page.items.len() * 192,
    );
    out.extend_from_slice(TTNF_MAGIC);
    out.push(FORMAT_VERSION);
    push_str(&mut out, &page.next_token);
    push_str(&mut out, &page.mark_seen_token);
    out.extend_from_slice(&(page.items.len() as u32).to_le_bytes());
    for item in &page.items {
        out.push(item.flags);
        push_str(&mut out, &item.id);
        push_str(&mut out, &item.message);
        push_str(&mut out, &item.sent_time);
        push_str(&mut out, &item.avatar_url);
        push_str(&mut out, &item.video_thumb_url);
        push_str(&mut out, &item.video_id);
        push_str(&mut out, &item.linked_comment_id);
        push_str(&mut out, &item.channel_id);
        push_str(&mut out, &item.hide_token);
    }
    out
}

pub fn parse_notifications(json: &[u8]) -> ParsedNotificationsPage {
    let json = if json.len() > MAX_JSON_INPUT_BYTES {
        &json[..MAX_JSON_INPUT_BYTES]
    } else {
        json
    };
    let mut page = ParsedNotificationsPage::default();
    let mut seen_ids: HashSet<String> = HashSet::new();
    let mut sc = Scanner::new(json);

    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let Some(key) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if !sc.consume(b':') {
                continue;
            }
            sc.skip_ws();
            match key {
                b"notificationRenderer" if sc.peek() == Some(b'{') => {
                    let obj_start = sc.i;
                    if sc.skip_value().is_some() {
                        if page.items.len() < MAX_NOTIFICATIONS {
                            if let Some(item) = parse_notification_renderer(&json[obj_start..sc.i]) {
                                let dedup = if !item.id.is_empty() {
                                    item.id.clone()
                                } else {
                                    format!("{}|{}|{}", item.video_id, item.sent_time, item.message)
                                };
                                if seen_ids.insert(dedup) {
                                    page.items.push(item);
                                }
                            }
                        }
                    }
                }
                b"continuationItemRenderer" | b"nextContinuationData" if sc.peek() == Some(b'{') => {
                    let obj_start = sc.i;
                    if sc.skip_value().is_some() && page.next_token.is_empty() {
                        let slice = &json[obj_start..sc.i];
                        if let Some(tok) = crate::json_scan::extract_json_string_field(slice, "token")
                            .or_else(|| crate::json_scan::extract_json_string_field(slice, "continuation"))
                        {
                            if !tok.is_empty() {
                                page.next_token = tok;
                            }
                        }
                    }
                }
                b"markAllNotificationsAsReadEndpoint"
                    if sc.peek() == Some(b'{') && page.mark_seen_token.is_empty() =>
                {
                    let obj_start = sc.i;
                    if sc.skip_value().is_some() {
                        if let Some(tok) = crate::json_scan::extract_json_string_field(
                            &json[obj_start..sc.i],
                            "serializedRecordNotificationInteractionsRequest",
                        ) {
                            if !tok.is_empty() {
                                page.mark_seen_token = tok;
                            }
                        }
                    }
                }
                _ => {}
            }
        } else {
            sc.i += 1;
        }
    }

    page
}

/// Extracts `unseenCount` (0..999) from `/youtubei/v1/notification/get_unseen_count`, or `-1` if absent.
pub fn parse_unseen_count(json: &[u8]) -> i32 {
    let json = if json.len() > 256 * 1024 {
        &json[..256 * 1024]
    } else {
        json
    };
    let mut sc = Scanner::new(json);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let Some(key) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if !sc.consume(b':') {
                continue;
            }
            sc.skip_ws();
            if key == b"unseenCount" {
                if let Some(Some(n)) = sc.read_i64_lenient() {
                    return n.clamp(0, 999) as i32;
                }
            } else if key == b"unseenCountText" && sc.peek() == Some(b'"') {
                if let Some(Some(text)) = sc.read_string_opt() {
                    let digits: String = text.chars().filter(|c| c.is_ascii_digit()).collect();
                    if let Ok(n) = digits.parse::<i32>() {
                        return n.clamp(0, 999);
                    }
                }
            }
        } else {
            sc.i += 1;
        }
    }
    -1
}

fn parse_notification_renderer(slice: &[u8]) -> Option<BellNotification> {
    let mut item = BellNotification::default();
    let mut read_flag: Option<bool> = None;
    let mut sc = Scanner::new(slice);
    sc.skip_ws();
    if !sc.consume(b'{') {
        return None;
    }

    loop {
        sc.skip_ws();
        if sc.consume(b'}') || sc.i >= sc.b.len() {
            break;
        }
        let key = sc.scan_string_raw()?;
        sc.skip_ws();
        if !sc.consume(b':') {
            return None;
        }
        sc.skip_ws();
        let val_start = sc.i;
        match key {
            b"notificationId" => {
                if let Some(Some(v)) = sc.read_string_opt() {
                    item.id = v;
                } else {
                    sc.skip_value()?;
                }
            }
            b"read" => {
                read_flag = sc.read_bool_opt()?;
            }
            b"shortMessage" => {
                sc.skip_value()?;
                item.message = extract_text_object(&slice[val_start..sc.i]);
            }
            b"sentTimeText" => {
                sc.skip_value()?;
                item.sent_time = extract_text_object(&slice[val_start..sc.i]);
            }
            b"thumbnail" => {
                sc.skip_value()?;
                item.avatar_url = normalize_url(&extract_last_thumbnail_url(&slice[val_start..sc.i]));
            }
            b"videoThumbnail" => {
                sc.skip_value()?;
                item.video_thumb_url =
                    normalize_url(&extract_last_thumbnail_url(&slice[val_start..sc.i]));
            }
            b"navigationEndpoint" => {
                sc.skip_value()?;
                parse_navigation_endpoint(&slice[val_start..sc.i], &mut item);
            }
            b"contextualMenu" | b"recordClickEndpoint" => {
                sc.skip_value()?;
                if item.hide_token.is_empty() {
                    if let Some(tok) = crate::json_scan::extract_json_string_field(
                        &slice[val_start..sc.i],
                        "serializedRecordNotificationInteractionsRequest",
                    ) {
                        item.hide_token = tok;
                    }
                }
            }
            _ => {
                sc.skip_value()?;
            }
        }
        sc.skip_ws();
        sc.consume(b',');
    }

    if item.message.is_empty() && item.video_id.is_empty() && item.channel_id.is_empty() {
        return None;
    }

    if item.id.is_empty() {
        item.id = format!("n_{:016x}", fnv1a_64(slice));
    }

    if read_flag == Some(false) {
        item.flags |= FLAG_UNREAD;
    }
    classify_notification_flags(&mut item);
    Some(item)
}

fn parse_navigation_endpoint(slice: &[u8], item: &mut BellNotification) {
    let mut sc = Scanner::new(slice);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let Some(key) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if !sc.consume(b':') {
                continue;
            }
            sc.skip_ws();
            if key == b"reelWatchEndpoint" {
                item.flags |= FLAG_SHORTS;
                continue;
            }
            if sc.peek() != Some(b'"') {
                continue;
            }
            match key {
                b"videoId" => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        if item.video_id.is_empty() && !v.is_empty() {
                            item.video_id = v;
                        }
                    }
                }
                b"linkedCommentId" | b"commentId" => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        if item.linked_comment_id.is_empty() && !v.is_empty() {
                            item.linked_comment_id = v;
                        }
                    }
                }
                b"browseId" => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        if item.channel_id.is_empty() && v.starts_with("UC") {
                            item.channel_id = v;
                        }
                    }
                }
                b"url" => {
                    if let Some(Some(url)) = sc.read_string_opt() {
                        if url.contains("/shorts/") {
                            item.flags |= FLAG_SHORTS;
                        }
                        if item.video_id.is_empty() {
                            if let Some(vid) = extract_query_param(&url, "v=") {
                                item.video_id = vid;
                            }
                        }
                        if item.linked_comment_id.is_empty() {
                            if let Some(lc) = extract_query_param(&url, "lc=") {
                                item.linked_comment_id = lc;
                            }
                        }
                    }
                }
                _ => {}
            }
        } else {
            sc.i += 1;
        }
    }
}

fn classify_notification_flags(item: &mut BellNotification) {
    if !item.linked_comment_id.is_empty() {
        item.flags |= FLAG_COMMENT;
    }
    let folded = crate::fold_vietnamese_ascii(&item.message);
    if folded.contains("replied")
        || folded.contains("commented")
        || folded.contains("comment")
        || folded.contains("mentioned")
        || folded.contains("hearted")
        || folded.contains("liked your")
        || folded.contains("tra loi")
        || folded.contains("binh luan")
        || folded.contains("nhac den")
        || folded.contains("tha tim")
        || folded.contains("thich binh luan")
        || folded.contains("nhan xet")
    {
        item.flags |= FLAG_COMMENT;
    }
    if folded.contains("hearted")
        || folded.contains("mentioned")
        || folded.contains("tha tim")
        || folded.contains("nhac den")
    {
        item.flags |= FLAG_HEART_OR_MENTION;
    }
    if folded.contains("is live")
        || folded.contains("live now")
        || folded.contains("streaming")
        || folded.contains("premiere")
        || folded.contains("dang phat truc tiep")
        || folded.contains("phat truc tiep")
        || folded.contains("cong chieu")
    {
        item.flags |= FLAG_LIVE;
    }
    if folded.contains("#shorts") || folded.contains("video ngan") {
        item.flags |= FLAG_SHORTS;
    }
    if item.flags & FLAG_COMMENT == 0
        && (folded.contains("de xuat")
            || folded.contains("danh cho ban")
            || folded.contains("vi ban da xem")
            || folded.contains("co the ban thich")
            || folded.contains("goi y cho ban")
            || folded.contains("thinh hanh")
            || folded.contains("kham pha")
            || folded.contains("ban da bo lo")
            || folded.contains("tong hop")
            || folded.contains("bai dang")
            || folded.contains("cong dong")
            || folded.contains("da chia se bai dang")
            || folded.contains("recommended")
            || folded.contains("for you")
            || folded.contains("because you watched")
            || folded.contains("you might like")
            || folded.contains("suggested for you")
            || folded.contains("trending")
            || folded.contains("you missed")
            || folded.contains("popular now")
            || folded.contains("shared a post")
            || folded.contains("community post")
            || folded.contains("digest"))
    {
        item.flags |= FLAG_RECOMMENDED;
    }
}

fn extract_query_param(url: &str, key_eq: &str) -> Option<String> {
    let bytes = url.as_bytes();
    let k = key_eq.as_bytes();
    let mut i = 0usize;
    while i + k.len() <= bytes.len() {
        if &bytes[i..i + k.len()] == k && (i == 0 || bytes[i - 1] == b'?' || bytes[i - 1] == b'&') {
            let start = i + k.len();
            let mut end = start;
            while end < bytes.len() && bytes[end] != b'&' && bytes[end] != b'#' {
                end += 1;
            }
            if end > start {
                return Some(url[start..end].to_string());
            }
        }
        i += 1;
    }
    None
}

fn extract_text_object(slice: &[u8]) -> String {
    let mut out = String::new();
    let mut sc = Scanner::new(slice);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let Some(key) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if !sc.consume(b':') {
                continue;
            }
            sc.skip_ws();
            if (key == b"simpleText" || key == b"text" || key == b"content")
                && sc.peek() == Some(b'"')
            {
                if let Some(Some(s)) = sc.read_string_opt() {
                    if key == b"simpleText" && out.is_empty() {
                        return s;
                    }
                    out.push_str(&s);
                }
            }
        } else {
            sc.i += 1;
        }
    }
    out
}

fn extract_last_thumbnail_url(slice: &[u8]) -> String {
    let mut last = String::new();
    let mut sc = Scanner::new(slice);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let Some(key) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if !sc.consume(b':') {
                continue;
            }
            sc.skip_ws();
            if key == b"url" && sc.peek() == Some(b'"') {
                if let Some(Some(u)) = sc.read_string_opt() {
                    if !u.is_empty() {
                        last = u;
                    }
                }
            }
        } else {
            sc.i += 1;
        }
    }
    last
}

fn normalize_url(u: &str) -> String {
    if u.starts_with("//") {
        format!("https:{}", u)
    } else {
        u.to_string()
    }
}

fn fnv1a_64(bytes: &[u8]) -> u64 {
    let mut h: u64 = 0xcbf2_9ce4_8422_2325;
    for &b in bytes {
        h ^= b as u64;
        h = h.wrapping_mul(0x0000_0100_0000_01b3);
    }
    h
}

fn push_str(out: &mut Vec<u8>, s: &str) {
    let b = s.as_bytes();
    out.extend_from_slice(&(b.len() as u32).to_le_bytes());
    out.extend_from_slice(b);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_comment_reply_upload_and_live_bell_notifications() {
        let json = r#"{
            "actions":[{"openPopupAction":{"popup":{"multiPageMenuRenderer":{"sections":[
                {"multiPageMenuNotificationSectionRenderer":{"items":[
                    {"notificationRenderer":{
                        "notificationId":"N_REPLY_1",
                        "read":false,
                        "shortMessage":{"simpleText":"Minh Anh đã trả lời bình luận của bạn: \"Quá hay!\""},
                        "sentTimeText":{"simpleText":"5 phút trước"},
                        "thumbnail":{"thumbnails":[{"url":"//yt3.ggpht.com/u1.jpg"}]},
                        "videoThumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/abc12345678/hqdefault.jpg"}]},
                        "navigationEndpoint":{
                            "commandMetadata":{"webCommandMetadata":{"url":"/watch?v=abc12345678&lc=UgzReply99"}},
                            "watchEndpoint":{"videoId":"abc12345678"}
                        },
                        "contextualMenu":{"menuRenderer":{"items":[
                            {"menuServiceItemRenderer":{"serviceEndpoint":{"recordNotificationInteractionsEndpoint":{
                                "serializedRecordNotificationInteractionsRequest":"HIDE_TOK_1"
                            }}}}
                        ]}}
                    }},
                    {"notificationRenderer":{
                        "notificationId":"N_UPLOAD_2",
                        "read":true,
                        "shortMessage":{"runs":[{"text":"TechVN "},{"text":"đã tải lên: Đánh giá CPU mới"}]},
                        "sentTimeText":{"simpleText":"2 giờ trước"},
                        "thumbnail":{"thumbnails":[{"url":"https://yt3.ggpht.com/ch1.jpg"}]},
                        "videoThumbnail":{"thumbnails":[{"url":"https://i.ytimg.com/vi/xyz98765432/hqdefault.jpg"}]},
                        "navigationEndpoint":{"watchEndpoint":{"videoId":"xyz98765432"}}
                    }},
                    {"notificationRenderer":{
                        "notificationId":"N_LIVE_3",
                        "read":false,
                        "shortMessage":{"simpleText":"MixiGaming đang phát trực tiếp: Talkshow cuối tuần"},
                        "sentTimeText":{"simpleText":"1 phút trước"},
                        "thumbnail":{"thumbnails":[{"url":"https://yt3.ggpht.com/live.jpg"}]},
                        "navigationEndpoint":{"watchEndpoint":{"videoId":"live1234567"}}
                    }},
                    {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NOTIF_NEXT_PAGE"}}}}
                ]}}
            ]}}}}]
        }"#.as_bytes();

        let page = parse_notifications(json);
        assert_eq!(page.next_token, "NOTIF_NEXT_PAGE");
        assert_eq!(page.items.len(), 3);

        let reply = &page.items[0];
        assert_eq!(reply.id, "N_REPLY_1");
        assert!(reply.flags & FLAG_UNREAD != 0);
        assert!(reply.flags & FLAG_COMMENT != 0);
        assert_eq!(reply.video_id, "abc12345678");
        assert_eq!(reply.linked_comment_id, "UgzReply99");
        assert_eq!(reply.avatar_url, "https://yt3.ggpht.com/u1.jpg");
        assert_eq!(reply.hide_token, "HIDE_TOK_1");

        let upload = &page.items[1];
        assert_eq!(upload.id, "N_UPLOAD_2");
        assert_eq!(upload.flags & FLAG_UNREAD, 0);
        assert_eq!(upload.flags & FLAG_COMMENT, 0);
        assert_eq!(upload.message, "TechVN đã tải lên: Đánh giá CPU mới");
        assert_eq!(upload.video_id, "xyz98765432");

        let live = &page.items[2];
        assert!(live.flags & FLAG_UNREAD != 0);
        assert!(live.flags & FLAG_LIVE != 0);
        assert_eq!(live.video_id, "live1234567");

        let flat = parse_notifications_flat(json);
        assert_eq!(&flat[0..4], TTNF_MAGIC);
        assert_eq!(flat[4], FORMAT_VERSION);
    }

    #[test]
    fn parses_unseen_count_from_int_and_text() {
        assert_eq!(
            parse_unseen_count(br#"{"actions":[{"updateUnseenCountAction":{"unseenCount":7}}]}"#),
            7
        );
        assert_eq!(
            parse_unseen_count(br#"{"unseenCountText":"9+"}"#),
            9
        );
        assert_eq!(parse_unseen_count(br#"{"ok":true}"#), -1);
    }

    #[test]
    fn ignores_non_mark_seen_record_interactions_endpoint() {
        let json = br#"{
            "recordNotificationInteractionsEndpoint": {
                "serializedRecordNotificationInteractionsRequest": "DANGEROUS_DISMISS_TOKEN"
            },
            "notificationRenderer": {
                "notificationId": "N1",
                "shortMessage": { "simpleText": "Hello" },
                "navigationEndpoint": { "watchEndpoint": { "videoId": "vid12345678" } }
            }
        }"#;
        let page = parse_notifications(json);
        assert_eq!(page.mark_seen_token, "");

        let with_mark_all = br#"{
            "markAllNotificationsAsReadEndpoint": {
                "serializedRecordNotificationInteractionsRequest": "SAFE_MARK_ALL_SEEN"
            },
            "notificationRenderer": {
                "notificationId": "N2",
                "shortMessage": { "simpleText": "Hi" }
            }
        }"#;
        assert_eq!(parse_notifications(with_mark_all).mark_seen_token, "SAFE_MARK_ALL_SEEN");
    }

    #[test]
    fn soak_malformed_and_deep_notifications_json_never_panics() {
        let cases: &[&[u8]] = &[
            b"",
            b"{",
            br#"{"notificationRenderer":{"shortMessage":{"simpleText":"unterminated"#,
            br#"{"notificationRenderer":{"read":123,"navigationEndpoint":{"url":"/watch?v=abc&lc="#,
            b"\xFF\xFE\x00\"notificationRenderer\":{",
        ];
        for c in cases {
            let _ = parse_notifications_flat(c);
            let _ = parse_unseen_count(c);
        }
        let mut deep = Vec::with_capacity(4096);
        deep.extend(std::iter::repeat(b'{').take(2_000));
        deep.extend_from_slice(br#""notificationId":"ok""#);
        deep.extend(std::iter::repeat(b'}').take(2_000));
        let _ = parse_notifications_flat(&deep);
    }

    #[test]
    fn flags_recommended_spam_and_shorts_notifications() {
        let json = r#"{
            "items":[
                {"notificationRenderer":{
                    "notificationId":"REC_1",
                    "read":false,
                    "shortMessage":{"simpleText":"Đề xuất cho bạn: Top 10 bàn thắng đẹp"},
                    "sentTimeText":{"simpleText":"10 phút trước"},
                    "navigationEndpoint":{"watchEndpoint":{"videoId":"rec12345678"}}
                }},
                {"notificationRenderer":{
                    "notificationId":"SHORTS_1",
                    "read":false,
                    "shortMessage":{"simpleText":"Kênh A đã tải lên: Mẹo hay"},
                    "sentTimeText":{"simpleText":"5 phút trước"},
                    "navigationEndpoint":{"reelWatchEndpoint":{"videoId":"sht12345678"}}
                }},
                {"notificationRenderer":{
                    "notificationId":"CMT_1",
                    "read":false,
                    "shortMessage":{"simpleText":"An đã trả lời bình luận của bạn về bài đăng này"},
                    "sentTimeText":{"simpleText":"2 phút trước"},
                    "navigationEndpoint":{"watchEndpoint":{"videoId":"cmt12345678"}}
                }}
            ]
        }"#.as_bytes();
        let page = parse_notifications(json);
        assert_eq!(page.items.len(), 3);
        assert_ne!(page.items[0].flags & FLAG_RECOMMENDED, 0);
        assert_eq!(page.items[0].flags & FLAG_COMMENT, 0);
        assert_ne!(page.items[1].flags & FLAG_SHORTS, 0);
        assert_ne!(page.items[2].flags & FLAG_COMMENT, 0);
        assert_eq!(page.items[2].flags & FLAG_RECOMMENDED, 0);
    }
}
