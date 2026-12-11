<?php
namespace Keren;

/**
 * Keren's events as the site shows them: hand-built HTML in two Elementor "HTML" widgets (found 2026-12-11).
 *   /activities (page 34, widget 63d12bc) - every event under its year heading: THE list
 *   front page  (page 5131, widget 88d87c5) - a few chosen ones, no year headings: they come out as `featured`
 * The `keren-events` plugin's table is NOT shown anywhere (no page uses its shortcode; last touched 2026-04) - do
 * not read it.
 *
 * Read-only. The pages are written by the MCP on yossishani.com (yossishani/p/mcp/keren-site.php: save_site_event,
 * backups, undo). The parsing here is a port of that file's ksSplit / ksParseRows / ksParseRow / ksDates, and the id
 * is its ksId (start date + 5 characters of the title's hash), so both sides name an event the same way.
 * **If the pages' markup changes, change both.**
 */
final class EventsPage
{
    private const MONTHS = [1 => 'ינואר', 'פברואר', 'מרץ', 'אפריל', 'מאי', 'יוני', 'יולי', 'אוגוסט', 'ספטמבר', 'אוקטובר', 'נובמבר', 'דצמבר'];

    public const PAGES = [
        'activities' => ['id' => 34,   'widget' => '63d12bc', 'mode' => 'years'],
        'home'       => ['id' => 5131, 'widget' => '88d87c5', 'mode' => 'rows'],
    ];

    /** @param callable(int $pageId): ?string $elementorData returns a page's `_elementor_data` JSON */
    public function __construct(private $elementorData)
    {
    }

    /**
     * Both pages together, by date: every event on /activities, plus any the front page has that /activities lacks
     * (2026-12-11 the front page alone had "שבת תרגול ולימוד • תל אביב"). `featured` = on the front page.
     */
    public function events(): array
    {
        $all = [];
        foreach ($this->read('activities') as $e) {
            $all[$e['id']] = $e + ['featured' => false];
        }
        try {
            foreach ($this->read('home') as $e) {
                $all[$e['id']] = isset($all[$e['id']]) ? ['featured' => true] + $all[$e['id']] : $e + ['featured' => true];
            }
        } catch (\RuntimeException) {
            // the front page's list is optional: without it nothing is featured
        }
        $all = array_values($all);
        usort($all, fn($a, $b) => strcmp(($a['start_date'] ?? '9999') . ($a['end_date'] ?? ''), ($b['start_date'] ?? '9999') . ($b['end_date'] ?? '')));
        return $all;
    }

    private function read(string $key): array
    {
        $p = self::PAGES[$key];
        $json = ($this->elementorData)($p['id']);
        $html = $json !== null ? $this->widgetHtml(json_decode($json, true) ?: [], $p['widget']) : null;
        if ($html === null) {
            throw new \RuntimeException("events widget {$p['widget']} not found on page {$p['id']}");
        }
        return $this->parseRows($this->region($html, $p['mode']), $p['mode']);
    }

