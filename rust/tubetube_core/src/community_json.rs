//! Zero-DOM streaming InnerTube JSON parsers for:
//! 1. Comments Sort tokens (`Top` / `Newest`) + Full Comments Page + Pinned/Heart Badges (`TTCM` v1)
//! 2. Channel Community Posts (`backstagePostRenderer` / `sharedPostRenderer`) (`TTCP` v1)
//!
//! Built directly on `crate::json_scan::Scanner`: zero DOM allocation, zero regex backtracking,
//! and O(N) iterative value skipping on large YouTube responses (200KB–1MB+).

use std::collections::HashMap;

use crate::json_scan::Scanner;

pub const TTCM_MAGIC: &[u8; 4] = b"TTCM";
pub const TTCP_MAGIC: &[u8; 4] = b"TTCP";
pub const FORMAT_VERSION: u8 = 1;

pub const BADGE_PINNED: u8 = 1;
pub const BADGE_HEARTED: u8 = 2;
pub const MAX_PARSED_COMMENTS: usize = 2_000;
pub const MAX_PARSED_POSTS: usize = 500;
const MAX_JSON_INPUT_BYTES: usize = 8 * 1024 * 1024;

#[derive(Debug, Clone, Default)]
pub struct ParsedComment {
    pub id: String,
    pub message: String,
    pub author_name: String,
    pub author_photo: String,
    pub published_date: String,
    pub like_count: String,
    pub reply_count: String,
    pub flags: u8,
}

#[derive(Debug, Clone, Default)]
pub struct CommunityPost {
    pub post_id: String,
    pub author: String,
    pub avatar_url: String,
    pub published_time: String,
    pub content: String,
    pub image_url: String,
    pub poll_text: String,
    pub like_count: String,
    pub comment_count: String,
}

// ============================================================================
// 1. Comment Sort Tokens (`sortFilterSubMenuRenderer` -> [topToken, newestToken])
// ============================================================================

/// Extracts `[topToken, newestToken]` from an InnerTube `/next` JSON payload without DOM or regex.
/// Packs as `[u32 len1][bytes1][u32 len2][bytes2]`.
pub fn extract_comment_sort_tokens_flat(json: &[u8]) -> Vec<u8> {
    let (top, newest) = extract_comment_sort_tokens(json);
    let mut out = Vec::with_capacity(8 + top.len() + newest.len());
    push_str(&mut out, &top);
    push_str(&mut out, &newest);
    out
}

pub fn extract_comment_sort_tokens(json: &[u8]) -> (String, String) {
    let mut sc = Scanner::new(json);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let Some(raw) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if sc.consume(b':') && raw == b"sortFilterSubMenuRenderer" {
                sc.skip_ws();
                let start = sc.i;
                if sc.skip_value().is_some() {
                    let tokens = collect_sort_tokens(&json[start..sc.i]);
                    let t0 = tokens.first().cloned().unwrap_or_default();
                    let t1 = tokens.get(1).cloned().unwrap_or_default();
                    return (t0, t1);
                }
            }
        } else {
            sc.i += 1;
        }
    }
    (String::new(), String::new())
}

fn collect_sort_tokens(slice: &[u8]) -> Vec<String> {
    let mut tokens = Vec::with_capacity(2);
    let mut sc = Scanner::new(slice);
    while sc.i < sc.b.len() && tokens.len() < 2 {
        if sc.b[sc.i] == b'"' {
            let Some(raw) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if sc.consume(b':') {
                sc.skip_ws();
                if raw == b"token" && sc.peek() == Some(b'"') {
                    if let Some(Some(tok)) = sc.read_string_opt() {
                        if !tok.is_empty() && !tokens.contains(&tok) {
                            tokens.push(tok);
                        }
                    }
                }
            }
        } else {
            sc.i += 1;
        }
    }
    tokens
}

// ============================================================================
// 2. Zero-DOM Comments Page + Pinned/Creator-Heart Badges (`TTCM` v1)
// ============================================================================

