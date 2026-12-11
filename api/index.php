<?php
/**
 * Keren API v1 - the one door to kerenarbel.com's content for the Android app, the MCP and the site's own pages.
 * Served at /api/v1/ (Apache rewrites every path here, see .htaccess). JSON in, `{"data": …}` out, errors as
 * `{"error": {"status", "message", "details"?}}`. Reads are public; writes (later phases) need the admin token.
 *
 *   GET    /                      this list
 *   GET    /settings              links, podcasts, versions - what the app needs on start. Not "/config":
 *                                 SiteGround's proxy answers 403 to any address ending in "config" (2026-12-11).
 *   GET    /feed?limit=           what's new: articles and podcast episodes, newest first
 *   GET    /events?past=1&limit=  the events on the site's pages, upcoming (past=1 adds the past ones); read-only -
 *                                 they are edited on the pages through the yossishani.com MCP (keren-site.php)
 *   GET    /events/{id}           e.g. event:2026-12-23-1a2b3
 *   GET    /articles?limit=&offset=
 *   GET    /articles/{slug}       with html and text
 *   GET    /podcasts              the shows
 *   GET    /podcasts/{id}?limit=&offset=   a show and its episodes
 *   GET    /episodes/{guid}
 *   GET    /links/{tag}           where a site short link (/l/<tag>) goes
 *
 *   The app's own data (AppStore, `keren_app_*` tables). (token) = needs `Authorization: Bearer <admin_token>`;
 *   a GET with the token also shows drafts.
 *   GET    /playlists             published playlists (no items)
 *   GET    /playlists/{id}        with its items resolved: [{id, note, type, item}] (item null if gone)
 *   POST   /playlists             (token) {title, subtitle?, description?, image_url?, kind?, is_published?, sort_order?}
 *   PATCH  /playlists/{id}        (token) the fields given
 *   PUT    /playlists/{id}/items  (token) {items: ["episode:…", {id: "talk:…", note: "…"}, …]} - the whole list, in order
 *   DELETE /playlists/{id}        (token)
 *   GET    /talks, /talks/{id}    audio that is not a podcast episode
 *   POST   /talks                 (token) {title, audio_url, description?, duration?, recorded_on?, teachers?, source_url?, image_url?}
 *   PATCH  /talks/{id}            (token)
 *   DELETE /talks/{id}            (token) refused (409) while a playlist holds it
 *   GET    /messages?limit=&since=  broadcasts, newest first
 *   GET    /messages/{id}
 *   POST   /messages              (token) {title, body, url?, item_id?} - saved; the push goes out in phase 4
 *   DELETE /messages/{id}         (token)
 */
declare(strict_types=1);

use Keren\{ApiError, AppStore, Db, Http, Podcasts, Source, WordPressSource};

date_default_timezone_set('Asia/Jerusalem');
mb_internal_encoding('UTF-8');

require __DIR__ . '/src/Http.php';
require __DIR__ . '/src/Source.php';
require __DIR__ . '/src/Content.php';
require __DIR__ . '/src/Db.php';
require __DIR__ . '/src/AppStore.php';
require __DIR__ . '/src/EventsPage.php';
require __DIR__ . '/src/WordPressSource.php';
require __DIR__ . '/src/Podcasts.php';

const API_VERSION = '1.0.0';

$config = require __DIR__ . '/config.php';

$method = $_SERVER['REQUEST_METHOD'] ?? 'GET';
if ($method === 'OPTIONS') {
    header('Access-Control-Allow-Origin: *');
    header('Access-Control-Allow-Methods: GET, POST, PATCH, PUT, DELETE, OPTIONS');
    header('Access-Control-Allow-Headers: Authorization, Content-Type, If-None-Match');
    header('Access-Control-Max-Age: 86400');
    http_response_code(204);
    exit;
}

// The path after the API's own folder, e.g. "events/3".
$base = rtrim(str_replace('\\', '/', dirname($_SERVER['SCRIPT_NAME'] ?? '/')), '/');
// Not parse_url(): it returns false for a path ending in ":<digits>" (it takes "message:5" for a port).
$path = rawurldecode(explode('?', $_SERVER['REQUEST_URI'] ?? '/', 2)[0] ?: '/');
if ($base !== '' && str_starts_with($path, $base)) {
    $path = substr($path, strlen($base));
}
$path = trim(preg_replace('#^/?index\.php#', '', $path), '/');
$seg = $path === '' ? [] : explode('/', $path);

