<?php
namespace Keren;

/**
 * The app's own data, in `keren_app_*` tables next to WordPress's (same database) but independent of it: when the
 * site is replaced these tables move as they are.
 *
 *   playlists  Keren's curated lists - retreat collections, themes (owner: "playlists of talks keren will collect
 *              for longer retreats"). Items are ids of anything playable or readable: episode:… talk:… article:…
 *   talks      audio that is not a podcast episode: a retreat talk uploaded to the site, a YouTube talk's audio
 *   messages   broadcasts to everyone with the app (sending the push is phase 4; the app also shows them as a list)
 *
 * Tables are created on first use. Times are stored in UTC.
 */
final class AppStore
{
    private const T_PLAYLISTS = 'keren_app_playlists';
    private const T_ITEMS = 'keren_app_playlist_items';
    private const T_TALKS = 'keren_app_talks';
    private const T_MESSAGES = 'keren_app_messages';

    public const MAX_ITEMS = 300;

    private static bool $ready = false;

    public function __construct(private \PDO $db)
    {
        $this->migrate();
    }

    private function migrate(): void
    {
        if (self::$ready) {
            return;
        }
        $opts = 'ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci';
        $this->db->exec('CREATE TABLE IF NOT EXISTS ' . self::T_PLAYLISTS . " (
            id VARCHAR(16) NOT NULL PRIMARY KEY,
            title VARCHAR(200) NOT NULL,
            subtitle VARCHAR(300) NOT NULL DEFAULT '',
            description TEXT NOT NULL,
            image_url VARCHAR(500) NOT NULL DEFAULT '',
            kind VARCHAR(20) NOT NULL DEFAULT 'retreat',
            is_published TINYINT(1) NOT NULL DEFAULT 0,
            sort_order INT NOT NULL DEFAULT 0,
            created_at DATETIME NOT NULL,
            updated_at DATETIME NOT NULL
        ) $opts");
        $this->db->exec('CREATE TABLE IF NOT EXISTS ' . self::T_ITEMS . " (
            playlist_id VARCHAR(16) NOT NULL,
            position INT NOT NULL,
            item_id VARCHAR(200) NOT NULL,
            note VARCHAR(500) NOT NULL DEFAULT '',
            PRIMARY KEY (playlist_id, position),
            KEY item (item_id)
        ) $opts");
        $this->db->exec('CREATE TABLE IF NOT EXISTS ' . self::T_TALKS . " (
            id VARCHAR(16) NOT NULL PRIMARY KEY,
            title VARCHAR(200) NOT NULL,
            description TEXT NOT NULL,
            audio_url VARCHAR(500) NOT NULL,
            duration INT NULL,
            recorded_on DATE NULL,
            teachers VARCHAR(200) NOT NULL DEFAULT '',
            source_url VARCHAR(500) NOT NULL DEFAULT '',
            image_url VARCHAR(500) NOT NULL DEFAULT '',
            created_at DATETIME NOT NULL,
            updated_at DATETIME NOT NULL
        ) $opts");
        $this->db->exec('CREATE TABLE IF NOT EXISTS ' . self::T_MESSAGES . " (
            id INT AUTO_INCREMENT PRIMARY KEY,
            title VARCHAR(120) NOT NULL,
            body TEXT NOT NULL,
            url VARCHAR(500) NOT NULL DEFAULT '',
            item_id VARCHAR(200) NOT NULL DEFAULT '',
            created_at DATETIME NOT NULL,
            push_status VARCHAR(20) NOT NULL DEFAULT 'pending',
            push_result VARCHAR(500) NOT NULL DEFAULT '',
            KEY created (created_at)
        ) $opts");
        self::$ready = true;
    }

    private static function newId(): string
    {
        return bin2hex(random_bytes(4));                 // 8 hex: short, unguessable enough for draft lists
    }

    private static function iso(?string $utc): ?string
    {
        return $utc ? (new \DateTimeImmutable($utc, new \DateTimeZone('UTC')))->setTimezone(new \DateTimeZone(date_default_timezone_get()))->format('c') : null;
    }

    private static function bare(string $id, string $prefix): string
    {
        return str_starts_with($id, $prefix . ':') ? substr($id, strlen($prefix) + 1) : $id;
    }

    // ================================================================ playlists

    private const PLAYLIST_FIELDS = [
        'title' => 'text:200', 'subtitle' => 'text:300', 'description' => 'text:5000', 'image_url' => 'url',
        'kind' => 'enum:retreat,collection,course', 'is_published' => 'bool', 'sort_order' => 'int',
    ];