/// Zero-DOM single-pass parser for YouTube comments JSON (`/youtubei/v1/next`).
/// Supports both modern `frameworkUpdates.entityBatchUpdate` (`commentEntityPayload`) and legacy
/// `commentRenderer`, preserving exact server order and extracting Pinned + Creator Heart badges.
///
/// Wire format `TTCM` v1:
/// `[4B "TTCM"][1B ver=1][nextToken: u32+bytes][u32 itemCount]`
/// per item: `[u8 flags][7x (u32+bytes): id, msg, author, photo, date, likes, replies]`
/// `[u32 extraBadgeCount]` per badge: `[id: u32+bytes][u8 flags]`
pub fn parse_comments_page_flat(json: &[u8]) -> Vec<u8> {
    let json = if json.len() > MAX_JSON_INPUT_BYTES {
        &json[..MAX_JSON_INPUT_BYTES]
    } else {
        json
    };
    let mut entity_comments: HashMap<String, ParsedComment> = HashMap::new();
    let mut toolbar_hearts: HashMap<String, bool> = HashMap::new();
    let mut thread_order: Vec<ThreadRef> = Vec::new();
    let mut legacy_items: Vec<ParsedComment> = Vec::new();
    let mut next_token = String::new();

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
                b"mutations" if sc.peek() == Some(b'[') => {
                    parse_mutations_array(&mut sc, &mut entity_comments, &mut toolbar_hearts);
                }
                b"commentThreadRenderer" if sc.peek() == Some(b'{') => {
                    let obj_start = sc.i;
                    if sc.skip_value().is_some() {
                        let obj_slice = &json[obj_start..sc.i];
                        parse_thread_renderer(obj_slice, &mut thread_order, &mut legacy_items);
                    }
                }
                b"continuationItemRenderer" if sc.peek() == Some(b'{') => {
                    let obj_start = sc.i;
                    if sc.skip_value().is_some() {
                        if let Some(tok) =
                            crate::json_scan::extract_json_string_field(&json[obj_start..sc.i], "token")
                        {
                            if !tok.is_empty() {
                                next_token = tok;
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

    let mut items: Vec<ParsedComment> = Vec::with_capacity(thread_order.len().max(legacy_items.len()));
    let mut extra_badges: HashMap<String, u8> = HashMap::new();

    if !thread_order.is_empty() {
        for tref in thread_order {
            let mut flags = tref.flags;
            if !tref.toolbar_key.is_empty() && *toolbar_hearts.get(&tref.toolbar_key).unwrap_or(&false)
            {
                flags |= BADGE_HEARTED;
            }
            if let Some(mut c) = entity_comments.remove(&tref.comment_key) {
                c.flags |= flags;
                if c.flags != 0 && !c.id.is_empty() {
                    *extra_badges.entry(c.id.clone()).or_insert(0) |= c.flags;
                }
                items.push(c);
            } else if !tref.comment_id.is_empty() && flags != 0 {
                *extra_badges.entry(tref.comment_id).or_insert(0) |= flags;
            }
        }
    }
    for c in legacy_items {
        if c.flags != 0 && !c.id.is_empty() {
            *extra_badges.entry(c.id.clone()).or_insert(0) |= c.flags;
        }
        items.push(c);
    }
    // Include any remaining entity badges even if thread order used another container shape
    for (_, c) in entity_comments {
        if c.flags != 0 && !c.id.is_empty() {
            *extra_badges.entry(c.id).or_insert(0) |= c.flags;
        }
    }

    if items.len() > MAX_PARSED_COMMENTS {
        items.truncate(MAX_PARSED_COMMENTS);
    }
    let cap = 64usize
        .saturating_add(items.len().saturating_mul(128))
        .saturating_add(extra_badges.len().min(MAX_PARSED_COMMENTS).saturating_mul(32));
    let mut out = Vec::with_capacity(cap);
    out.extend_from_slice(TTCM_MAGIC);
    out.push(FORMAT_VERSION);
    push_str(&mut out, &next_token);
    out.extend_from_slice(&(items.len() as u32).to_le_bytes());
    for c in &items {
        out.push(c.flags);
        push_str(&mut out, &c.id);
        push_str(&mut out, &c.message);
        push_str(&mut out, &c.author_name);
        push_str(&mut out, &c.author_photo);
        push_str(&mut out, &c.published_date);
        push_str(&mut out, &c.like_count);
        push_str(&mut out, &c.reply_count);
    }
    out.extend_from_slice(&(extra_badges.len() as u32).to_le_bytes());
    for (id, fl) in &extra_badges {
        push_str(&mut out, id);
        out.push(*fl);
    }
    out
}

struct ThreadRef {
    comment_key: String,
    comment_id: String,
    toolbar_key: String,
    flags: u8,
}

fn parse_mutations_array(
    sc: &mut Scanner,
    entity_comments: &mut HashMap<String, ParsedComment>,
    toolbar_hearts: &mut HashMap<String, bool>,
) {
    if !sc.consume(b'[') {
        return;
    }
    loop {
        sc.skip_ws();
        if sc.consume(b']') || sc.i >= sc.b.len() {
            break;
        }
        if sc.peek() == Some(b'{') {
            let start = sc.i;
            if sc.skip_value().is_none() {
                break;
            }
            let slice = &sc.b[start..sc.i];
            if let Some(ek) = crate::json_scan::extract_json_string_field(slice, "entityKey") {
                if bytes_contains(slice, b"\"commentEntityPayload\"") {
                    if let Some(c) = parse_comment_entity_payload(slice) {
                        entity_comments.insert(ek, c);
                    }
                } else if bytes_contains(slice, b"\"engagementToolbarStateEntityPayload\"")
                    && (bytes_contains(slice, b"HEART_CHECKED")
                        || bytes_contains(slice, b"\"isHearted\":true")
                        || bytes_contains(slice, b"\"hearted\":true"))
                {
                    toolbar_hearts.insert(ek, true);
                }
            }
        } else if sc.skip_value().is_none() {
            break;
        }
        sc.skip_ws();
        let _ = sc.consume(b',');
    }
}

fn parse_comment_entity_payload(slice: &[u8]) -> Option<ParsedComment> {
    let mut c = ParsedComment::default();
    c.flags = detect_badge_flags_bytes(slice);
    let mut sc = Scanner::new(slice);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let key = sc.scan_string_raw()?;
            sc.skip_ws();
            if !sc.consume(b':') {
                continue;
            }
            sc.skip_ws();
            match key {
                b"commentId" if c.id.is_empty() && sc.peek() == Some(b'"') => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        c.id = v;
                    }
                }
                b"content" if c.message.is_empty() => {
                    if sc.peek() == Some(b'"') {
                        if let Some(Some(v)) = sc.read_string_opt() {
                            c.message = v;
                        }
                    }
                }
                b"publishedTime" if c.published_date.is_empty() && sc.peek() == Some(b'"') => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        c.published_date = v;
                    }
                }
                b"displayName" if c.author_name.is_empty() && sc.peek() == Some(b'"') => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        c.author_name = v;
                    }
                }
                b"avatarThumbnailUrl" if c.author_photo.is_empty() && sc.peek() == Some(b'"') => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        c.author_photo = v;
                    }
                }
                b"likeCountNotliked" if c.like_count.is_empty() && sc.peek() == Some(b'"') => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        c.like_count = v;
                    }
                }
                b"replyCount" if c.reply_count.is_empty() && sc.peek() == Some(b'"') => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        c.reply_count = v;
                    }
                }
                _ => {}
            }
        } else {
            sc.i += 1;
        }
    }
    if c.message.is_empty() && c.author_name.is_empty() {
        return None;
    }
    Some(c)
}