$source = null;
$src = function () use (&$source, $config): Source {
    if ($source === null) {
        $source = match ($config['source']) {
            'wordpress' => WordPressSource::fromConfig($config),
            default => throw new RuntimeException('Unknown source ' . $config['source']),
        };
    }
    return $source;
};
$store = null;
$app = function () use (&$store, $config): AppStore {
    return $store ??= new AppStore(Db::get($config)->pdo);
};
$podcasts = new Podcasts($config['podcasts'], $config['cache_dir'], (int) $config['podcast_ttl']);

try {
    $route = $method . ' ' . ($seg[0] ?? '') . (isset($seg[1]) ? '/*' : '') . (isset($seg[2]) ? '/' . $seg[2] : '') . (isset($seg[3]) ? '/*' : '');
    $admin = isAdmin($config);
    switch ($route) {
        case 'GET ':
            Http::json([
                'name' => 'Keren API', 'version' => API_VERSION,
                'endpoints' => ['settings', 'feed', 'events', 'events/{id}', 'articles', 'articles/{slug}', 'podcasts', 'podcasts/{id}', 'episodes/{guid}', 'links/{tag}', 'playlists', 'playlists/{id}', 'talks', 'talks/{id}', 'messages', 'messages/{id}'],
            ], maxAge: 3600);

        case 'GET settings':
            Http::json([
                'api_version'     => API_VERSION,
                'min_app_version' => (int) $config['min_app_version'],
                'site_url'        => $config['site_url'],
                'links'           => $config['links'],
                'podcasts'        => array_map(fn($s) => array_intersect_key($s, array_flip(['id', 'title', 'author', 'image_url', 'spotify_url', 'episode_count', 'latest_date'])), $podcasts->shows()),
            ], maxAge: 600);

        case 'GET feed':
            $limit = Http::intParam('limit', 30, 1, 100);
            Http::json(feed($src(), $podcasts, $app(), $limit), maxAge: 300);

        case 'GET events':
            $limit = isset($_GET['limit']) ? Http::intParam('limit', 50, 1, 500) : null;
            Http::json($src()->events(!empty($_GET['past']), $limit), maxAge: 300);

        case 'GET events/*':
            $ev = $src()->event($seg[1]);
            if (!$ev) {
                throw new ApiError(404, 'No such event');
            }
            Http::json($ev, maxAge: 300);

        case 'GET articles':
            $limit = Http::intParam('limit', 20, 1, 100);
            $offset = Http::intParam('offset', 0, 0, 100000);
            $page = $src()->articles($limit, $offset);
            Http::json($page['items'], maxAge: 600, meta: ['total' => $page['total'], 'limit' => $limit, 'offset' => $offset]);

        case 'GET articles/*':
            $slug = preg_replace('/^article:/', '', $seg[1]);
            $a = $src()->article($slug);
            if (!$a) {
                throw new ApiError(404, 'No such article');
            }
            Http::json($a, maxAge: 600);

        case 'GET podcasts':
            Http::json($podcasts->shows(), maxAge: 600);

        case 'GET podcasts/*':
            $show = $podcasts->show($seg[1]);
            if (!$show) {
                throw new ApiError(404, 'No such podcast');
            }
            $limit = Http::intParam('limit', 500, 1, 500);
            $offset = Http::intParam('offset', 0, 0, 100000);
            $show['episodes'] = array_slice($show['episodes'], $offset, $limit);
            Http::json($show, maxAge: 600, meta: ['total' => $show['episode_count'], 'limit' => $limit, 'offset' => $offset]);

        case 'GET episodes/*':
            $ep = $podcasts->episode($seg[1]);
            if (!$ep) {
                throw new ApiError(404, 'No such episode');
            }
            Http::json($ep, maxAge: 600);

        case 'GET links/*':
            $tag = $seg[1];
            $dest = $config['static_short_links'][$tag] ?? $src()->shortLink($tag);
            if (!$dest) {
                throw new ApiError(404, 'No such link');
            }
            Http::json(['tag' => $tag, 'url' => rtrim($config['site_url'], '/') . '/l/' . rawurlencode($tag), 'destination' => $dest], maxAge: 3600);

        // ------------------------------------------------ playlists
        case 'GET playlists':
            Http::json($app()->playlists($admin), maxAge: $admin ? 0 : 300);

        case 'GET playlists/*':
            $pl = $app()->playlist($seg[1], $admin) ?? throw new ApiError(404, 'No such playlist');
            $pl['items'] = array_map(fn($it) => $it + ['type' => strstr($it['id'], ':', true), 'item' => resolveItem($it['id'], $src, $podcasts, $app)], $pl['items']);
            Http::json($pl, maxAge: $admin ? 0 : 300);

        case 'POST playlists':
            Http::requireAdmin($config);
            Http::json($app()->createPlaylist(Http::body()), 201);

        case 'PATCH playlists/*':
            Http::requireAdmin($config);
            Http::json($app()->updatePlaylist($seg[1], Http::body()));

        case 'PUT playlists/*/items':
            Http::requireAdmin($config);
            $items = Http::body()['items'] ?? null;
            if (!is_array($items)) {
                throw new ApiError(400, 'Expected {"items": [...]}');
            }
            Http::json($app()->setItems($seg[1], $items, fn($id) => resolveItem($id, $src, $podcasts, $app) !== null));

        case 'DELETE playlists/*':
            Http::requireAdmin($config);
            $app()->deletePlaylist($seg[1]) || throw new ApiError(404, 'No such playlist');
            Http::json(['deleted' => true]);

        // ------------------------------------------------ talks
        case 'GET talks':
            Http::json($app()->talks(), maxAge: 300);

        case 'GET talks/*':
            Http::json($app()->talk($seg[1]) ?? throw new ApiError(404, 'No such talk'), maxAge: 300);

        case 'POST talks':
            Http::requireAdmin($config);
            Http::json($app()->createTalk(Http::body()), 201);

        case 'PATCH talks/*':
            Http::requireAdmin($config);
            Http::json($app()->updateTalk($seg[1], Http::body()));

        case 'DELETE talks/*':
            Http::requireAdmin($config);
            $app()->deleteTalk($seg[1]) || throw new ApiError(404, 'No such talk');
            Http::json(['deleted' => true]);

        // ------------------------------------------------ messages
        case 'GET messages':
            Http::json($app()->messages(Http::intParam('limit', 30, 1, 200), isset($_GET['since']) ? (string) $_GET['since'] : null), maxAge: 60);

        case 'GET messages/*':
            Http::json($app()->message($seg[1]) ?? throw new ApiError(404, 'No such message'), maxAge: 300);

        case 'POST messages':
            Http::requireAdmin($config);
            Http::json($app()->createMessage(Http::body(), fn($id) => resolveItem($id, $src, $podcasts, $app) !== null), 201);

        case 'DELETE messages/*':
            Http::requireAdmin($config);
            $app()->deleteMessage($seg[1]) || throw new ApiError(404, 'No such message');
            Http::json(['deleted' => true]);

        default:
            $known = ['', 'settings', 'feed', 'events', 'articles', 'podcasts', 'episodes', 'links', 'playlists', 'talks', 'messages'];
            throw new ApiError(in_array($seg[0] ?? '', $known, true) ? 405 : 404, 'Not found: ' . $method . ' /' . $path);
    }
} catch (ApiError $e) {
    Http::error($e->status, $e->getMessage(), $e->details);
} catch (Throwable $e) {
    error_log('[keren-api] ' . $e::class . ': ' . $e->getMessage() . ' @ ' . $e->getFile() . ':' . $e->getLine());
    Http::error(500, 'Server error');
}

