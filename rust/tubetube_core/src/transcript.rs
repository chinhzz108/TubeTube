//! Zero-regex single-pass subtitle / interactive transcript parser (`TTTR` v1)
//! + SWAR/NEON Vietnamese-diacritic-folded flat text filter.
//!
//! Supports all 4 YouTube caption formats:
//! 1. WebVTT & SRT (`00:01:02.500 --> 00:01:05.000` or `,`)
//! 2. TimedText XML `srv3` (`<p t="1200" d="3000"><s>Hello</s></p>`)
//! 3. TimedText XML `srv1` (`<text start="1.2" dur="3.0">Hello</text>`)
//! 4. YouTube `fmt=json3` (`{"events":[{"tStartMs":1200,"dDurationMs":3000,"segs":[{"utf8":"Hello"}]}]}`)

use crate::fold_vietnamese_ascii;
use crate::json_scan::Scanner;

pub const TTTR_MAGIC: &[u8; 4] = b"TTTR";
pub const TTTR_VERSION: u8 = 1;
pub const MAX_TRANSCRIPT_CUES: usize = 25_000;
const MAX_TRANSCRIPT_INPUT_BYTES: usize = 4 * 1024 * 1024;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Cue {
    pub start_ms: i64,
    pub duration_ms: i64,
    pub text: String,
}

/// Parses raw subtitle/caption payload bytes into a compact `TTTR` v1 binary buffer:
/// `[4B "TTTR"][1B version=1][u32 count][i64 start_ms, i64 dur_ms, u32 text_len, utf8]*`
pub fn parse_transcript_flat(raw: &[u8]) -> Vec<u8> {
    let cues = parse_transcript(raw);
    let cap = 9usize.saturating_add(cues.len().min(MAX_TRANSCRIPT_CUES).saturating_mul(48));
    let mut out = Vec::with_capacity(cap);
    out.extend_from_slice(TTTR_MAGIC);
    out.push(TTTR_VERSION);
    out.extend_from_slice(&(cues.len() as u32).to_le_bytes());
    for cue in &cues {
        out.extend_from_slice(&cue.start_ms.to_le_bytes());
        out.extend_from_slice(&cue.duration_ms.to_le_bytes());
        let tb = cue.text.as_bytes();
        out.extend_from_slice(&(tb.len() as u32).to_le_bytes());
        out.extend_from_slice(tb);
    }
    out
}

/// Parses raw UTF-8 subtitle bytes (VTT/SRT, XML srv3, XML srv1, JSON3) into cues.
pub fn parse_transcript(raw: &[u8]) -> Vec<Cue> {
    let capped = if raw.len() > MAX_TRANSCRIPT_INPUT_BYTES {
        &raw[..MAX_TRANSCRIPT_INPUT_BYTES]
    } else {
        raw
    };
    let text_cow = String::from_utf8_lossy(capped);
    let trimmed = text_cow.trim().trim_start_matches('\u{FEFF}').trim();
    if trimmed.is_empty() {
        return Vec::new();
    }
    if trimmed.starts_with("WEBVTT") || has_vtt_arrow(trimmed) {
        let cues = parse_vtt_or_srt(trimmed);
        if !cues.is_empty() {
            return cues;
        }
    }
    if trimmed.contains("<p ") && trimmed.contains("t=\"") {
        let cues = parse_xml_p(trimmed);
        if !cues.is_empty() {
            return cues;
        }
    }
    if trimmed.contains("<text") {
        let cues = parse_xml_text(trimmed);
        if !cues.is_empty() {
            return cues;
        }
    }
    if trimmed.starts_with('{') && trimmed.contains("\"events\"") {
        return parse_json3(trimmed.as_bytes());
    }
    Vec::new()
}