fn parse_thread_renderer(
    slice: &[u8],
    thread_order: &mut Vec<ThreadRef>,
    legacy_items: &mut Vec<ParsedComment>,
) {
    let flags = detect_badge_flags_bytes(slice);
    if bytes_contains(slice, b"\"commentKey\"") {
        let comment_key = crate::json_scan::extract_json_string_field(slice, "commentKey")
            .unwrap_or_default();
        let comment_id = crate::json_scan::extract_json_string_field(slice, "commentId")
            .unwrap_or_default();
        let toolbar_key = crate::json_scan::extract_json_string_field(slice, "toolbarStateKey")
            .unwrap_or_default();
        if !comment_key.is_empty() || !comment_id.is_empty() {
            thread_order.push(ThreadRef {
                comment_key,
                comment_id,
                toolbar_key,
                flags,
            });
        }
        return;
    }
    // Legacy commentRenderer path
    if let Some(mut c) = parse_legacy_comment_renderer(slice) {
        c.flags |= flags;
        legacy_items.push(c);
    }
}

fn parse_legacy_comment_renderer(slice: &[u8]) -> Option<ParsedComment> {
    let mut c = ParsedComment::default();
    let mut sc = Scanner::new(slice);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let key = sc.scan_string_raw()?;
            sc.skip_ws();
            if !sc.consume(b':') {
                continue;
            }
            sc.skip_ws();
            match key {
                b"commentId" if c.id.is_empty() && sc.peek() == Some(b'"') => {
                    if let Some(Some(v)) = sc.read_string_opt() {
                        c.id = v;
                    }
                }
                b"contentText" if c.message.is_empty() && sc.peek() == Some(b'{') => {
                    c.message = read_yt_text_object(&mut sc);
                }
                b"authorText" if c.author_name.is_empty() && sc.peek() == Some(b'{') => {
                    c.author_name = read_yt_text_object(&mut sc);
                }
                b"publishedTimeText" if c.published_date.is_empty() && sc.peek() == Some(b'{') => {
                    c.published_date = read_yt_text_object(&mut sc);
                }
                b"voteCount" if c.like_count.is_empty() && sc.peek() == Some(b'{') => {
                    c.like_count = read_yt_text_object(&mut sc);
                }
                b"authorThumbnail" if c.author_photo.is_empty() && sc.peek() == Some(b'{') => {
                    c.author_photo = read_last_thumbnail_url(&mut sc);
                }
                _ => {}
            }
        } else {
            sc.i += 1;
        }
    }
    if c.message.is_empty() && c.author_name.is_empty() {
        return None;
    }
    Some(c)
}

