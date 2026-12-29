Every feature already has an automatic generated preview animation.
Drop real media into assets/previews/<featureId>/ to override it.

Folder layout:
  assets/previews/<featureId>/

Supported files:
  Images (shown in dialog; animated GIF / animated WebP autoplay + loop):
    1.webp, 2.webp, 1.png, 2.jpg, 1.gif ...
  Video (muted, loops, 3–6 seconds recommended):
    preview.mp4 or preview.webm

Examples:
  assets/previews/gamecube_unlock/1.webp
  assets/previews/crt_screen_off/preview.mp4
  assets/previews/clean_package_installer/1.gif

Notes:
  - If both images and a video exist, the dialog shows Screenshot / Video tabs.
  - If only a video exists, the dialog opens the video tab automatically.
  - Animated WebP is recommended over GIF: smaller files and full color.
  - Target size: ~100–300 KB per GIF/WebP, ~300–800 KB per video.
  - Feature ids are the constants in model/FeatureRegistry.kt.