/// Filters a packed UTF-8 text list `[u32 count][u32 byte_len, utf8]*` using TubeTube's
/// SWAR/NEON Vietnamese diacritic folding (`fold_vietnamese_ascii`).
/// Every whitespace-separated query word must match (AND semantics), returning matching indices.
pub fn filter_folded_indices(packed: &[u8], query: &str) -> Option<Vec<i32>> {
    if packed.len() < 4 {
        return None;
    }
    let count = u32::from_le_bytes(packed[0..4].try_into().ok()?) as usize;
    if count > (packed.len() - 4) / 4 {
        return None;
    }
    let folded_q = fold_vietnamese_ascii(query.trim());
    let words: Vec<&[u8]> = folded_q
        .split_whitespace()
        .map(|w| w.as_bytes())
        .filter(|w| !w.is_empty())
        .collect();
    if words.is_empty() {
        return Some((0..count as i32).collect());
    }
    let mut matches = Vec::with_capacity(count.min(256));
    let mut pos = 4usize;
    for idx in 0..count {
        let len_end = pos.checked_add(4)?;
        let blen = u32::from_le_bytes(packed.get(pos..len_end)?.try_into().ok()?) as usize;
        pos = len_end;
        let text_end = pos.checked_add(blen)?;
        let text_bytes = packed.get(pos..text_end)?;
        pos = text_end;
        let folded_item = fold_vietnamese_ascii(&String::from_utf8_lossy(text_bytes));
        let hb = folded_item.as_bytes();
        let mut all_ok = true;
        for &w in &words {
            if !bytes_contains(hb, w) {
                all_ok = false;
                break;
            }
        }
        if all_ok {
            matches.push(idx as i32);
        }
    }
    Some(matches)
}

#[inline]
fn bytes_contains(haystack: &[u8], needle: &[u8]) -> bool {
    if needle.is_empty() {
        return true;
    }
    if haystack.len() < needle.len() {
        return false;
    }
    let first = needle[0];
    let nlen = needle.len();
    let limit = haystack.len() - nlen;
    let mut i = 0usize;
    while i <= limit {
        if haystack[i] == first && &haystack[i..i + nlen] == needle {
            return true;
        }
        i += 1;
    }
    false
}

fn has_vtt_arrow(s: &str) -> bool {
    // Look for "-->" within the first 2KB (fast check without scanning full XML)
    let limit = s.len().min(2048);
    let mut end = limit;
    while end > 0 && !s.is_char_boundary(end) {
        end -= 1;
    }
    s[..end].contains("-->")
}

fn parse_vtt_or_srt(text: &str) -> Vec<Cue> {
    let mut out = Vec::new();
    let lines: Vec<&str> = text.lines().collect();
    let mut i = 0usize;
    while i < lines.len() {
        let line = lines[i].trim();
        if let Some((start_ms, end_ms)) = parse_vtt_arrow_line(line) {
            i += 1;
            let mut body = String::new();
            while i < lines.len() {
                let l = lines[i].trim();
                if l.is_empty() {
                    break;
                }
                if !body.is_empty() {
                    body.push(' ');
                }
                body.push_str(l);
                i += 1;
            }
            let cleaned = clean_cue_text(&body);
            if !cleaned.is_empty() {
                out.push(Cue {
                    start_ms: start_ms.max(0),
                    duration_ms: end_ms.saturating_sub(start_ms).max(0),
                    text: cleaned,
                });
                if out.len() >= MAX_TRANSCRIPT_CUES {
                    break;
                }
            }
        } else {
            i += 1;
        }
    }
    out
}

fn parse_vtt_arrow_line(line: &str) -> Option<(i64, i64)> {
    let arrow = line.find("-->")?;
    let left = line[..arrow].trim();
    let right_raw = line[arrow + 3..].trim();
    let right = right_raw.split_whitespace().next()?;
    let start = parse_vtt_timestamp(left)?;
    let end = parse_vtt_timestamp(right)?;
    Some((start, end))
}

fn parse_vtt_timestamp(s: &str) -> Option<i64> {
    // Accepts HH:MM:SS.mmm, MM:SS.mmm, HH:MM:SS,mmm, MM:SS,mmm
    let sep = s.rfind('.').or_else(|| s.rfind(','))?;
    let ms_str = &s[sep + 1..];
    if ms_str.is_empty() || !ms_str.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let ms: i64 = match ms_str.len() {
        1 => ms_str.parse::<i64>().ok()? * 100,
        2 => ms_str.parse::<i64>().ok()? * 10,
        _ => ms_str[..3].parse::<i64>().ok()?,
    };
    let hms = &s[..sep];
    let mut parts = hms.split(':');
    let p1 = parts.next()?.parse::<i64>().ok()?;
    let p2 = parts.next()?.parse::<i64>().ok()?;
    let (h, m, sec) = match parts.next() {
        Some(p3_str) => (p1, p2, p3_str.parse::<i64>().ok()?),
        None => (0, p1, p2),
    };
    if h < 0 || m < 0 || sec < 0 || h > 9_999 {
        return None;
    }
    let total_secs = h
        .checked_mul(3600)?
        .checked_add(m.checked_mul(60)?)?
        .checked_add(sec)?;
    total_secs.checked_mul(1000)?.checked_add(ms)
}

