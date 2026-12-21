//! Fast native ARGB dominant-color sampler for YouTube-style Ambient Mode.
//!
//! Operates directly on raw `jintArray` ARGB pixels copied from a tiny downsampled video frame
//! (e.g., 16x9 = 144 pixels), discarding black letterbox bars and blown-out highlights,
//! weighting chromatic pixels higher, boosting saturation slightly, and clamping cinema luminance
//! so portrait panel typography stays crisp and legible.

pub const DEFAULT_FALLBACK_COLOR: i32 = 0xFF1A_2634u32 as i32;

/// Computes a cinema-safe dominant ambient glow color (opaque ARGB) from raw ARGB pixels.
pub fn extract_ambient_color(pixels: &[i32]) -> i32 {
    if pixels.is_empty() {
        return DEFAULT_FALLBACK_COLOR;
    }
    let mut r_sum: u64 = 0;
    let mut g_sum: u64 = 0;
    let mut b_sum: u64 = 0;
    let mut weight_sum: u64 = 0;

    for &px in pixels {
        let u = px as u32;
        let r = (u >> 16) & 0xFF;
        let g = (u >> 8) & 0xFF;
        let b = u & 0xFF;
        let max_c = r.max(g).max(b);
        let min_c = r.min(g).min(b);
        // Skip near-black letterbox pixels and blown-out pure white highlights
        if max_c < 24 || min_c > 235 {
            continue;
        }
        let chroma = max_c - min_c;
        let w = 1u64 + (chroma as u64 / 16);
        r_sum += r as u64 * w;
        g_sum += g as u64 * w;
        b_sum += b as u64 * w;
        weight_sum += w;
    }

    if weight_sum == 0 {
        return DEFAULT_FALLBACK_COLOR;
    }

    let avg_r = (r_sum / weight_sum) as u32;
    let avg_g = (g_sum / weight_sum) as u32;
    let avg_b = (b_sum / weight_sum) as u32;
    normalize_for_glow(avg_r, avg_g, avg_b)
}

#[inline]
pub fn normalize_for_glow(r: u32, g: u32, b: u32) -> i32 {
    let mut rf = r as f32 / 255.0;
    let mut gf = g as f32 / 255.0;
    let mut bf = b as f32 / 255.0;
    let max_c = rf.max(gf).max(bf);
    let min_c = rf.min(gf).min(bf);
    let l = (max_c + min_c) * 0.5;

    // Gentle 1.2x chroma boost around lightness
    let boost = 1.2f32;
    rf = (l + (rf - l) * boost).clamp(0.0, 1.0);
    gf = (l + (gf - l) * boost).clamp(0.0, 1.0);
    bf = (l + (bf - l) * boost).clamp(0.0, 1.0);

    // Clamp relative luminance to [0.22, 0.58]
    let lum = 0.2126 * rf + 0.7152 * gf + 0.0722 * bf;
    if lum > 0.58 && lum > 0.001 {
        let scale = 0.58 / lum;
        rf *= scale;
        gf *= scale;
        bf *= scale;
    } else if lum < 0.22 && lum > 0.001 {
        let scale = (0.22 / lum).min(2.0);
        rf = (rf * scale).clamp(0.0, 1.0);
        gf = (gf * scale).clamp(0.0, 1.0);
        bf = (bf * scale).clamp(0.0, 1.0);
    }

    let ri = (rf * 255.0).round() as u32;
    let gi = (gf * 255.0).round() as u32;
    let bi = (bf * 255.0).round() as u32;
    (0xFF00_0000u32 | (ri << 16) | (gi << 8) | bi) as i32
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn empty_or_letterbox_black_returns_fallback() {
        assert_eq!(extract_ambient_color(&[]), DEFAULT_FALLBACK_COLOR);
        let black = vec![0xFF00_0000u32 as i32; 64];
        assert_eq!(extract_ambient_color(&black), DEFAULT_FALLBACK_COLOR);
    }

    #[test]
    fn ignores_letterbox_bars_and_extracts_dominant_scene_color() {
        let mut pixels = vec![0xFF00_0000u32 as i32; 48];
        pixels.extend(std::iter::repeat(0xFF1E_90FFu32 as i32).take(48));
        let col = extract_ambient_color(&pixels) as u32;
        let r = (col >> 16) & 0xFF;
        let g = (col >> 8) & 0xFF;
        let b = col & 0xFF;
        assert_eq!(col >> 24, 0xFF);
        assert!(b > r && b > g, "Expected blue-dominant ambient glow, got ({r},{g},{b})");
    }

    #[test]
    fn clamps_bright_neon_to_safe_luminance() {
        let bright = vec![0xFFFF_FF40u32 as i32; 32];
        let col = extract_ambient_color(&bright) as u32;
        let rf = ((col >> 16) & 0xFF) as f32 / 255.0;
        let gf = ((col >> 8) & 0xFF) as f32 / 255.0;
        let bf = (col & 0xFF) as f32 / 255.0;
        let lum = 0.2126 * rf + 0.7152 * gf + 0.0722 * bf;
        assert!(lum <= 0.60, "Expected clamped luminance <= 0.60, got {lum}");
    }
}
