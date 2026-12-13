from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageOps


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "design" / "icon-source.jpg"
RES = ROOT / "app" / "src" / "main" / "res"
CANVAS = (244, 246, 248, 255)


def main() -> None:
    original = Image.open(SOURCE).convert("RGB")
    portrait = ImageOps.fit(
        original,
        (900, 900),
        method=Image.Resampling.LANCZOS,
        centering=(0.5, 0.49),
    )

    red, green, blue = portrait.split()
    darkest = ImageChops.darker(ImageChops.darker(red, green), blue)
    alpha = darkest.point(
        lambda value: 0
        if value >= 249
        else max(0, min(255, (250 - value) * 8))
    )
    foreground = portrait.convert("RGBA")
    foreground.putalpha(alpha)

    adaptive = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
    adaptive.alpha_composite(foreground, (62, 62))
    foreground_dir = RES / "drawable-nodpi"
    foreground_dir.mkdir(parents=True, exist_ok=True)
    adaptive.save(foreground_dir / "ic_launcher_foreground.png", optimize=True)

    legacy = Image.new("RGBA", (1024, 1024), CANVAS)
    legacy.alpha_composite(adaptive)
    square_mask = Image.new("L", (1024, 1024), 0)
    ImageDraw.Draw(square_mask).rounded_rectangle(
        (4, 4, 1020, 1020), radius=176, fill=255
    )
    legacy.putalpha(square_mask)
    round_icon = Image.new("RGBA", (1024, 1024), CANVAS)
    round_icon.alpha_composite(adaptive)
    circle_mask = Image.new("L", (1024, 1024), 0)
    ImageDraw.Draw(circle_mask).ellipse((4, 4, 1020, 1020), fill=255)
    round_icon.putalpha(circle_mask)
    round_icon.putalpha(circle_mask)
    for density, size in (
        ("mdpi", 48),
        ("hdpi", 72),
        ("xhdpi", 96),
        ("xxhdpi", 144),
        ("xxxhdpi", 192),
    ):
        target = RES / f"mipmap-{density}"
        target.mkdir(parents=True, exist_ok=True)
        legacy.resize((size, size), Image.Resampling.LANCZOS).save(
            target / "ic_launcher.png", optimize=True
        )
        round_icon.resize((size, size), Image.Resampling.LANCZOS).save(
            target / "ic_launcher_round.png", optimize=True
        )

    legacy.resize((512, 512), Image.Resampling.LANCZOS).save(
        ROOT / "design" / "icon-preview.png", optimize=True
    )
    legacy.resize((256, 256), Image.Resampling.LANCZOS).save(
        foreground_dir / "app_header_icon.png", optimize=True
    )


if __name__ == "__main__":
    main()
