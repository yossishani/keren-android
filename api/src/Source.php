<?php
namespace Keren;

/**
 * Where the site's content comes from. The API, the app and the MCP only know this interface, so replacing
 * WordPress means writing one new class (owner 2026-12-11: "create an abstraction layer above wp").
 *
 * Every item carries a permanent `id` with a type prefix ("article:<slug>", "event:<date>-<hash5>", "episode:<guid>"):
 * the app's library stores those, so they must survive a change of backend.
 *
 * Event shape (read-only; events are edited on the site's pages by the yossishani.com MCP):
 *   id ("event:<start>-<hash5>"), title, start_date, end_date|null, shown_as (the page's own date label), time|null,
 *   teachers|null, location|null, requirements|null, url|null (registration), notes [{kind, html, text}]
 *   (kind: registration | attention | whatsapp), past (bool), featured (bool: also on the front page)
 * Article shape: id, slug, title, date, modified, excerpt, image_url|null, url, reading_minutes, audio_url|null,
 *   and from article(): html, text
 */
interface Source
{
    /** @return array[] events in the site's order (by date); past ones only when $includePast. */
    public function events(bool $includePast = false, ?int $limit = null): array;
    public function event(string $id): ?array;

    /** @return array{items: array[], total: int} newest first, without html/text */
    public function articles(int $limit, int $offset): array;
    public function article(string $slug): ?array;

    /** Destination of a site short link (/l/<tag>), or null. */
    public function shortLink(string $tag): ?string;
}