fn parse_xml_text(xml: &str) -> Vec<Cue> {
    parse_xml_tag_cues(xml, "<text", "</text>", false)
}

fn parse_xml_p(xml: &str) -> Vec<Cue> {
    parse_xml_tag_cues(xml, "<p", "</p>", true)
}

fn parse_xml_tag_cues(xml: &str, open_prefix: &str, close_tag: &str, is_srv3: bool) -> Vec<Cue> {
    let mut out = Vec::new();
    let bytes = xml.as_bytes();
    let open_b = open_prefix.as_bytes();
    let mut pos = 0usize;
    while pos < bytes.len() {
        let Some(rel) = find_ascii_ci(&bytes[pos..], open_b) else {
            break;
        };
        let tag_start = pos + rel;
        let after_name = tag_start + open_b.len();
        if after_name >= bytes.len()
            || !matches!(bytes[after_name], b' ' | b'\t' | b'\n' | b'\r' | b'>')
        {
            pos = after_name;
            continue;
        }
        let Some(gt_rel) = bytes[after_name..].iter().position(|&b| b == b'>') else {
            break;
        };
        let gt_pos = after_name + gt_rel;
        if gt_pos > after_name && bytes[gt_pos - 1] == b'/' {
            // Self-closing empty tag <p t="..." />
            pos = gt_pos + 1;
            continue;
        }
        let attrs = &xml[after_name..gt_pos];
        let body_start = gt_pos + 1;
        let Some(close_rel) = find_ascii_ci(&bytes[body_start..], close_tag.as_bytes()) else {
            break;
        };
        let body_end = body_start + close_rel;
        let body = clean_cue_text(&xml[body_start..body_end]);
        pos = body_end + close_tag.len();
        if body.is_empty() {
            continue;
        }
        let (start_ms, dur_ms) = if is_srv3 {
            let t = extract_xml_attr(attrs, "t")
                .and_then(|v| v.parse::<i64>().ok())
                .unwrap_or(0);
            let d = extract_xml_attr(attrs, "d")
                .and_then(|v| v.parse::<i64>().ok())
                .unwrap_or(0);
            (t.max(0), d.max(0))
        } else {
            let s = extract_xml_attr(attrs, "start")
                .and_then(|v| v.parse::<f64>().ok())
                .filter(|v| v.is_finite() && *v >= 0.0 && *v <= 3.6e7)
                .map(|v| (v * 1000.0).round() as i64)
                .unwrap_or(0);
            let d = extract_xml_attr(attrs, "dur")
                .and_then(|v| v.parse::<f64>().ok())
                .filter(|v| v.is_finite() && *v >= 0.0 && *v <= 3.6e7)
                .map(|v| (v * 1000.0).round() as i64)
                .unwrap_or(0);
            (s.max(0), d.max(0))
        };
        out.push(Cue {
            start_ms,
            duration_ms: dur_ms,
            text: body,
        });
        if out.len() >= MAX_TRANSCRIPT_CUES {
            break;
        }
    }
    out
}

fn find_ascii_ci(haystack: &[u8], needle_lower: &[u8]) -> Option<usize> {
    if needle_lower.is_empty() || haystack.len() < needle_lower.len() {
        return None;
    }
    let first = needle_lower[0];
    let nlen = needle_lower.len();
    let limit = haystack.len() - nlen;
    for i in 0..=limit {
        if haystack[i].to_ascii_lowercase() == first {
            let mut ok = true;
            for j in 1..nlen {
                if haystack[i + j].to_ascii_lowercase() != needle_lower[j] {
                    ok = false;
                    break;
                }
            }
            if ok {
                return Some(i);
            }
        }
    }
    None
}

