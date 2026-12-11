<?php
namespace Keren;

/**
 * The podcasts, from their RSS feeds (Spotify for Creators / anchor.fm). Not part of the WordPress adapter: the
 * feeds stay the same whatever the site runs on.
 *
 * A feed is fetched at most once per `podcast_ttl` and kept parsed in cache/; when the fetch fails the last copy
 * is served, so the app keeps working through a Spotify outage.
 */
final class Podcasts
{
    private const ITUNES = 'http://www.itunes.com/dtds/podcast-1.0.dtd';

    public function __construct(private array $shows, private string $cacheDir, private int $ttl)
    {
    }

    /** @return array[] every show without its episodes */
    public function shows(): array
    {
        $out = [];
        foreach ($this->shows as $cfg) {
            $show = $this->load($cfg);
            if ($show) {
                unset($show['episodes']);
                $out[] = $show;
            }
        }
        return $out;
    }

    public function show(string $id): ?array
    {
        foreach ($this->shows as $cfg) {
            if ($cfg['id'] === $id) {
                return $this->load($cfg);
            }
        }
        return null;
    }

    /** One episode by its API id ("episode:<guid>") or bare guid, from whichever show has it. */
    public function episode(string $id): ?array
    {
        $guid = str_starts_with($id, 'episode:') ? substr($id, 8) : $id;
        foreach ($this->shows as $cfg) {
            foreach ($this->load($cfg)['episodes'] ?? [] as $ep) {
                if ($ep['guid'] === $guid) {
                    return $ep;
                }
            }
        }
        return null;
    }

    /** Every show's episodes, newest first. */
    public function allEpisodes(): array
    {
        $all = [];
        foreach ($this->shows as $cfg) {
            array_push($all, ...($this->load($cfg)['episodes'] ?? []));
        }
        usort($all, fn($a, $b) => strcmp($b['date'], $a['date']));
        return $all;
    }

    // ------------------------------------------------------------------

    private function load(array $cfg): ?array
    {
        $file = $this->cacheDir . '/podcast-' . preg_replace('/[^a-z0-9_-]/i', '', $cfg['id']) . '.json';
        $cached = is_file($file) ? json_decode((string) file_get_contents($file), true) : null;
        $fresh = $cached && (time() - filemtime($file)) < $this->ttl && ($cached['_rss'] ?? '') === $cfg['rss'];
        if ($fresh) {
            return $this->strip($cached);
        }
        $xml = $this->fetch($cfg['rss']);
        $show = $xml !== null ? $this->parse($xml, $cfg) : null;
        if ($show === null) {
            if ($cached) {
                @touch($file, time() - $this->ttl + 300);   // try again in 5 minutes, not on every request
                return $this->strip($cached);
            }
            return null;
        }
        $show['_rss'] = $cfg['rss'];
        @mkdir($this->cacheDir, 0775, true);
        $tmp = $file . '.' . getmypid() . '.tmp';
        if (@file_put_contents($tmp, json_encode($show, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES)) !== false) {
            @rename($tmp, $file);
        }
        return $this->strip($show);
    }

    private function strip(array $show): array
    {
        unset($show['_rss']);
        return $show;
    }

    private function fetch(string $url): ?string
    {
        $ch = curl_init($url);
        curl_setopt_array($ch, [
            CURLOPT_RETURNTRANSFER => true,
            CURLOPT_FOLLOWLOCATION => true,
            CURLOPT_MAXREDIRS => 5,
            CURLOPT_CONNECTTIMEOUT => 5,
            CURLOPT_TIMEOUT => 15,
            CURLOPT_USERAGENT => 'KerenApp/1.0 (+https://kerenarbel.com)',
            CURLOPT_ENCODING => '',
        ]);
        $body = curl_exec($ch);
        $code = curl_getinfo($ch, CURLINFO_RESPONSE_CODE);
        curl_close($ch);
        return ($body !== false && $code === 200 && str_contains($body, '<rss')) ? $body : null;
    }

    private function parse(string $xml, array $cfg): ?array
    {
        $prev = libxml_use_internal_errors(true);
        $rss = simplexml_load_string($xml, \SimpleXMLElement::class, LIBXML_NOCDATA | LIBXML_NONET);
        libxml_clear_errors();
        libxml_use_internal_errors($prev);
        if (!$rss || !isset($rss->channel)) {
            return null;
        }
        $ch = $rss->channel;
        $chIt = $ch->children(self::ITUNES);
        $showImage = (string) ($chIt->image?->attributes()['href'] ?? '') ?: ((string) ($ch->image->url ?? '') ?: null);

        $episodes = [];
        foreach ($ch->item as $item) {
            $it = $item->children(self::ITUNES);
            $enc = $item->enclosure;
            $audio = $enc ? (string) $enc['url'] : '';
            $guid = trim((string) $item->guid) ?: sha1($audio);
            if ($audio === '') {
                continue;
            }
            $descHtml = (string) $item->description ?: (string) $it->summary;
            $episodes[] = [
                'id'          => 'episode:' . $guid,
                'guid'        => $guid,
                'show_id'     => $cfg['id'],
                'title'       => Content::plain((string) $item->title),
                'date'        => date('c', strtotime((string) $item->pubDate) ?: time()),
                'description' => self::descriptionText($descHtml),
                'audio_url'   => $audio,
                'audio_type'  => (string) ($enc['type'] ?? 'audio/mpeg'),
                'audio_bytes' => (int) ($enc['length'] ?? 0) ?: null,
                'duration'    => self::seconds((string) $it->duration),
                'number'      => ((string) $it->episode) !== '' ? (int) $it->episode : null,
                'image_url'   => (string) ($it->image?->attributes()['href'] ?? '') ?: $showImage,
                'link'        => (string) $item->link ?: null,
            ];
        }
        usort($episodes, fn($a, $b) => strcmp($b['date'], $a['date']));

        return [
            'id'            => $cfg['id'],
            'title'         => Content::plain((string) $ch->title),
            'author'        => Content::plain((string) $chIt->author),
            'description'   => self::descriptionText((string) $ch->description ?: (string) $chIt->summary),
            'image_url'     => $showImage,
            'spotify_url'   => $cfg['spotify'] ?? null,
            'rss_url'       => $cfg['rss'],
            'language'      => (string) $ch->language ?: null,
            'episode_count' => count($episodes),
            'latest_date'   => $episodes[0]['date'] ?? null,
            'episodes'      => $episodes,
        ];
    }

    /** Episode notes as plain text with paragraph breaks (the app links URLs itself). */
    private static function descriptionText(string $html): string
    {
        $html = preg_replace('/<br\s*\/?>/i', "\n", $html);
        $html = preg_replace('/<\/(p|div|li|h\d)>/i', "\n\n", $html);
        $text = html_entity_decode(strip_tags($html), ENT_QUOTES | ENT_HTML5, 'UTF-8');
        $text = preg_replace('/[ \t]+/u', ' ', $text);
        $text = preg_replace('/ *\n */u', "\n", $text);
        return trim(preg_replace("/\n{3,}/", "\n\n", $text));
    }

    /** itunes:duration is "SS", "MM:SS" or "HH:MM:SS". */
    private static function seconds(string $d): ?int
    {
        $d = trim($d);
        if ($d === '') {
            return null;
        }
        $s = 0;
        foreach (explode(':', $d) as $part) {
            $s = $s * 60 + (int) $part;
        }
        return $s ?: null;
    }
}