#[inline]
pub fn detect_badge_flags_bytes(slice: &[u8]) -> u8 {
    let mut flags = 0u8;
    if bytes_contains(slice, b"pinnedCommentBadge") || bytes_contains(slice, b"pinnedText") {
        flags |= BADGE_PINNED;
    }
    if bytes_contains(slice, b"creatorHeart")
        || bytes_contains(slice, b"\"isHearted\":true")
        || bytes_contains(slice, b"\"hearted\":true")
        || bytes_contains(slice, b"HEART_CHECKED")
    {
        flags |= BADGE_HEARTED;
    }
    flags
}

// ============================================================================
// 3. Zero-DOM Channel Community Posts Parser (`TTCP` v1)
// ============================================================================

/// Zero-DOM single-pass parser for YouTube Channel Community Posts (`/youtubei/v1/browse`).
///
/// Wire format `TTCP` v1:
/// `[4B "TTCP"][1B ver=1][nextToken: u32+bytes][u32 count]`
/// per post: `[9x (u32+bytes): postId, author, avatar, publishedTime, content, imageUrl, pollText, likeCount, commentCount]`
pub fn parse_community_posts_flat(json: &[u8]) -> Vec<u8> {
    let json = if json.len() > MAX_JSON_INPUT_BYTES {
        &json[..MAX_JSON_INPUT_BYTES]
    } else {
        json
    };
    let (posts, next_token) = parse_community_posts(json);
    let cap = 64usize.saturating_add(posts.len().min(MAX_PARSED_POSTS).saturating_mul(192));
    let mut out = Vec::with_capacity(cap);
    out.extend_from_slice(TTCP_MAGIC);
    out.push(FORMAT_VERSION);
    push_str(&mut out, &next_token);
    out.extend_from_slice(&(posts.len() as u32).to_le_bytes());
    for p in &posts {
        push_str(&mut out, &p.post_id);
        push_str(&mut out, &p.author);
        push_str(&mut out, &p.avatar_url);
        push_str(&mut out, &p.published_time);
        push_str(&mut out, &p.content);
        push_str(&mut out, &p.image_url);
        push_str(&mut out, &p.poll_text);
        push_str(&mut out, &p.like_count);
        push_str(&mut out, &p.comment_count);
    }
    out
}