    /** Without items; drafts only when $withDrafts. */
    public function playlists(bool $withDrafts): array
    {
        $sql = 'SELECT p.*, (SELECT COUNT(*) FROM ' . self::T_ITEMS . ' i WHERE i.playlist_id = p.id) AS item_count FROM ' . self::T_PLAYLISTS . ' p'
            . ($withDrafts ? '' : ' WHERE p.is_published = 1') . ' ORDER BY p.sort_order, p.created_at DESC';
        return array_map([$this, 'playlistRow'], $this->db->query($sql)->fetchAll());
    }

    /** With item ids and notes (resolving them is the router's job); null when missing or a draft without $withDrafts. */
    public function playlist(string $id, bool $withDrafts): ?array
    {
        $st = $this->db->prepare('SELECT p.*, (SELECT COUNT(*) FROM ' . self::T_ITEMS . ' i WHERE i.playlist_id = p.id) AS item_count FROM ' . self::T_PLAYLISTS . ' p WHERE p.id = ?');
        $st->execute([self::bare($id, 'playlist')]);
        $row = $st->fetch();
        if (!$row || (!$row['is_published'] && !$withDrafts)) {
            return null;
        }
        $pl = $this->playlistRow($row);
        $st = $this->db->prepare('SELECT item_id, note FROM ' . self::T_ITEMS . ' WHERE playlist_id = ? ORDER BY position');
        $st->execute([$row['id']]);
        $pl['items'] = array_map(fn($r) => ['id' => $r['item_id'], 'note' => $r['note'] ?: null], $st->fetchAll());
        return $pl;
    }

    public function createPlaylist(array $f): array
    {
        $v = Validate::fields($f, self::PLAYLIST_FIELDS, ['title']);
        $id = self::newId();
        $v += ['subtitle' => '', 'description' => '', 'image_url' => '', 'kind' => 'retreat', 'is_published' => 0, 'sort_order' => 0];
        $this->db->prepare('INSERT INTO ' . self::T_PLAYLISTS . ' (id, title, subtitle, description, image_url, kind, is_published, sort_order, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, UTC_TIMESTAMP(), UTC_TIMESTAMP())')
            ->execute([$id, $v['title'], $v['subtitle'], $v['description'], $v['image_url'], $v['kind'], $v['is_published'], $v['sort_order']]);
        return $this->playlist($id, true);
    }

    public function updatePlaylist(string $id, array $f): array
    {
        $cur = $this->playlist($id, true) ?? throw new ApiError(404, 'No such playlist');
        $v = Validate::fields($f, self::PLAYLIST_FIELDS, [], partial: true);
        if ($v) {
            $set = implode(', ', array_map(fn($c) => "`$c` = ?", array_keys($v)));
            $this->db->prepare('UPDATE ' . self::T_PLAYLISTS . " SET $set, updated_at = UTC_TIMESTAMP() WHERE id = ?")
                ->execute([...array_values($v), $cur['playlist_id']]);
        }
        return $this->playlist($cur['playlist_id'], true);
    }

    public function deletePlaylist(string $id): bool
    {
        $id = self::bare($id, 'playlist');
        $this->db->beginTransaction();
        $this->db->prepare('DELETE FROM ' . self::T_ITEMS . ' WHERE playlist_id = ?')->execute([$id]);
        $st = $this->db->prepare('DELETE FROM ' . self::T_PLAYLISTS . ' WHERE id = ?');
        $st->execute([$id]);
        $this->db->commit();
        return $st->rowCount() > 0;
    }

