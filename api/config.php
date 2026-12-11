<?php
/**
 * Keren API configuration. Secrets and per-machine values go in config.local.php (never shipped, see .gitignore):
 * it returns an array merged over this one.
 *
 * Production reads the database login from WordPress's own wp-config.php ('wp_config'), so the password lives
 * in one place. Locally (Docker) the KEREN_DB_* environment variables give it instead.
 */
$config = [
    'source' => 'wordpress',                      // the content adapter; a new site gets its own (see src/Source.php)

    'db' => [
        'host'    => getenv('KEREN_DB_HOST') ?: 'localhost',
        'port'    => (int) (getenv('KEREN_DB_PORT') ?: 3306),
        'name'    => getenv('KEREN_DB_NAME') ?: '',
        'user'    => getenv('KEREN_DB_USER') ?: '',
        'pass'    => getenv('KEREN_DB_PASS') ?: '',
        'prefix'  => 'wp_',
    ],
    'wp_config' => null,                          // e.g. __DIR__ . '/../../wp-config.php' on the server

    'site_url'    => 'https://kerenarbel.com',
    'uploads_url' => 'https://kerenarbel.com/wp-content/uploads',

    // The two podcasts. 'id' is permanent: the app's library stores items by it.
    'podcasts' => [
        [
            'id'      => 'dharma-talks',
            'rss'     => 'https://anchor.fm/s/febe3a30/podcast/rss',
            'spotify' => 'https://open.spotify.com/show/5ndXSEo0U7w1HTJ97F0QHN',
        ],
        [
            'id'      => 'walking-the-path',
            'rss'     => 'https://anchor.fm/s/da14ecb0/podcast/rss',
            'spotify' => null,
        ],
    ],
    'podcast_ttl' => 3600,                        // seconds an RSS copy is kept before it is fetched again

    // Links the app shows. The WhatsApp button opens the site's short link, never the group itself,
    // so the group can change on the site without an app update.
    'links' => [
        'whatsapp' => 'https://kerenarbel.com/l/whatsapp',
        'site'     => 'https://kerenarbel.com',
        'contact'  => 'https://kerenarbel.com/contact/',
        'dana'     => 'https://kerenarbel.com/dana/',
    ],
    // Short links handled by the site's .htaccess router, not by the url-shortener plugin's table.
    'static_short_links' => [
        'whatsapp' => 'https://chat.whatsapp.com/DBtR03daIT1JcVuaeojg9v',
    ],

    'admin_token' => '',                          // Bearer token for writes (events now; playlists/messages later)
    'cache_dir'   => __DIR__ . '/cache',
    'min_app_version' => 1,
];

if (is_file(__DIR__ . '/config.local.php')) {
    $config = array_replace_recursive($config, require __DIR__ . '/config.local.php');
}
return $config;