pub fn parse_community_posts(json: &[u8]) -> (Vec<CommunityPost>, String) {
    let mut posts = Vec::new();
    let mut next_token = String::new();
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
            if (key == b"backstagePostRenderer" || key == b"sharedPostRenderer")
                && sc.peek() == Some(b'{')
            {
                let start = sc.i;
                if sc.skip_value().is_some() {
                    if posts.len() < MAX_PARSED_POSTS {
                        if let Some(p) = parse_single_community_post(&json[start..sc.i]) {
                            posts.push(p);
                        }
                    }
                }
            } else if key == b"continuationItemRenderer" && sc.peek() == Some(b'{') {
                let start = sc.i;
                if sc.skip_value().is_some() {
                    if let Some(tok) =
                        crate::json_scan::extract_json_string_field(&json[start..sc.i], "token")
                    {
                        if !tok.is_empty() {
                            next_token = tok;
                        }
                    }
                }
            }
        } else {
            sc.i += 1;
        }
    }
    (posts, next_token)
}

fn parse_single_community_post(slice: &[u8]) -> Option<CommunityPost> {
    let mut sc = Scanner::new(slice);
    if !sc.consume(b'{') {
        return None;
    }
    let mut p = CommunityPost::default();
    loop {
        sc.skip_ws();
        if sc.consume(b'}') || sc.i >= sc.b.len() {
            break;
        }
        let key = sc.scan_string_raw()?;
        sc.skip_ws();
        if !sc.consume(b':') {
            break;
        }
        sc.skip_ws();
        match key {
            b"postId" => {
                if let Some(Some(v)) = sc.read_string_opt() {
                    p.post_id = v;
                }
            }
            b"authorText" if sc.peek() == Some(b'{') => {
                p.author = read_yt_text_object(&mut sc);
            }
            b"authorThumbnail" if sc.peek() == Some(b'{') => {
                p.avatar_url = read_last_thumbnail_url(&mut sc);
            }
            b"publishedTimeText" if sc.peek() == Some(b'{') => {
                p.published_time = read_yt_text_object(&mut sc);
            }
            b"contentText" | b"content" if sc.peek() == Some(b'{') => {
                let txt = read_yt_text_object(&mut sc);
                if !txt.is_empty() && p.content.is_empty() {
                    p.content = txt;
                }
            }
            b"voteCount" if sc.peek() == Some(b'{') => {
                p.like_count = read_yt_text_object(&mut sc);
            }
            b"backstageAttachment" if sc.peek() == Some(b'{') => {
                let a_start = sc.i;
                if sc.skip_value().is_some() {
                    let att = &slice[a_start..sc.i];
                    if bytes_contains(att, b"\"pollRenderer\"") {
                        p.poll_text = parse_poll_summary(att);
                    }
                    if bytes_contains(att, b"\"backstageImageRenderer\"")
                        || bytes_contains(att, b"\"postMultiImageRenderer\"")
                    {
                        let mut asc = Scanner::new(att);
                        p.image_url = read_last_thumbnail_url(&mut asc);
                    }
                }
            }
            b"actionButtons" if sc.peek() == Some(b'{') => {
                let a_start = sc.i;
                if sc.skip_value().is_some() {
                    p.comment_count = parse_comment_button_count(&slice[a_start..sc.i]);
                }
            }
            _ => {
                if sc.skip_value().is_none() {
                    break;
                }
            }
        }
        sc.skip_ws();
        let _ = sc.consume(b',');
    }
    if p.content.is_empty() && p.image_url.is_empty() && p.poll_text.is_empty() {
        return None;
    }
    Some(p)
}