fn extract_xml_attr<'a>(attrs: &'a str, name: &str) -> Option<&'a str> {
    let ab = attrs.as_bytes();
    let nb = name.as_bytes();
    let mut i = 0usize;
    while i + nb.len() < ab.len() {
        // Ensure word boundary before attribute name
        let prev_ok = i == 0 || !ab[i - 1].is_ascii_alphanumeric() && ab[i - 1] != b'_';
        if prev_ok && ab[i..i + nb.len()].eq_ignore_ascii_case(nb) {
            let mut j = i + nb.len();
            while j < ab.len() && ab[j].is_ascii_whitespace() {
                j += 1;
            }
            if j < ab.len() && ab[j] == b'=' {
                j += 1;
                while j < ab.len() && ab[j].is_ascii_whitespace() {
                    j += 1;
                }
                if j < ab.len() && (ab[j] == b'"' || ab[j] == b'\'') {
                    let quote = ab[j];
                    let val_start = j + 1;
                    if let Some(end_rel) = ab[val_start..].iter().position(|&b| b == quote) {
                        return Some(&attrs[val_start..val_start + end_rel]);
                    }
                }
            }
        }
        i += 1;
    }
    None
}

/// Zero-DOM single-pass JSON3 subtitle parser built on `json_scan::Scanner`.
fn parse_json3(json: &[u8]) -> Vec<Cue> {
    let mut out = Vec::new();
    let mut sc = Scanner::new(json);
    sc.skip_ws();
    if !sc.consume(b'{') {
        return out;
    }
    loop {
        sc.skip_ws();
        if sc.consume(b'}') || sc.i >= sc.b.len() {
            break;
        }
        let Some(key) = sc.scan_string_raw() else {
            break;
        };
        sc.skip_ws();
        if !sc.consume(b':') {
            break;
        }
        sc.skip_ws();
        if key == b"events" && sc.consume(b'[') {
            loop {
                sc.skip_ws();
                if sc.consume(b']') || sc.i >= sc.b.len() {
                    break;
                }
                if sc.peek() == Some(b'{') {
                    if let Some(cue) = parse_json3_event(&mut sc) {
                        out.push(cue);
                        if out.len() >= MAX_TRANSCRIPT_CUES {
                            break;
                        }
                    }
                } else if sc.skip_value().is_none() {
                    break;
                }
                sc.skip_ws();
                let _ = sc.consume(b',');
            }
            break;
        } else if sc.skip_value().is_none() {
            break;
        }
        sc.skip_ws();
        let _ = sc.consume(b',');
    }
    out
}

fn parse_json3_event(sc: &mut Scanner) -> Option<Cue> {
    if !sc.consume(b'{') {
        return None;
    }
    let mut start_ms: Option<i64> = None;
    let mut dur_ms: i64 = 0;
    let mut text = String::new();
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
        match key {
            b"tStartMs" => {
                if let Some(Some(v)) = sc.read_i64_lenient() {
                    start_ms = Some(v.max(0));
                }
            }
            b"dDurationMs" => {
                if let Some(Some(v)) = sc.read_i64_lenient() {
                    dur_ms = v.max(0);
                }
            }
            b"segs" => {
                if sc.consume(b'[') {
                    loop {
                        sc.skip_ws();
                        if sc.consume(b']') || sc.i >= sc.b.len() {
                            break;
                        }
                        if sc.consume(b'{') {
                            loop {
                                sc.skip_ws();
                                if sc.consume(b'}') || sc.i >= sc.b.len() {
                                    break;
                                }
                                let sk = sc.scan_string_raw()?;
                                sc.skip_ws();
                                if !sc.consume(b':') {
                                    return None;
                                }
                                sc.skip_ws();
                                if sk == b"utf8" {
                                    if let Some(Some(seg)) = sc.read_string_opt() {
                                        text.push_str(&seg);
                                    }
                                } else {
                                    sc.skip_value()?;
                                }
                                sc.skip_ws();
                                let _ = sc.consume(b',');
                            }
                        } else {
                            sc.skip_value()?;
                        }
                        sc.skip_ws();
                        let _ = sc.consume(b',');
                    }
                } else {
                    sc.skip_value()?;
                }
            }
            _ => {
                sc.skip_value()?;
            }
        }
        sc.skip_ws();
        let _ = sc.consume(b',');
    }
    let s = start_ms?;
    let cleaned = clean_cue_text(&text);
    if cleaned.is_empty() {
        return None;
    }
    Some(Cue {
        start_ms: s,
        duration_ms: dur_ms,
        text: cleaned,
    })
}

/// Strips inline XML/HTML tags, double-unescapes HTML entities, and normalizes whitespace.
pub fn clean_cue_text(raw: &str) -> String {
    let stripped = strip_tags(raw);
    let d1 = decode_html_entities(&stripped);
    let d2 = decode_html_entities(&d1);
    collapse_whitespace(&d2)
}