// ---------------------------------------------------------------------------

/** Whether the request carries the admin token (reads then include drafts). */
function isAdmin(array $config): bool
{
    try {
        Http::requireAdmin($config);
        return true;
    } catch (ApiError) {
        return false;
    }
}

/**
 * What an item id points at, in its list shape (an article without its html/text), or null when it is gone.
 * Used to fill in playlists and to refuse ids that point at nothing.
 */
function resolveItem(string $id, callable $src, Podcasts $podcasts, callable $app): ?array
{
    [$type, $key] = array_pad(explode(':', $id, 2), 2, '');
    if ($key === '') {
        return null;
    }
    switch ($type) {
        case 'episode':
            return $podcasts->episode($key);
        case 'talk':
            return $app()->talk($key);
        case 'article':
            $a = $src()->article($key);
            if ($a) {
                unset($a['html'], $a['text']);
            }
            return $a;
        case 'event':
            return $src()->event($key);
        case 'playlist':
            return $app()->playlist($key, false);
    }
    return null;
}

/**
 * What's new, newest first: articles by publication, podcast episodes by release, and Keren's messages. Events are
 * not here - they have no "announced" date on the pages; the app shows the upcoming ones on their own.
 */
function feed(Source $source, Podcasts $podcasts, AppStore $store, int $limit): array
{
    $entries = [];
    foreach ($source->articles($limit, 0)['items'] as $a) {
        $entries[] = ['type' => 'article', 'date' => $a['date'], 'item' => $a];
    }
    foreach (array_slice($podcasts->allEpisodes(), 0, $limit) as $ep) {
        $entries[] = ['type' => 'episode', 'date' => $ep['date'], 'item' => $ep];
    }
    foreach ($store->messages($limit) as $m) {
        $entries[] = ['type' => 'message', 'date' => $m['date'], 'item' => $m];
    }
    usort($entries, fn($a, $b) => strtotime($b['date']) <=> strtotime($a['date']));
    return array_slice($entries, 0, $limit);
}