fn parse_poll_summary(att: &[u8]) -> String {
    let mut choices: Vec<String> = Vec::new();
    let mut total_votes = String::new();
    let mut sc = Scanner::new(att);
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
            if key == b"choices" && sc.consume(b'[') {
                loop {
                    sc.skip_ws();
                    if sc.consume(b']') || sc.i >= sc.b.len() {
                        break;
                    }
                    if sc.peek() == Some(b'{') {
                        let c_start = sc.i;
                        if sc.skip_value().is_none() {
                            break;
                        }
                        let mut csc = Scanner::new(&att[c_start..sc.i]);
                        while csc.i < csc.b.len() {
                            if csc.b[csc.i] == b'"' {
                                let Some(ck) = csc.scan_string_raw() else {
                                    break;
                                };
                                csc.skip_ws();
                                if csc.consume(b':') {
                                    csc.skip_ws();
                                    if ck == b"text" && csc.peek() == Some(b'{') {
                                        let label = read_yt_text_object(&mut csc);
                                        if !label.is_empty() {
                                            choices.push(label);
                                        }
                                        break;
                                    }
                                }
                            } else {
                                csc.i += 1;
                            }
                        }
                    } else if sc.skip_value().is_none() {
                        break;
                    }
                    sc.skip_ws();
                    let _ = sc.consume(b',');
                }
            } else if key == b"totalVotes" && sc.peek() == Some(b'{') {
                total_votes = read_yt_text_object(&mut sc);
            }
        } else {
            sc.i += 1;
        }
    }
    if choices.is_empty() {
        return String::new();
    }
    let mut out = String::new();
    for c in &choices {
        if !out.is_empty() {
            out.push('\n');
        }
        out.push_str("• ");
        out.push_str(c);
    }
    if !total_votes.is_empty() {
        out.push('\n');
        out.push_str(&total_votes);
    }
    out
}

fn parse_comment_button_count(slice: &[u8]) -> String {
    let mut sc = Scanner::new(slice);
    while sc.i < sc.b.len() {
        if sc.b[sc.i] == b'"' {
            let Some(k) = sc.scan_string_raw() else {
                break;
            };
            sc.skip_ws();
            if sc.consume(b':') && k == b"replyButton" {
                sc.skip_ws();
                let start = sc.i;
                if sc.skip_value().is_some() {
                    let sub = &slice[start..sc.i];
                    let mut ssc = Scanner::new(sub);
                    while ssc.i < ssc.b.len() {
                        if ssc.b[ssc.i] == b'"' {
                            let Some(sk) = ssc.scan_string_raw() else {
                                break;
                            };
                            ssc.skip_ws();
                            if ssc.consume(b':') {
                                ssc.skip_ws();
                                if sk == b"text" && ssc.peek() == Some(b'{') {
                                    return read_yt_text_object(&mut ssc);
                                }
                            }
                        } else {
                            ssc.i += 1;
                        }
                    }
                }
            }
        } else {
            sc.i += 1;
        }
    }
    String::new()
}

/// Reads YouTube's standard `{"simpleText":"..."}` or `{"runs":[{"text":"..."}, ...]}` object.
fn read_yt_text_object(sc: &mut Scanner) -> String {
    let start = sc.i;
    if sc.skip_value().is_none() {
        return String::new();
    }
    let slice = &sc.b[start..sc.i];
    if let Some(simple) = crate::json_scan::extract_json_string_field(slice, "simpleText") {
        if !simple.is_empty() {
            return simple;
        }
    }
    let mut out = String::new();
    let mut inner = Scanner::new(slice);
    while inner.i < inner.b.len() {
        if inner.b[inner.i] == b'"' {
            let Some(k) = inner.scan_string_raw() else {
                break;
            };
            inner.skip_ws();
            if inner.consume(b':') {
                inner.skip_ws();
                if k == b"text" && inner.peek() == Some(b'"') {
                    if let Some(Some(t)) = inner.read_string_opt() {
                        out.push_str(&t);
                    }
                }
            }
        } else {
            inner.i += 1;
        }
    }
    out
}