fn strip_tags(raw: &str) -> String {
    if !raw.contains('<') {
        return raw.to_string();
    }
    let mut out = String::with_capacity(raw.len());
    let mut in_tag = false;
    for ch in raw.chars() {
        if ch == '<' {
            in_tag = true;
            out.push(' ');
        } else if ch == '>' {
            in_tag = false;
        } else if !in_tag {
            out.push(ch);
        }
    }
    out
}

fn decode_html_entities(s: &str) -> String {
    if !s.contains('&') {
        return s.to_string();
    }
    let bytes = s.as_bytes();
    let mut out = String::with_capacity(s.len());
    let mut i = 0usize;
    while i < bytes.len() {
        if bytes[i] == b'&' {
            if let Some(semi_rel) = bytes[i + 1..].iter().take(12).position(|&b| b == b';') {
                let entity = &s[i + 1..i + 1 + semi_rel];
                let decoded = match entity {
                    "amp" => Some('&'),
                    "quot" => Some('"'),
                    "apos" => Some('\''),
                    "lt" => Some('<'),
                    "gt" => Some('>'),
                    "nbsp" => Some(' '),
                    _ if entity.starts_with("#x") || entity.starts_with("#X") => {
                        u32::from_str_radix(&entity[2..], 16).ok().and_then(char::from_u32)
                    }
                    _ if entity.starts_with('#') => {
                        entity[1..].parse::<u32>().ok().and_then(char::from_u32)
                    }
                    _ => None,
                };
                if let Some(ch) = decoded {
                    out.push(ch);
                    i += semi_rel + 2;
                    continue;
                }
            }
        }
        let ch = s[i..].chars().next().unwrap();
        out.push(ch);
        i += ch.len_utf8();
    }
    out
}

