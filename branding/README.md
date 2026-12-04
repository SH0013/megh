# Megh brand

**Mark:** a two-tone cloud with a white play button. **Wordmark:** lowercase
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
  after changing the mark. Adaptive icons and in-app logos are vector drawables
  in each app (`res/drawable/ic_megh_mark.xml`, `ic_launcher_foreground.xml`);
  keep them in step with the mark by hand.
- `fonts/`: Sora static TTFs (SIL Open Font License), the source for `res/font`.