    /**
     * Replace the whole ordered list. $items: [{id, note?}] or bare id strings. $exists(id) says whether an item id
     * is real (the router checks episodes, talks and articles); unknown ids are refused, so a list never points at
     * nothing when it is saved.
     */
    public function setItems(string $id, array $items, callable $exists): array
    {
        $cur = $this->playlist($id, true) ?? throw new ApiError(404, 'No such playlist');
        if (count($items) > self::MAX_ITEMS) {
            throw new ApiError(422, 'A playlist holds at most ' . self::MAX_ITEMS . ' items');
        }
        $rows = [];
        $errors = [];
        $seen = [];
        foreach (array_values($items) as $i => $it) {
            $itemId = is_string($it) ? $it : (is_array($it) ? (string) ($it['id'] ?? '') : '');
            $note = is_array($it) ? trim((string) ($it['note'] ?? '')) : '';
            if (!preg_match('/^(episode|talk|article):.{1,190}$/u', $itemId)) {
                $errors["items[$i]"] = 'Expected an id like episode:…, talk:… or article:…';
            } elseif (isset($seen[$itemId])) {
                $errors["items[$i]"] = 'Already in the list';
            } elseif (!$exists($itemId)) {
                $errors["items[$i]"] = "Not found: $itemId";
            } elseif (mb_strlen($note) > 500) {
                $errors["items[$i]"] = 'Note too long (500)';
            }
            $seen[$itemId] = true;
            $rows[] = [$itemId, $note];
        }
        if ($errors) {
            throw new ApiError(422, 'The list is not valid', $errors);
        }
        $this->db->beginTransaction();
        try {
            $this->db->prepare('DELETE FROM ' . self::T_ITEMS . ' WHERE playlist_id = ?')->execute([$cur['playlist_id']]);
            $ins = $this->db->prepare('INSERT INTO ' . self::T_ITEMS . ' (playlist_id, position, item_id, note) VALUES (?, ?, ?, ?)');
            foreach ($rows as $pos => [$itemId, $note]) {
                $ins->execute([$cur['playlist_id'], $pos, $itemId, $note]);
            }
            $this->db->prepare('UPDATE ' . self::T_PLAYLISTS . ' SET updated_at = UTC_TIMESTAMP() WHERE id = ?')->execute([$cur['playlist_id']]);
            $this->db->commit();
        } catch (\Throwable $e) {
            $this->db->rollBack();
            throw $e;
        }
        return $this->playlist($cur['playlist_id'], true);
    }

    /** Playlists that hold an item (a talk or episode about to be deleted, for instance). */
    public function playlistsWith(string $itemId): array
    {
        $st = $this->db->prepare('SELECT DISTINCT p.id, p.title FROM ' . self::T_ITEMS . ' i JOIN ' . self::T_PLAYLISTS . ' p ON p.id = i.playlist_id WHERE i.item_id = ?');
        $st->execute([$itemId]);
        return array_map(fn($r) => ['id' => 'playlist:' . $r['id'], 'title' => $r['title']], $st->fetchAll());
    }

    private function playlistRow(array $r): array
    {
        return [
            'id'           => 'playlist:' . $r['id'],
            'playlist_id'  => $r['id'],
            'title'        => $r['title'],
            'subtitle'     => $r['subtitle'] ?: null,
            'description'  => $r['description'] ?: null,
            'image_url'    => $r['image_url'] ?: null,
            'kind'         => $r['kind'],
            'is_published' => (bool) $r['is_published'],
            'sort_order'   => (int) $r['sort_order'],
            'item_count'   => (int) ($r['item_count'] ?? 0),
            'created_at'   => self::iso($r['created_at']),
            'updated_at'   => self::iso($r['updated_at']),
        ];
    }

    // ================================================================ talks

    private const TALK_FIELDS = [
        'title' => 'text:200', 'description' => 'text:5000', 'audio_url' => 'url', 'duration' => 'int?',
        'recorded_on' => 'date?', 'teachers' => 'text:200', 'source_url' => 'url', 'image_url' => 'url',
    ];

    public function talks(): array
    {
        return array_map([$this, 'talkRow'], $this->db->query('SELECT * FROM ' . self::T_TALKS . ' ORDER BY COALESCE(recorded_on, DATE(created_at)) DESC, created_at DESC')->fetchAll());
    }

    public function talk(string $id): ?array
    {
        $st = $this->db->prepare('SELECT * FROM ' . self::T_TALKS . ' WHERE id = ?');
        $st->execute([self::bare($id, 'talk')]);
        $r = $st->fetch();
        return $r ? $this->talkRow($r) : null;
    }

    public function createTalk(array $f): array
    {
        $v = Validate::fields($f, self::TALK_FIELDS, ['title', 'audio_url']);
        $v += ['description' => '', 'duration' => null, 'recorded_on' => null, 'teachers' => '', 'source_url' => '', 'image_url' => ''];
        $id = self::newId();
        $this->db->prepare('INSERT INTO ' . self::T_TALKS . ' (id, title, description, audio_url, duration, recorded_on, teachers, source_url, image_url, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, UTC_TIMESTAMP(), UTC_TIMESTAMP())')
            ->execute([$id, $v['title'], $v['description'], $v['audio_url'], $v['duration'], $v['recorded_on'], $v['teachers'], $v['source_url'], $v['image_url']]);
        return $this->talk($id);
    }