fn collapse_whitespace(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut prev_ws = true;
    for ch in s.chars() {
        if ch.is_whitespace() {
            if !prev_ws {
                out.push(' ');
                prev_ws = true;
            }
        } else {
            out.push(ch);
            prev_ws = false;
        }
    }
    if out.ends_with(' ') {
        out.pop();
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_xml_srv1_with_double_escaped_entities() {
        let xml = r#"<?xml version="1.0" encoding="utf-8"?><transcript>
            <text start="1.25" dur="3.5">Xin chào &amp;#39;TubeTube&amp;#39;!</text>
            <text start="5.0" dur="2.0">Line &quot;two&quot; &amp; &#x2605;</text>
        </transcript>"#;
        let cues = parse_transcript(xml.as_bytes());
        assert_eq!(cues.len(), 2);
        assert_eq!(cues[0].start_ms, 1250);
        assert_eq!(cues[0].duration_ms, 3500);
        assert_eq!(cues[0].text, "Xin chào 'TubeTube'!");
        assert_eq!(cues[1].start_ms, 5000);
        assert_eq!(cues[1].text, "Line \"two\" & ★");
    }

    #[test]
    fn parses_xml_srv3_p_and_s_tags() {
        let xml = r#"<timedtext><body><p t="12000" d="4500"><s>Hello</s><s> world</s></p><p t="20000" d="1000"></p></body></timedtext>"#;
        let cues = parse_transcript(xml.as_bytes());
        assert_eq!(cues.len(), 1);
        assert_eq!(cues[0].start_ms, 12000);
        assert_eq!(cues[0].duration_ms, 4500);
        assert_eq!(cues[0].text, "Hello world");
    }

    #[test]
    fn parses_webvtt_and_srt() {
        let vtt = "WEBVTT\n\n00:01:02.500 --> 00:01:05.000 align:start\n<i>Chào</i> mọi người\nHôm nay vui quá\n\n02:10,250 --> 02:12,750\nSecond cue\n";
        let cues = parse_transcript(vtt.as_bytes());
        assert_eq!(cues.len(), 2);
        assert_eq!(cues[0].start_ms, 62_500);
        assert_eq!(cues[0].duration_ms, 2_500);
        assert_eq!(cues[0].text, "Chào mọi người Hôm nay vui quá");
        assert_eq!(cues[1].start_ms, 130_250);
        assert_eq!(cues[1].duration_ms, 2_500);
    }

    #[test]
    fn parses_json3_and_packs_flat_buffer() {
        let j = r#"{"events":[{"tStartMs":1500,"dDurationMs":2200,"segs":[{"utf8":"Rust "},{"utf8":"nhanh \u0111\u1EC9nh"}]}]}"#;
        let flat = parse_transcript_flat(j.as_bytes());
        assert_eq!(&flat[0..4], TTTR_MAGIC);
        assert_eq!(flat[4], TTTR_VERSION);
        let count = u32::from_le_bytes(flat[5..9].try_into().unwrap());
        assert_eq!(count, 1);
        let start = i64::from_le_bytes(flat[9..17].try_into().unwrap());
        let dur = i64::from_le_bytes(flat[17..25].try_into().unwrap());
        let tlen = u32::from_le_bytes(flat[25..29].try_into().unwrap()) as usize;
        let text = std::str::from_utf8(&flat[29..29 + tlen]).unwrap();
        assert_eq!(start, 1500);
        assert_eq!(dur, 2200);
        assert_eq!(text, "Rust nhanh đỉnh");
    }

    #[test]
    fn filter_folded_indices_matches_vietnamese_without_diacritics() {
        let items = [
            "Nhạc Lofi Chill Đêm Khuya",
            "Tin tức công nghệ 2026",
            "Hướng dẫn lập trình Rust Android",
        ];
        let mut packed = Vec::new();
        packed.extend_from_slice(&(items.len() as u32).to_le_bytes());
        for s in items {
            let b = s.as_bytes();
            packed.extend_from_slice(&(b.len() as u32).to_le_bytes());
            packed.extend_from_slice(b);
        }
        assert_eq!(filter_folded_indices(&packed, "nhac dem").unwrap(), vec![0]);
        assert_eq!(filter_folded_indices(&packed, "lap trinh rust").unwrap(), vec![2]);
        assert_eq!(filter_folded_indices(&packed, "").unwrap(), vec![0, 1, 2]);
    }

    #[test]
    fn soak_transcript_malformed_and_huge_timestamps_never_panic_or_overflow() {
        // Huge/overflowing VTT timestamp, NaN/Inf XML attrs, truncated UTF-8, unclosed tags
        let bad_vtt = "WEBVTT\n\n999999999999999999:00:00.000 --> 999999999999999999:00:05.000\nOverflow\n\n-1:00.000 --> 00:01.000\nNeg\n\n00:00:01.000 --> 00:00:02.500\nValid\n";
        let cues = parse_transcript(bad_vtt.as_bytes());
        assert_eq!(cues.len(), 1);
        assert_eq!(cues[0].text, "Valid");

        let bad_xml = r#"<transcript><text start="NaN" dur="Infinity">Safe cue</text><text start="1.0" dur="2.0"><unclosed"#;
        let xml_cues = parse_transcript(bad_xml.as_bytes());
        assert_eq!(xml_cues.len(), 1);
        assert_eq!(xml_cues[0].start_ms, 0);

        let bad_utf8: &[u8] = &[0xFF, 0xFE, b'<', b't', b'e', b'x', b't', b'>', 0x80, 0x81];
        let _ = parse_transcript_flat(bad_utf8);

        // 3-hour lecture soak: 3,000 cues + 100 repeated Vietnamese folded searches
        let mut long_vtt = String::with_capacity(200_000);
        long_vtt.push_str("WEBVTT\n\n");
        for i in 0..3_000usize {
            let s = i * 3;
            let h = s / 3600;
            let m = (s % 3600) / 60;
            let sec = s % 60;
            long_vtt.push_str(&format!(
                "{:02}:{:02}:{:02}.000 --> {:02}:{:02}:{:02}.500\nBài giảng số {} về tối ưu hóa hiệu năng Rust\n\n",
                h, m, sec, h, m, sec, i
            ));
        }
        let long_cues = parse_transcript(long_vtt.as_bytes());
        assert_eq!(long_cues.len(), 3_000);
        let mut packed = Vec::new();
        packed.extend_from_slice(&(long_cues.len() as u32).to_le_bytes());
        for c in &long_cues {
            let b = c.text.as_bytes();
            packed.extend_from_slice(&(b.len() as u32).to_le_bytes());
            packed.extend_from_slice(b);
        }
        for _ in 0..100 {
            let hits = filter_folded_indices(&packed, "toi uu rust 2999").unwrap();
            assert_eq!(hits, vec![2999]);
        }
    }
}
