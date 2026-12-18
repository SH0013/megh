# Megh brand

The companion app and site use a two-tone cloud with a white play button and lowercase
`megh` in Sora SemiBold.

| Colour | Hex | Use |
|---|---|---|
| Night | `#120D2E` | Icon and banner background (the app itself is pure black, for OLED) |
| Indigo | `#5B3DF5` | Main cloud puff, primary actions |
| Lilac | `#9A86FF` | Side puffs, focus and accents |
| White | `#FFFFFF` | Play button, wordmark |

- `megh-mark.svg`, `megh-icon.svg`, `megh-lockup.svg`: masters.
- `generate-icons.ps1`: renders launcher PNGs and TV banners into both apps
  and `megh-icon.png` / `megh-lockup.png` here. Windows only (GDI+). Re-run it
  after changing the mark. Use `-TvOnly` to render just the TV assets.
  RepoConsistencyTest checks the companion cloud and site palette against these
  masters. It separately checks the TV theme and the aspect ratio and colours
  of each TV launcher image.
- `megh-fire-tv.png` is the opaque 1280 × 720 Fire TV Appstore icon.
- The TV banner is a white M on a black 16:9 rectangle. Fire OS 6 squeezes sideloaded icons into a square, so the launcher PNG uses a transparent canvas with a wider white M. The system tile shows through the edges. Keep megh-tv.svg and Draw-TvTile in sync. Startup stays black.
- `fonts/`: Sora static TTFs (SIL Open Font License), the source for `res/font`.
