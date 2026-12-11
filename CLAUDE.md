# Keren app - Android app + API for kerenarbel.com

Owner's goal (2026-12-11): a Kotlin Android app for Keren Arbel's site (kerenarbel.com, WordPress 7.2 + Elementor
on SiteGround). Features: follow Keren's activity, her two podcasts, articles with ElevenLabs audio, meditation bell,
retreat playlists, "My Library" (people collect things to listen to), offline + downloads, broadcast messages
from the site, WhatsApp join, YouTube pages (keep on YouTube + extract audio), no login for now.

## Architecture
- **Keren API** (`/api/v1/`, standalone PHP, outside WordPress) with a **WordPress adapter** now; the site will be
  replaced later by a Claude-built site, so the app, the MCP and the site's events page talk only to this API.
- **MCP** on the same API (events, playlists, messages, article audio): read open, writes need a token.
- App: Kotlin + Compose + Media3, same setup as `../yossishani/android-app` (build in WSL via build.sh pattern).
  Tabs: בית · האזנה · קריאה · פעמון · הספרייה שלי. Library is on-device first (sync code later).

## Sources
- Podcast 1: "קרן ארבל - אוסף שיחות על הדרך והמדיטציה הבודהיסטית" - https://anchor.fm/s/febe3a30/podcast/rss
  (Spotify show 5ndXSEo0U7w1HTJ97F0QHN)
- Podcast 2: "קרן ארבל ושחר מתן בשיחות על עומק הדרך הבודהיסטית" - https://anchor.fm/s/da14ecb0/podcast/rss
- WhatsApp: https://kerenarbel.com/l/whatsapp (.htaccess router; not in the url_shortener table) - the app opens
  the short link, never the group link, so the target can change on the site.
- **Events = the two pages, not a table** (found 2026-12-11): hand-built HTML in Elementor HTML widgets -
  `/activities` (page 34, widget 63d12bc, by year) and the front page (5131, 88d87c5, a few chosen; may hold one
  /activities lacks). They are EDITED by the existing MCP on yossishani.com (`yossishani/p/mcp/keren-site.php`:
  save_site_event, backups, undo; OAuth, admins only). The API only reads them (`api/src/EventsPage.php`, a port of
  keren-site.php's parser - same ids, change both if the markup changes).
  The `keren-events` plugin table (`wp_keren_events`) is NOT on the site (no shortcode used, stale since 2026-04) - ignore it.
- Short links: plugin `url-shortener`, table `wp_url_shortener` (tag, destination, is_active).
- Articles: 28 published `post`s (2010-2026), one category. Pages are Elementor (content in `_elementor_data`
  postmeta, not post_content) - YouTube embeds (~24 videos) live there.

## Keren API (`api/`, phases 1-2 done 2026-12-11)
- Will be served at `https://kerenarbel.com/api/v1/` (a real folder; WordPress's rewrite skips existing dirs).
  Locally `http://localhost:8095/api/v1/` (container `keren-api`, PHP 8.2 = production, `./api` mounted).
- `index.php` routes (the endpoint list is its header comment); `src/Source.php` is the adapter interface,
  `src/WordPressSource.php` the WordPress one (reads the DB directly, no WP bootstrap), `src/Content.php` turns
  classic / Elementor / full-HTML-document articles into clean HTML + plain text (the text is what TTS reads),
  `src/Podcasts.php` reads the RSS feeds with a file cache in `api/cache/` (stale copy served if Spotify fails).
- IDs are permanent and prefixed (`article:<slug>`, `event:<date>-<hash5>`, `episode:<guid>`) - the app's library keeps
  them, so a new backend must produce the same ones.
- **App data (phase 2, 2026-12-11)**: `src/AppStore.php` - playlists (+ ordered items), talks (audio that is not a
  podcast episode), messages (broadcasts; `push_status` pending until phase 4 sends them). Own tables `keren_app_*`
  (created on first use, UTC times) - independent of WordPress, they move as they are when the site is replaced.
  Playlist items must resolve (episode / talk / article) when saved; a talk in a playlist cannot be deleted (409).
  `src/Db.php` is the one connection for both WordPress's tables and these.
- Writes need `Authorization: Bearer <token>`: `admin_token` from `api/config.local.php` (not shipped), or on the
  server `sha256('keren-app-api|' . AUTH_KEY)` read from wp-config.php - what the MCP sends. On the server,
  config.local.php sets `'wp_config'` so the DB login and AUTH_KEY come from WordPress.
- **MCP**: tools in the existing yossishani.com MCP, `yossishani/p/mcp/keren-app.php` (find_app_items, playlists,
  talks, send_app_message ...). Events are edited by its keren-site.php. Test: `yossishani/tools/ui-test/keren-app/run.sh`.
- Test: `python3 tools/api-test.py` (local only).

## Local dev
- Site backup (All-in-One WP Migration, 2026-12-11) extracted to `D:\git\kerenarbel` (wp-content + database.sql).
  C: is nearly full - keep large data on D:.
- DB: `docker compose up -d` here → MySQL 8.4 (production's version), container `keren-db`, 127.0.0.1:3311,
  root / keren-dev, database `kerenarbel`, prefix `wp_`.
- Re-import: the dump uses `SERVMASK_PREFIX_` for the table prefix and needs a relaxed sql_mode (zero dates):
  `{ echo "SET SESSION sql_mode='NO_ENGINE_SUBSTITUTION';"; sed 's/SERVMASK_PREFIX_/wp_/g' /mnt/d/git/kerenarbel/database.sql; } | docker exec -i keren-db mysql -uroot -pkeren-dev --default-character-set=utf8mb4 kerenarbel`

## Deploy
- API: `./deploy-api.sh` (dry run: runs the local tests, lists what would change, writes nothing) then
  `./deploy-api.sh --run` → `public_html/api/v1/`, then checks the live endpoints. Ships `api/` minus
  config.local.php and cache contents; the first --run creates the server's config.local.php (only
  `'wp_config' => dirname(__DIR__, 2) . '/wp-config.php'`), never overwrites it.
- MCP tools (yossishani repo): `./p/sync-to-kerenarbel.sh -p p` then `--run -m "…"` - ships p/mcp/keren-app.php.
  Deploy the API first: the tools call it.

## App look (2026-12-11, owner-approved direction)
- Art package (ChatGPT, `D:\downloads-new\keren_android_art_package.zip`): six decorative images in
  `res/drawable-nodpi/art_*.webp` - never presented as real venues. Palette in `ui/Theme.kt` (`Palette`).
- Night (deep olive + gold) is the default; day (warm ivory, olive, terracotta) via the moon/sun button (Home, articles).
- Each tab opens with artwork fading into the page and a wave (`ArtHeader`, `WaveEdge`; its gold line kept faint -
  owner: "too strong"). Picture cards (practice tiles, featured article, sitting) stay dark in both themes.
- Articles have no images: `artFor(id)` gives each one from the art set (in list order on the Reading tab).
- Main actions (play, start) are `Palette.Gold` with a dark mark in both themes. Reading pages stay plain.
- Hebrew wording: the bell's buttons are התחלה / הפסקה; "מדיטציה", not "ישיבה"/"לשבת".
- Portrait only. Use real content only: no invented topics, recommendations or event photos.
