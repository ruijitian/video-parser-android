# Launcher icon assets

- `icon-source.jpg` is the user-provided blue line-art character portrait.
- `generate-icon.py` crops the portrait, makes near-white paper transparent for the adaptive foreground, and exports rounded-square and circular legacy density variants.
- `icon-preview.png` previews the launcher treatment on the light canvas color (`#F4F6F8`).
- Generated Android resources are under `app/src/main/res/drawable-nodpi`, `mipmap-*` and `mipmap-anydpi-v26`. The in-app header uses `drawable-nodpi/app_header_icon.png`, clipped to a circle. System light/dark mode affects the app UI rather than recoloring this artwork.

## Rights and replacement

The original illustration and depicted character remain subject to their respective rights. No separate authorization or transferable artwork license has been established by this repository. The root MIT license covers the generation script, not the illustration or derived PNGs. For your own redistribution, replace `icon-source.jpg` with artwork you own or are authorized to use, then regenerate all icon resources.

Regenerate with Python 3 and Pillow 12 or later (not required for normal APK builds):

```powershell
python -m pip install 'Pillow>=12'
python design/generate-icon.py
```

Review the crop and transparency against your chosen source. Commit the updated source and generated resources together; do not include pip caches or a local virtual environment.