/// Scans an object containing `"thumbnails":[{"url":"..."}, ...]` and returns the highest-res (last) URL.
fn read_last_thumbnail_url(sc: &mut Scanner) -> String {
    let start = sc.i;
    if sc.skip_value().is_none() {
        return String::new();
    }
    let slice = &sc.b[start..sc.i];
    let mut best = String::new();
    let mut inner = Scanner::new(slice);
    while inner.i < inner.b.len() {
        if inner.b[inner.i] == b'"' {
            let Some(k) = inner.scan_string_raw() else {
                break;
            };
            inner.skip_ws();
            if inner.consume(b':') {
                inner.skip_ws();
                if k == b"url" && inner.peek() == Some(b'"') {
                    if let Some(Some(u)) = inner.read_string_opt() {
                        if !u.is_empty() {
                            best = u;
                        }
                    }
                }
            }
        } else {
            inner.i += 1;
        }
    }
    if best.starts_with("//") {
        format!("https:{}", best)
    } else {
        best
    }
}

#[inline]
fn bytes_contains(hay: &[u8], needle: &[u8]) -> bool {
    if needle.is_empty() {
        return true;
    }
    if hay.len() < needle.len() {
        return false;
    }
    let first = needle[0];
    let nlen = needle.len();
    let limit = hay.len() - nlen;
    let mut i = 0usize;
    while i <= limit {
        if hay[i] == first && &hay[i..i + nlen] == needle {
            return true;
        }
        i += 1;
    }
    false
}

