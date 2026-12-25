#!/usr/bin/env python3
"""Convert a calendar or portrait image into a 1264x1680 E-Ink optimized standby PNG.

Designed for momoBOOK (Moaan EPD108, 1264x1680 16-level grayscale E-Ink).
Lightens bright pastel/pink holiday shading (such as DGPA calendar cells) so
small black text remains crisp on E-Ink, while darkening ink strokes.
"""

from __future__ import annotations

import argparse
from pathlib import Path
from PIL import Image, ImageChops, ImageEnhance, ImageOps


TARGET_SIZE = (1264, 1680)


def trim_uniform_margin(img: Image.Image, tolerance: int = 12) -> Image.Image:
    """Trim uniform near-white outer margin before scaling so content fills the panel."""
    rgb = img.convert("RGB")
    bg = Image.new("RGB", rgb.size, (255, 255, 255))
    diff = ImageChops.difference(rgb, bg)
    # Threshold faint JPEG compression noise near white border
    mask = diff.convert("L").point(lambda p: 255 if p > tolerance else 0)
    bbox = mask.getbbox()
    return rgb.crop(bbox) if bbox else rgb


def trim_dark_bars(img: Image.Image, dark_threshold: int = 32) -> Image.Image:
    """Trim solid/near-black top or bottom screenshot bars before E-Ink fitting."""
    rgb = img.convert("RGB")
    w, h = rgb.size
    if w < 10 or h < 20:
        return rgb
    px = rgb.load()
    xs = range(0, w, max(1, w // 32))

    def row_is_dark(y: int) -> bool:
        vals = [sum(px[x, y]) / 3.0 for x in xs]
        avg = sum(vals) / len(vals)
        spread = max(vals) - min(vals)
        return avg < dark_threshold and spread < 20

    top = 0
    limit = h // 4
    while top < limit and row_is_dark(top):
        top += 1

    bottom = h
    while bottom > h - limit and row_is_dark(bottom - 1):
        bottom -= 1

    if top > 0 or bottom < h:
        return rgb.crop((0, top, w, max(top + 1, bottom)))
    return rgb


def eink_photo_tone(img: Image.Image) -> Image.Image:
    """Convert photo/illustration to balanced 16-level-friendly E-Ink grayscale with mild dithering."""
    gray = img.convert("L")
    enhanced = ImageOps.autocontrast(gray, cutoff=1)
    # Quantize to 16 grayscale levels (0, 17, ..., 255) using Floyd-Steinberg dithering
    # via 4-bit palette so smooth sky gradients render cleanly on E-Ink without banding.
    palette_img = Image.new("P", (1, 1))
    palette = []
    for i in range(16):
        v = round(i * 255 / 15)
        palette.extend([v, v, v])
    palette.extend([0, 0, 0] * (256 - 16))
    palette_img.putpalette(palette)
    dithered = enhanced.convert("RGB").quantize(palette=palette_img, dither=Image.Dither.FLOYDSTEINBERG)
    return dithered.convert("L")


def eink_atkinson_tone(
    img: Image.Image,
    white_clip: int = 250,
    dot_scale: int = 1,
    contrast: float = 1.06,
) -> Image.Image:
    """Convert image to 1-bit Atkinson error-diffused E-Ink bitmap with optional whiteClip."""
    safe_scale = 2 if dot_scale >= 2 else 1
    orig_size = img.size
    work = img
    if safe_scale > 1:
        work = img.resize(
            (max(1, orig_size[0] // safe_scale), max(1, orig_size[1] // safe_scale)),
            resample=Image.Resampling.LANCZOS,
        )
    gray = work.convert("L")
    if contrast != 1.0:
        gray = ImageEnhance.Contrast(gray).enhance(contrast)
    w, h = gray.size
    src = list(gray.get_flattened_data() if hasattr(gray, "get_flattened_data") else gray.getdata())
    buf = [float(v) for v in src]
    out = [0] * (w * h)
    for y in range(h):
        row = y * w
        for x in range(w):
            idx = row + x
            if src[idx] >= white_clip:
                out[idx] = 255
                continue
            old_val = buf[idx]
            new_val = 255 if old_val >= 128.0 else 0
            out[idx] = new_val
            err = (old_val - new_val) / 8.0
            if err == 0.0:
                continue
            if x + 1 < w:
                buf[idx + 1] += err
            if x + 2 < w:
                buf[idx + 2] += err
            if y + 1 < h:
                nr = idx + w
                if x - 1 >= 0:
                    buf[nr - 1] += err
                buf[nr] += err
                if x + 1 < w:
                    buf[nr + 1] += err
            if y + 2 < h:
                buf[idx + w * 2] += err
    res = Image.new("L", (w, h))
    res.putdata(out)
    if safe_scale > 1:
        res = res.resize(orig_size, resample=Image.Resampling.NEAREST)
    return res


def eink_tone_map(img: Image.Image, holiday_gray: int = 234) -> Image.Image:
    """Map colored pastel cells to light gray and sharpen black ink for 16-gray E-Ink."""
    rgb = img.convert("RGB")
    pixels = rgb.load()
    w, h = rgb.size
    out = Image.new("L", (w, h), 255)
    out_px = out.load()

    for y in range(h):
        for x in range(w):
            r, g, b = pixels[x, y]
            mx = max(r, g, b)
            mn = min(r, g, b)
            chroma = mx - mn
            lum = (299 * r + 587 * g + 114 * b) // 1000

            if mn < 95:
                # Crisp dark text and grid borders (preserve mild anti-aliasing)
                val = max(0, min(255, int(lum * 0.72)))
            elif chroma > 35 and mx > 180 and mn > 105:
                # Colored highlight cell (e.g. DGPA pink holiday shading) -> light E-Ink tint
                val = holiday_gray
            elif lum > 242:
                val = 255
            else:
                val = lum
            out_px[x, y] = val

    return out


def kaleido3_r3_enhance(
    img: Image.Image,
    contrast: float = 1.20,
    brightness: float = 0.985,
    luma_sharpen: float = 1.8,
) -> Image.Image:
    """Apply the Kaleido 3 R3 recipe: contrast 1.20, brightness 0.985, luminance-only 1.8x sharpening.

    Processes only the Y (luminance) channel in YCbCr and keeps Cb/Cr untouched so there is
    zero saturation boost, zero color fringing, zero shadow lifting, and zero black-level lift.
    """
    ycbcr = img.convert("YCbCr")
    y, cb, cr = ycbcr.split()
    y = ImageEnhance.Contrast(y).enhance(contrast)
    y = ImageEnhance.Brightness(y).enhance(brightness)
    y = ImageEnhance.Sharpness(y).enhance(luma_sharpen)
    return Image.merge("YCbCr", (y, cb, cr)).convert("RGB")


def convert_to_standby(
    src: Path,
    dst: Path,
    size: tuple[int, int] = TARGET_SIZE,
    margin: int = 28,
    holiday_gray: int = 234,
    mode: str = "document",
    white_clip: int = 250,
    dot_scale: int = 1,
) -> None:
    with Image.open(src) as raw:
        img = ImageOps.exif_transpose(raw)
        if mode == "photo":
            trimmed = trim_dark_bars(img)
            fitted = ImageOps.fit(trimmed, size, method=Image.Resampling.LANCZOS)
            toned = eink_photo_tone(fitted)
            canvas = toned.convert("RGBA")
        elif mode == "atkinson":
            trimmed = trim_dark_bars(img)
            fitted = ImageOps.fit(trimmed, size, method=Image.Resampling.LANCZOS)
            toned = eink_atkinson_tone(fitted, white_clip=white_clip, dot_scale=dot_scale)
            canvas = toned.convert("RGBA")
        elif mode == "kaleido3":
            trimmed = trim_dark_bars(img)
            fitted = ImageOps.fit(trimmed, size, method=Image.Resampling.LANCZOS)
            enhanced = kaleido3_r3_enhance(fitted)
            canvas = enhanced.convert("RGBA")
        else:
            trimmed = trim_uniform_margin(img)
            toned = eink_tone_map(trimmed, holiday_gray=holiday_gray)
            inner_w = max(1, size[0] - margin * 2)
            inner_h = max(1, size[1] - margin * 2)
            fitted = ImageOps.contain(toned, (inner_w, inner_h), method=Image.Resampling.LANCZOS)

            canvas = Image.new("RGBA", size, (255, 255, 255, 255))
            paste_x = (size[0] - fitted.width) // 2
            paste_y = (size[1] - fitted.height) // 2
            canvas.paste(fitted.convert("RGBA"), (paste_x, paste_y))

    dst.parent.mkdir(parents=True, exist_ok=True)
    canvas.save(dst, format="PNG", optimize=True)


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Convert an image to a 1264x1680 E-Ink standby PNG for momoBOOK."
    )
    parser.add_argument("input", type=Path, help="Input image path (JPG/PNG)")
    parser.add_argument("output", type=Path, help="Output PNG path")
    parser.add_argument(
        "--mode",
        choices=("document", "photo", "atkinson", "kaleido3"),
        default="document",
        help="document: white-margin 16-gray; photo: full-bleed 16-gray dither; atkinson: 1-bit Atkinson stipple; kaleido3: color E-Ink R3 luminance recipe",
    )
    parser.add_argument(
        "--size",
        default="1264x1680",
        help="Target WxH output resolution (default: 1264x1680 for momoBOOK; override for Kaleido 3 panels)",
    )
    parser.add_argument(
        "--margin",
        type=int,
        default=28,
        help="White outer margin in pixels on 1264x1680 canvas (default: 28, document mode)",
    )
    parser.add_argument(
        "--holiday-gray",
        type=int,
        default=234,
        help="Grayscale level (0-255) for colored holiday cells (default: 234)",
    )
    parser.add_argument(
        "--white-clip",
        type=int,
        default=250,
        help="Pixels >= white-clip snap to pure white in atkinson mode (default: 250)",
    )
    parser.add_argument(
        "--dot-scale",
        type=int,
        default=1,
        choices=(1, 2),
        help="Atkinson stipple scale (1 or 2, default: 1)",
    )
    args = parser.parse_args()
    w_str, h_str = args.size.lower().split("x", 1)
    convert_to_standby(
        args.input,
        args.output,
        size=(int(w_str), int(h_str)),
        margin=args.margin,
        holiday_gray=args.holiday_gray,
        mode=args.mode,
        white_clip=args.white_clip,
        dot_scale=args.dot_scale,
    )


if __name__ == "__main__":
    main()