    public function updateTalk(string $id, array $f): array
    {
        $cur = $this->talk($id) ?? throw new ApiError(404, 'No such talk');
        $v = Validate::fields($f, self::TALK_FIELDS, [], partial: true);
        if (isset($v['title']) && $v['title'] === '') {
            throw new ApiError(422, 'The talk is not valid', ['title' => 'Required']);
        }
        if (array_key_exists('audio_url', $v) && $v['audio_url'] === '') {
            throw new ApiError(422, 'The talk is not valid', ['audio_url' => 'Required']);
        }
        if ($v) {
            $set = implode(', ', array_map(fn($c) => "`$c` = ?", array_keys($v)));
            $this->db->prepare('UPDATE ' . self::T_TALKS . " SET $set, updated_at = UTC_TIMESTAMP() WHERE id = ?")
                ->execute([...array_values($v), $cur['talk_id']]);
        }
        return $this->talk($cur['talk_id']);
    }

    /** Refused while a playlist holds the talk (remove it there first), so no list points at nothing. */
    public function deleteTalk(string $id): bool
    {
        $id = self::bare($id, 'talk');
        if ($in = $this->playlistsWith('talk:' . $id)) {
            throw new ApiError(409, 'The talk is in playlists; remove it from them first', ['playlists' => array_column($in, 'title', 'id')]);
        }
        $st = $this->db->prepare('DELETE FROM ' . self::T_TALKS . ' WHERE id = ?');
        $st->execute([$id]);
        return $st->rowCount() > 0;
    }

    private function talkRow(array $r): array
    {
        return [
            'id'          => 'talk:' . $r['id'],
            'talk_id'     => $r['id'],
            'title'       => $r['title'],
            'description' => $r['description'] ?: null,
            'audio_url'   => $r['audio_url'],
            'duration'    => $r['duration'] !== null ? (int) $r['duration'] : null,
            'recorded_on' => $r['recorded_on'],
            'teachers'    => $r['teachers'] ?: null,
            'source_url'  => $r['source_url'] ?: null,
            'youtube_id'  => $r['source_url'] ? Youtube::idFromUrl($r['source_url']) : null,
            'image_url'   => $r['image_url'] ?: null,
            'created_at'  => self::iso($r['created_at']),
        ];
    }

    // ================================================================ messages

    private const MESSAGE_FIELDS = ['title' => 'text:120', 'body' => 'text:2000', 'url' => 'url', 'item_id' => 'itemid'];

    /** Newest first; $since (ISO time) for "what's new since I last looked". */
    public function messages(int $limit, ?string $since = null): array
    {
        $sql = 'SELECT * FROM ' . self::T_MESSAGES;
        $args = [];
        if ($since !== null) {
            $t = strtotime($since);
            if ($t === false) {
                throw new ApiError(400, "Parameter 'since' must be a date-time");
            }
            $sql .= ' WHERE created_at > ?';
            $args[] = gmdate('Y-m-d H:i:s', $t);
        }
        $st = $this->db->prepare($sql . ' ORDER BY created_at DESC, id DESC LIMIT ' . (int) $limit);
        $st->execute($args);
        return array_map([$this, 'messageRow'], $st->fetchAll());
    }

    public function message(string $id): ?array
    {
        $id = self::bare($id, 'message');
        if (!ctype_digit($id)) {
            return null;
        }
        $st = $this->db->prepare('SELECT * FROM ' . self::T_MESSAGES . ' WHERE id = ?');
        $st->execute([(int) $id]);
        $r = $st->fetch();
        return $r ? $this->messageRow($r) : null;
    }

    /** Saved as 'pending': the push sender (phase 4) picks it up. Until then the app sees it in the list. */
    public function createMessage(array $f, callable $exists): array
    {
        $v = Validate::fields($f, self::MESSAGE_FIELDS, ['title', 'body']);
        if (!empty($v['item_id']) && !$exists($v['item_id'])) {
            throw new ApiError(422, 'The message is not valid', ['item_id' => 'Not found: ' . $v['item_id']]);
        }
        $this->db->prepare('INSERT INTO ' . self::T_MESSAGES . " (title, body, url, item_id, created_at, push_status) VALUES (?, ?, ?, ?, UTC_TIMESTAMP(), 'pending')")
            ->execute([$v['title'], $v['body'], $v['url'] ?? '', $v['item_id'] ?? '']);
        return $this->message((string) $this->db->lastInsertId());
    }

