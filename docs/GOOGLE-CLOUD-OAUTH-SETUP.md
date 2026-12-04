# Running your own copy: Google Cloud setup

Only needed if you build Megh with your own Google project instead of using
the published sign-in page. Which permissions the page asks for, and that the
page, the TV build and the privacy policy agree, is checked by
`core/.../RepoConsistencyTest.kt`, not described here.

1. **Project:** create one at [console.cloud.google.com](https://console.cloud.google.com)
   and enable the **Google Drive API**.
2. **Branding** (Google Auth Platform): app name, support email, homepage and
   privacy policy on a domain you control (GitHub Pages works: publish
   `site/`), and that domain under *Authorised domains*.
3. **Data access:** add the scopes in `site/link.html` (`SCOPES`):
   `drive.readonly` (Restricted: the reason for the 100-user cap until
   verified, see `ACCESS.md`) and `drive.appdata` (non-sensitive).
4. **Clients:** create one OAuth client of type **Web application**, with your
   page's `link.html` address as its only *Authorised redirect URI*. Not
   Android, and not "TVs and Limited Input devices": Google's device flow only
   grants per-file access, which can't show a library.
5. **Wire it up:**
   - `site/link.html`: your client ID, redirect address and relay.
   - `local.properties` (never committed): `megh.webClientId`,
     `megh.webClientSecret`, and `megh.tmdbToken` for posters.
   - `gradle.properties`: `meghLinkUrl` (your page, without `.html`) and,
     if you run your own [ntfy](https://ntfy.sh) relay, `meghRelayUrl`.
6. **Audience:** *In production* lets anyone sign in (up to 100 people while
   unverified); *Testing* limits sign-in to the test users you list.
