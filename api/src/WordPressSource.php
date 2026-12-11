<?php
namespace Keren;

/**
 * The WordPress adapter: reads kerenarbel.com's database directly (no WordPress bootstrap - fast, and it keeps
 * working the same way while the site is replaced).
 *   events   - the /activities and front pages' Elementor widgets (EventsPage); NOT the keren-events plugin's table
 *   articles - published posts (classic / Elementor content, see Content)
 *   links    - the url-shortener plugin's table (<prefix>url_shortener)
 */
final class WordPressSource implements Source
{
    private ?string $permalinkStructure = null;
    private ?array $events = null;

    public function __construct(
        private \PDO $db,
        private string $prefix,
        private Content $content,
        private string $siteUrl,
        private string $uploadsUrl,
    ) {
    }

    public static function fromConfig(array $config): self
    {
        $db = Db::get($config);
        return new self($db->pdo, $db->wpPrefix, new Content($config['site_url']), $config['site_url'], $config['uploads_url']);
    }

    private function t(string $name): string
    {
        return '`' . $this->prefix . $name . '`';
    }

    // ---------------------------------------------------------------- events

    /** Read-only: the events pages (see EventsPage). Upcoming ones unless $includePast; page (date) order. */
    public function events(bool $includePast = false, ?int $limit = null): array
    {
        if ($this->events === null) {
            $this->events = (new EventsPage(fn(int $id) => $this->meta($id, ['_elementor_data'])['_elementor_data'] ?? null))->events();
        }
        $list = $includePast ? $this->events : array_values(array_filter($this->events, fn($e) => !$e['past']));
        return $limit ? array_slice($list, 0, $limit) : $list;
    }

    public function event(string $id): ?array
    {
        $id = str_starts_with($id, 'event:') ? $id : 'event:' . $id;
        foreach ($this->events(true) as $e) {
            if ($e['id'] === $id) {
                return $e;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- articles

    public function articles(int $limit, int $offset): array
    {
        $total = (int) $this->db->query('SELECT COUNT(*) FROM ' . $this->t('posts') . " WHERE post_type = 'post' AND post_status = 'publish'")->fetchColumn();
        $st = $this->db->prepare('SELECT ID, post_name, post_title, post_date, post_modified, post_excerpt, post_content FROM '
            . $this->t('posts') . " WHERE post_type = 'post' AND post_status = 'publish' ORDER BY post_date DESC, ID DESC LIMIT ? OFFSET ?");
        $st->execute([$limit, $offset]);
        $rows = $st->fetchAll();
        $images = $this->featuredImages(array_column($rows, 'ID'));
        $items = [];
        foreach ($rows as $r) {
            // The list's excerpt and reading time come from post_content: Elementor keeps a plain copy there,
            // close enough for a summary, and it saves reading every post's builder data.
            $clean = $this->content->clean($r['post_content']);
            $items[] = $this->articleRow($r, $clean['text'], $images[$r['ID']] ?? null);
        }
        return ['items' => $items, 'total' => $total];
    }

    public function article(string $slug): ?array
    {
        $st = $this->db->prepare('SELECT ID, post_name, post_title, post_date, post_modified, post_excerpt, post_content FROM '
            . $this->t('posts') . " WHERE post_type = 'post' AND post_status = 'publish' AND post_name IN (?, ?) LIMIT 1");
        $st->execute([$slug, self::wpSlug($slug)]);
        $r = $st->fetch();
        if (!$r) {
            return null;
        }
        $builder = $this->meta((int) $r['ID'], ['_elementor_edit_mode', '_elementor_data']);
        $elementor = ($builder['_elementor_edit_mode'] ?? '') === 'builder' ? ($builder['_elementor_data'] ?? null) : null;
        $clean = $this->content->clean($r['post_content'], $elementor);
        $images = $this->featuredImages([$r['ID']]);
        return $this->articleRow($r, $clean['text'], $images[$r['ID']] ?? null) + ['html' => $clean['html'], 'text' => $clean['text']];
    }

    /** WordPress stores non-Latin slugs percent-encoded in lower case. */
    private static function wpSlug(string $slug): string
    {
        return strtolower(rawurlencode($slug));
    }

    private function articleRow(array $r, string $text, ?string $image): array
    {
        $slug = rawurldecode($r['post_name']);
        $excerpt = trim(Content::plain($r['post_excerpt'] ?? ''));
        return [
            'id'              => 'article:' . $slug,
            'slug'            => $slug,
            'title'           => Content::plain($r['post_title']),
            'date'            => date('c', strtotime($r['post_date'])),
            'modified'        => date('c', strtotime($r['post_modified'])),
            'excerpt'         => $excerpt !== '' ? $excerpt : Content::excerpt($text),
            'image_url'       => $image,
            'url'             => $this->permalink($r),
            'reading_minutes' => Content::readingMinutes($text),
            'audio_url'       => null,          // phase 4: the ElevenLabs reading
        ];
    }

    /** @return array<int,string> post ID → image URL */
    private function featuredImages(array $ids): array
    {
        if (!$ids) {
            return [];
        }
        $in = implode(',', array_fill(0, count($ids), '?'));
        $st = $this->db->prepare('SELECT t.post_id, f.meta_value AS file FROM ' . $this->t('postmeta') . ' t JOIN ' . $this->t('postmeta')
            . " f ON f.post_id = t.meta_value AND f.meta_key = '_wp_attached_file' WHERE t.meta_key = '_thumbnail_id' AND t.post_id IN ($in)");
        $st->execute(array_values($ids));
        $out = [];
        foreach ($st->fetchAll() as $row) {
            $out[$row['post_id']] = rtrim($this->uploadsUrl, '/') . '/' . ltrim($row['file'], '/');
        }
        return $out;
    }

    private function meta(int $postId, array $keys): array
    {
        $in = implode(',', array_fill(0, count($keys), '?'));
        $st = $this->db->prepare('SELECT meta_key, meta_value FROM ' . $this->t('postmeta') . " WHERE post_id = ? AND meta_key IN ($in)");
        $st->execute([$postId, ...$keys]);
        return array_column($st->fetchAll(), 'meta_value', 'meta_key');
    }

    private function permalink(array $r): string
    {
        if ($this->permalinkStructure === null) {
            $st = $this->db->prepare('SELECT option_value FROM ' . $this->t('options') . " WHERE option_name = 'permalink_structure'");
            $st->execute();
            $this->permalinkStructure = (string) $st->fetchColumn();
        }
        $base = rtrim($this->siteUrl, '/');
        if ($this->permalinkStructure === '') {
            return "$base/?p={$r['ID']}";
        }
        $ts = strtotime($r['post_date']);
        $path = strtr($this->permalinkStructure, [
            '%year%' => date('Y', $ts), '%monthnum%' => date('m', $ts), '%day%' => date('d', $ts),
            '%postname%' => $r['post_name'], '%post_id%' => $r['ID'], '%category%' => 'uncategorized',
        ]);
        return $base . $path;
    }

    // ---------------------------------------------------------------- links

    public function shortLink(string $tag): ?string
    {
        try {
            $st = $this->db->prepare('SELECT destination FROM ' . $this->t('url_shortener') . ' WHERE tag = ? AND is_active = 1');
            $st->execute([$tag]);
            $v = $st->fetchColumn();
            return $v === false ? null : $v;
        } catch (\PDOException) {
            return null;                        // plugin not installed
        }
    }
}