#[inline]
fn push_str(out: &mut Vec<u8>, s: &str) {
    let b = s.as_bytes();
    out.extend_from_slice(&(b.len() as u32).to_le_bytes());
    out.extend_from_slice(b);
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn extracts_top_and_newest_sort_tokens() {
        let json = br#"{"sortFilterSubMenuRenderer":{"subMenuItems":[
            {"title":"Top comments","serviceEndpoint":{"continuationCommand":{"token":"TOP_TOK_123"}}},
            {"title":"Newest first","serviceEndpoint":{"continuationCommand":{"token":"NEWEST_TOK_456"}}}
        ]}}"#;
        let (top, newest) = extract_comment_sort_tokens(json);
        assert_eq!(top, "TOP_TOK_123");
        assert_eq!(newest, "NEWEST_TOK_456");
    }

    #[test]
    fn parses_modern_comments_with_pinned_and_hearted_badges() {
        let json = r#"{
            "frameworkUpdates":{"entityBatchUpdate":{"mutations":[
                {"entityKey":"EK_1","payload":{"commentEntityPayload":{
                    "properties":{"commentId":"CID_1","content":{"content":"Tuyệt vời!"},"publishedTime":"2 hours ago"},
                    "author":{"displayName":"Kakashi","avatarThumbnailUrl":"https://img/a.jpg"},
                    "toolbar":{"likeCountNotliked":"42","replyCount":"3"}
                }}},
                {"entityKey":"TB_1","payload":{"engagementToolbarStateEntityPayload":{"heartState":"TOOLBAR_HEART_STATE_HEART_CHECKED"}}}
            ]}},
            "onResponseReceivedEndpoints":[{"reloadContinuationItemsCommand":{"continuationItems":[
                {"commentThreadRenderer":{"commentViewModel":{"commentViewModel":{
                    "commentKey":"EK_1","commentId":"CID_1","toolbarStateKey":"TB_1","pinnedText":"Pinned by Creator"
                }}}},
                {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT_99"}}}}
            ]}}]
        }"#.as_bytes();
        let flat = parse_comments_page_flat(json);
        assert_eq!(&flat[0..4], TTCM_MAGIC);
        assert_eq!(flat[4], FORMAT_VERSION);
        let mut pos = 5usize;
        let read_s = |p: &mut usize| -> String {
            let l = u32::from_le_bytes(flat[*p..*p + 4].try_into().unwrap()) as usize;
            *p += 4;
            let s = std::str::from_utf8(&flat[*p..*p + l]).unwrap().to_string();
            *p += l;
            s
        };
        assert_eq!(read_s(&mut pos), "NEXT_99");
        let count = u32::from_le_bytes(flat[pos..pos + 4].try_into().unwrap());
        pos += 4;
        assert_eq!(count, 1);
        let flags = flat[pos];
        pos += 1;
        assert_eq!(flags, BADGE_PINNED | BADGE_HEARTED);
        assert_eq!(read_s(&mut pos), "CID_1");
        assert_eq!(read_s(&mut pos), "Tuyệt vời!");
        assert_eq!(read_s(&mut pos), "Kakashi");
        assert_eq!(read_s(&mut pos), "https://img/a.jpg");
        assert_eq!(read_s(&mut pos), "2 hours ago");
        assert_eq!(read_s(&mut pos), "42");
        assert_eq!(read_s(&mut pos), "3");
    }

    #[test]
    fn parses_community_posts_with_image_and_poll() {
        let json = r#"{"contents":{"items":[
            {"backstagePostThreadRenderer":{"post":{"backstagePostRenderer":{
                "postId":"P_1",
                "authorText":{"runs":[{"text":"Tech Channel"}]},
                "authorThumbnail":{"thumbnails":[{"url":"//yt3.ggpht.com/av.jpg"}]},
                "publishedTimeText":{"runs":[{"text":"1 day ago"}]},
                "contentText":{"runs":[{"text":"Video mới sắp ra mắt!"}]},
                "voteCount":{"simpleText":"1.2K"},
                "backstageAttachment":{"pollRenderer":{
                    "choices":[
                        {"text":{"runs":[{"text":"Rust"}]}},
                        {"text":{"runs":[{"text":"C++"}]}}
                    ],
                    "totalVotes":{"simpleText":"5.4K votes"}
                }},
                "actionButtons":{"commentActionButtonsRenderer":{"replyButton":{"buttonRenderer":{"text":{"simpleText":"88"}}}}}
            }}}},
            {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"POST_NEXT_2"}}}}
        ]}}"#.as_bytes();
        let (posts, next) = parse_community_posts(json);
        assert_eq!(next, "POST_NEXT_2");
        assert_eq!(posts.len(), 1);
        assert_eq!(posts[0].post_id, "P_1");
        assert_eq!(posts[0].author, "Tech Channel");
        assert_eq!(posts[0].avatar_url, "https://yt3.ggpht.com/av.jpg");
        assert_eq!(posts[0].published_time, "1 day ago");
        assert_eq!(posts[0].content, "Video mới sắp ra mắt!");
        assert_eq!(posts[0].like_count, "1.2K");
        assert_eq!(posts[0].comment_count, "88");
        assert!(posts[0].poll_text.contains("• Rust"));
        assert!(posts[0].poll_text.contains("5.4K votes"));
    }

    #[test]
    fn soak_malformed_truncated_json_never_hangs_or_panics() {
        let cases: &[&[u8]] = &[
            b"",
            b"{",
            br#"{"sortFilterSubMenuRenderer":{"subMenuItems":[{"token":"unterminated"#,
            br#"{"backstagePostRenderer":{"postId":12345,"backstageAttachment":{"pollRenderer":{"choices":[{"text":{"runs":[{"text":"unterminated"#,
            br#"{"backstagePostRenderer":{"actionButtons":{"replyButton":{"text":"unterminated"#,
            br#"{"frameworkUpdates":{"entityBatchUpdate":{"mutations":[{"entityKey":"k","payload":{"commentEntityPayload":{"content":"unterminated"#,
            b"\xFF\xFE\x00\"backstagePostRenderer\":{\"content\":\"broken",
        ];
        for c in cases {
            let _ = extract_comment_sort_tokens_flat(c);
            let _ = parse_comments_page_flat(c);
            let _ = parse_community_posts_flat(c);
        }
        // Deeply nested JSON (2,000 levels) must skip iteratively with zero stack overflow
        let mut deep = Vec::with_capacity(4096);
        deep.extend(std::iter::repeat(b'{').take(2_000));
        deep.extend_from_slice(br#""postId":"ok""#);
        deep.extend(std::iter::repeat(b'}').take(2_000));
        let _ = parse_comments_page_flat(&deep);
        let _ = parse_community_posts_flat(&deep);
    }
}