    public function deleteMessage(string $id): bool
    {
        $id = self::bare($id, 'message');
        if (!ctype_digit($id)) {
            return false;
        }
        $st = $this->db->prepare('DELETE FROM ' . self::T_MESSAGES . ' WHERE id = ?');
        $st->execute([(int) $id]);
        return $st->rowCount() > 0;
    }

    private function messageRow(array $r): array
    {
        return [
            'id'          => 'message:' . $r['id'],
            'title'       => $r['title'],
            'body'        => $r['body'],
            'url'         => $r['url'] ?: null,
            'item_id'     => $r['item_id'] ?: null,
            'date'        => self::iso($r['created_at']),
            'push_status' => $r['push_status'],
        ];
    }
}

/** Field rules shared by the stores: 'text:N', 'url', 'bool', 'int', 'int?', 'date?', 'enum:a,b', 'itemid'. */
final class Validate
{
    public static function fields(array $in, array $rules, array $required, bool $partial = false): array
    {
        $errors = [];
        if ($unknown = array_diff(array_keys($in), array_keys($rules))) {
            $errors['unknown'] = 'Unknown fields: ' . implode(', ', $unknown) . ' (allowed: ' . implode(', ', array_keys($rules)) . ')';
        }
        $out = [];
        foreach ($rules as $name => $rule) {
            $has = array_key_exists($name, $in);
            $v = $has ? $in[$name] : null;
            if (is_string($v)) {
                $v = trim($v);
            }
            if (in_array($name, $required, true) && ($v === null || $v === '')) {
                $errors[$name] = 'Required';
                continue;
            }
            if (!$has) {
                continue;
            }
            [$kind, $arg] = array_pad(explode(':', $rule, 2), 2, null);
            $nullable = str_ends_with($kind, '?');
            $kind = rtrim($kind, '?');
            if ($nullable && ($v === null || $v === '')) {
                $out[$name] = null;
                continue;
            }
            switch ($kind) {
                case 'text':
                    if (!is_scalar($v) && $v !== null) {
                        $errors[$name] = 'Expected text';
                    } elseif (mb_strlen((string) $v) > (int) $arg) {
                        $errors[$name] = "Too long ($arg)";
                    } else {
                        $out[$name] = (string) ($v ?? '');
                    }
                    break;
                case 'url':
                    $v = (string) ($v ?? '');
                    if ($v !== '' && !preg_match('#^https?://[^\s<>"]+$#i', $v)) {
                        $errors[$name] = 'Expected an http(s) address';
                    } elseif (mb_strlen($v) > 500) {
                        $errors[$name] = 'Too long (500)';
                    } else {
                        $out[$name] = $v;
                    }
                    break;
                case 'bool':
                    $b = filter_var($v, FILTER_VALIDATE_BOOLEAN, FILTER_NULL_ON_FAILURE);
                    if ($b === null) {
                        $errors[$name] = 'Expected true or false';
                    } else {
                        $out[$name] = $b ? 1 : 0;
                    }
                    break;
                case 'int':
                    if (!is_int($v) && !(is_string($v) && preg_match('/^-?\d+$/', $v))) {
                        $errors[$name] = 'Expected a whole number';
                    } else {
                        $out[$name] = (int) $v;
                    }
                    break;
                case 'date':
                    if (!is_string($v) || !preg_match('/^(\d{4})-(\d{2})-(\d{2})$/', $v, $d) || !checkdate((int) $d[2], (int) $d[3], (int) $d[1])) {
                        $errors[$name] = 'Expected a date YYYY-MM-DD';
                    } else {
                        $out[$name] = $v;
                    }
                    break;
                case 'enum':
                    $allowed = explode(',', $arg);
                    if (!in_array($v, $allowed, true)) {
                        $errors[$name] = 'One of: ' . implode(', ', $allowed);
                    } else {
                        $out[$name] = $v;
                    }
                    break;
                case 'itemid':
                    $v = (string) ($v ?? '');
                    if ($v !== '' && !preg_match('/^(episode|talk|article|event|playlist):.{1,190}$/u', $v)) {
                        $errors[$name] = 'Expected an id like episode:…, article:…, event:…';
                    } else {
                        $out[$name] = $v;
                    }
                    break;
            }
        }
        if ($errors) {
            throw new ApiError(422, 'Not valid', $errors);
        }
        return $out;
    }
}