    private function widgetHtml(array $nodes, string $id): ?string
    {
        foreach ($nodes as $n) {
            if (!is_array($n)) {
                continue;
            }
            if (($n['id'] ?? '') === $id) {
                return (string) ($n['settings']['html'] ?? '');
            }
            if (!empty($n['elements']) && ($h = $this->widgetHtml($n['elements'], $id)) !== null) {
                return $h;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ port of keren-site.php

    private static function divEnd(string $s, int $at): int
    {
        $depth = 0;
        preg_match_all('~<(/?)div\b[^>]*>~i', $s, $m, PREG_OFFSET_CAPTURE, $at);
        foreach ($m[0] as $k => $tag) {
            $depth += $m[1][$k][0] === '/' ? -1 : 1;
            if ($depth === 0) {
                return $tag[1] + strlen($tag[0]);
            }
        }
        throw new \RuntimeException('the events HTML is not well formed (a <div> never closes)');
    }

    /** The part holding the events: the rows (front page) or every year block (/activities). */
    private function region(string $html, string $mode): string
    {
        $cls = $mode === 'years' ? 'kr-wrap' : 'kr-row';
        if (!preg_match_all('~<div class="' . $cls . '"[^>]*>~', $html, $m, PREG_OFFSET_CAPTURE)) {
            throw new \RuntimeException("no events in the widget (class $cls)");
        }
        $start = $m[0][0][1];
        $end = $start;
        foreach ($m[0] as [$tag, $off]) {
            if ($off >= $end) {
                $end = self::divEnd($html, $off);
            }
        }
        return substr($html, $start, $end - $start);
    }

    private function parseRows(string $region, string $mode): array
    {
        $events = [];
        $year = null;
        $prev = null;
        preg_match_all('~<div class="kr-year">(.*?)</div>|<div class="kr-row"[^>]*>~s', $region, $m, PREG_OFFSET_CAPTURE | PREG_SET_ORDER);
        foreach ($m as $hit) {
            if (!empty($hit[1][0])) {
                $year = (int) self::text($hit[1][0]);
                continue;
            }
            $off = $hit[0][1];
            $row = substr($region, $off, self::divEnd($region, $off) - $off);
            $r = $this->parseRow($row);
            [$start, $end] = self::dates($r['month_label'], $r['days_label'], $mode === 'years' ? $year : null, $prev);
            $prev = $start;
            $events[] = $this->shape($r, $start, $end);
        }
        return $events;
    }

    private function parseRow(string $row): array
    {
        $g = fn(string $re): string => preg_match($re, $row, $m) ? $m[1] : '';
        $e = [
            'month_label' => self::text($g('~<div class="kr-month">(.*?)</div>~s')),
            'days_label'  => self::text($g('~<div class="kr-days[^"]*">(.*?)</div>~s')),
            'dow_label'   => self::text($g('~<div class="kr-dow">(.*?)</div>~s')),
            'title' => '', 'url' => '', 'teachers' => '', 'place' => '', 'time' => '', 'requirements' => '', 'notes' => [],
        ];
        $t = $g('~<div class="kr-title">(.*?)</div>~s');
        if (preg_match('~<a\s[^>]*href="([^"]*)"[^>]*>(.*?)</a>~s', $t, $a)) {
            $e['url'] = html_entity_decode($a[1], ENT_QUOTES | ENT_HTML5, 'UTF-8');
            $e['title'] = self::text($a[2]);
        } else {
            $e['title'] = self::text($t);
        }
        // The meta lines are told apart by their icon (the pages have no other mark).
        preg_match_all('~<div class="kr-meta">\s*(<svg.*?</svg>)\s*<span[^>]*>(.*?)</span>\s*</div>~s', $row, $mm, PREG_SET_ORDER);
        foreach ($mm as [, $svg, $span]) {
            $f = str_contains($svg, '#b5943f') ? 'teachers' : (str_contains($svg, 'M21 10c') ? 'place' : (str_contains($svg, 'M12 12V7.5') ? 'time' : null));
            if ($f !== null && $e[$f] === '') {
                $e[$f] = self::text($span);
            }
        }
        $e['requirements'] = self::text($g('~<div class="kr-req">\s*<svg.*?</svg>\s*<span[^>]*>(.*?)</span>\s*</div>~s'));
        preg_match_all('~<div class="(kr-note[^"]*)">\s*(<svg.*?</svg>)\s*<span>(.*?)</span>\s*</div>~s', $row, $nn, PREG_SET_ORDER);
        foreach ($nn as [, $cls, $svg, $span]) {
            $kind = str_contains($cls, '--wa') ? 'whatsapp' : (str_contains($svg, 'M12 12V7.5') ? 'attention' : 'registration');
            $e['notes'][] = ['kind' => $kind, 'html' => self::noteHtml($span), 'text' => self::text($span)];
        }
        return $e;
    }

    /** A row's dates from its labels; the year from the heading, else the one that keeps the list in order. */
    private static function dates(string $month, string $days, ?int $year, ?string $prev): array
    {
        $months = array_flip(self::MONTHS);
        $ms = array_map('trim', preg_split('/\s*[–-]\s*/u', $month));
        $m1 = $months[$ms[0]] ?? null;
        $m2 = $months[$ms[1] ?? $ms[0]] ?? $m1;
        $d1 = $d2 = null;
        if (preg_match('/^(\d{1,2})\.(\d{1,2})\s*[–-]\s*(\d{1,2})\.(\d{1,2})$/u', $days, $x)) {   // 26.3–1.4
            [$d1, $m1, $d2, $m2] = [(int) $x[1], (int) $x[2], (int) $x[3], (int) $x[4]];
        } elseif (preg_match('/^(\d{1,2})\s*[–-]\s*(\d{1,2})$/u', $days, $x)) {
            [$d1, $d2] = [(int) $x[1], (int) $x[2]];
        } elseif (preg_match('/^(\d{1,2})$/', $days, $x)) {
            $d1 = $d2 = (int) $x[1];
        }
        if (!$m1 || !$d1) {
            return [null, null];
        }
        if ($year === null) {
            $year = $prev ? (int) substr($prev, 0, 4) : (int) date('Y') - 1;
            while (sprintf('%04d-%02d-%02d', $year, $m1, $d1) < ($prev ?: date('Y-m-d', strtotime('-200 days')))) {
                $year++;
            }
        }
        $y2 = $m2 < $m1 ? $year + 1 : $year;
        return [sprintf('%04d-%02d-%02d', $year, $m1, $d1), sprintf('%04d-%02d-%02d', $y2, $m2, $d2)];
    }

    // ------------------------------------------------------------------ API shape

    private function shape(array $r, ?string $start, ?string $end): array
    {
        $key = ($start ?: 'nodate') . '-' . substr(md5(preg_replace('/\s+/u', ' ', mb_strtolower(trim($r['title'])))), 0, 5);
        return [
            'id'           => 'event:' . $key,
            'title'        => $r['title'],
            'start_date'   => $start,
            'end_date'     => $end && $end !== $start ? $end : null,
            'shown_as'     => trim($r['days_label'] . ' ' . $r['month_label'] . ($r['dow_label'] ? ' (' . $r['dow_label'] . ')' : '')),
            'time'         => $r['time'] ?: null,
            'teachers'     => $r['teachers'] ?: null,
            'location'     => $r['place'] ?: null,
            'requirements' => $r['requirements'] ?: null,
            'url'          => $r['url'] ?: null,
            'notes'        => $r['notes'],
            'past'         => ($end ?: $start) !== null && ($end ?: $start) < date('Y-m-d'),
        ];
    }

    private static function text(string $h): string
    {
        return trim(preg_replace('/\s+/u', ' ', html_entity_decode(strip_tags($h), ENT_QUOTES | ENT_HTML5, 'UTF-8')));
    }

    /** A note keeps bold, italics, line breaks and links (href only). */
    private static function noteHtml(string $h): string
    {
        $h = preg_replace('~<(script|style|iframe|object|template)\b.*?</\1\s*>~is', '', $h);
        $h = strip_tags($h, '<strong><b><em><i><br><a>');
        $h = preg_replace_callback('~<a\b([^>]*)>~i', function ($m) {
            if (preg_match('~href\s*=\s*"(https?://[^"]*|mailto:[^"]*)"~i', $m[1], $u)) {
                return '<a href="' . $u[1] . '">';
            }
            return '<a>';
        }, $h);
        $h = preg_replace('~<(strong|b|em|i|br)\b[^>]*>~i', '<$1>', $h);
        return trim(preg_replace('/\s+/u', ' ', $h));
    }
}
