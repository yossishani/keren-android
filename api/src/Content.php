<?php
namespace Keren;

/**
 * Turns a page's stored content into what the app shows (clean HTML) and what text-to-speech reads (plain text).
 *
 * kerenarbel.com's articles come in three forms (2026-12-11): classic-editor HTML (some without <p>, relying on
 * WordPress's line breaks), Elementor (`text-editor` / `heading` widgets in `_elementor_data`), and one full
 * HTML document with its own <style>. All of them leave here as the same small set of tags with no styling.
 */
final class Content
{
    private const ALLOWED = [
        'p' => [], 'br' => [], 'h2' => [], 'h3' => [], 'h4' => [], 'strong' => [], 'b' => [], 'em' => [], 'i' => [],
        'u' => [], 'a' => ['href'], 'ul' => [], 'ol' => [], 'li' => [], 'blockquote' => [], 'img' => ['src', 'alt'],
        'figure' => [], 'figcaption' => [], 'hr' => [], 'sup' => [], 'sub' => [], 'small' => [],
    ];
    /** Removed together with everything inside them. */
    private const DROP = ['script', 'style', 'head', 'title', 'meta', 'link', 'noscript', 'form', 'button', 'svg', 'nav'];
    private const BLOCKS = ['p', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'ul', 'ol', 'li', 'blockquote', 'figure', 'figcaption', 'hr', 'div', 'section', 'article', 'table', 'tr'];

    public function __construct(private string $siteUrl)
    {
    }

    /** @return array{html: string, text: string} */
    public function clean(string $raw, ?string $elementorJson = null): array
    {
        $html = $elementorJson ? $this->fromElementor($elementorJson) : null;
        if ($html === null || trim(strip_tags($html)) === '') {
            $html = $raw;
        }
        $html = $this->prepare($html);
        $doc = $this->load($html);
        $root = $doc->getElementById('keren-root');
        $this->sanitize($root);
        $this->dropEmpty($root);

        $out = '';
        foreach (iterator_to_array($root->childNodes) as $child) {
            $out .= $doc->saveHTML($child);
        }
        $out = trim(preg_replace("/\n{3,}/", "\n\n", $out));
        return ['html' => $out, 'text' => $this->text($root)];
    }

    /** A title as plain text: tags (WordPress titles here hold <br>) and entities removed. */
    public static function plain(string $s): string
    {
        $s = preg_replace('/<br\s*\/?>/i', ' ', $s);
        $s = html_entity_decode(strip_tags($s), ENT_QUOTES | ENT_HTML5, 'UTF-8');
        return trim(preg_replace('/\s+/u', ' ', $s));
    }

    /** The first ~$max characters, cut at a word. */
    public static function excerpt(string $text, int $max = 220): string
    {
        $text = trim(preg_replace('/\s+/u', ' ', $text));
        if (mb_strlen($text) <= $max) {
            return $text;
        }
        $cut = mb_substr($text, 0, $max);
        $sp = mb_strrpos($cut, ' ');
        return rtrim($sp > $max * 0.6 ? mb_substr($cut, 0, $sp) : $cut, " ,.;:-–") . '…';
    }

    public static function readingMinutes(string $text): int
    {
        $words = count(preg_split('/\s+/u', trim($text), -1, PREG_SPLIT_NO_EMPTY));
        return max(1, (int) round($words / 180));
    }

    // ------------------------------------------------------------------

    /** Elementor's widgets in page order, as HTML. Null when there is nothing readable. */
    private function fromElementor(string $json): ?string
    {
        $data = json_decode($json, true);
        if (!is_array($data)) {
            return null;
        }
        $parts = [];
        $walk = function (array $nodes) use (&$walk, &$parts) {
            foreach ($nodes as $n) {
                if (!is_array($n)) {
                    continue;
                }
                $s = $n['settings'] ?? [];
                switch ($n['widgetType'] ?? '') {
                    case 'text-editor':
                        $parts[] = (string) ($s['editor'] ?? '');
                        break;
                    case 'heading':
                        $parts[] = '<h2>' . ($s['title'] ?? '') . '</h2>';
                        break;
                    case 'image':
                        if (!empty($s['image']['url'])) {
                            $parts[] = '<p><img src="' . htmlspecialchars($s['image']['url']) . '" alt=""></p>';
                        }
                        break;
                    case 'video':
                        if (!empty($s['youtube_url'])) {
                            $parts[] = '<iframe src="' . htmlspecialchars($s['youtube_url']) . '"></iframe>';
                        }
                        break;
                }
                if (!empty($n['elements'])) {
                    $walk($n['elements']);
                }
            }
        };
        $walk($data);
        return $parts ? implode("\n\n", $parts) : null;
    }

    /** Text-level fixes before parsing: a full document's body, shortcodes, WordPress's automatic paragraphs. */
    private function prepare(string $html): string
    {
        if (preg_match('/<body[^>]*>(.*)<\/body>/is', $html, $m)) {
            $html = $m[1];
        }
        $html = str_replace(["\r\n", "\r"], "\n", $html);
        $html = preg_replace('/<!--.*?-->/s', '', $html);
        // [caption …]<img …> text[/caption] → the image and its caption; other (Latin-named) shortcodes are removed.
        // Hebrew in square brackets is the author's text ("[הדינמית]"), so only [a-z_] names count as shortcodes.
        $html = preg_replace('/\[caption[^\]]*\](.*?)\[\/caption\]/is', '<figure>$1</figure>', $html);
        $html = preg_replace('/\[\/?[a-z_][a-z0-9_-]*(\s[^\]]*)?\]/i', '', $html);

        if (!preg_match('/<(p|div|h[1-6]|ul|ol|blockquote|table|section)[\s>]/i', $html)) {
            $html = $this->autop($html);
        }
        return $html;
    }

    /** WordPress's wpautop, simplified: blank lines make paragraphs, single line breaks make <br>. */
    private function autop(string $text): string
    {
        $text = str_replace(["\r\n", "\r"], "\n", trim($text));
        $out = [];
        foreach (preg_split('/\n\s*\n/', $text) as $para) {
            $para = trim($para);
            if ($para !== '') {
                $out[] = '<p>' . nl2br($para, false) . '</p>';
            }
        }
        return implode("\n", $out);
    }

    private function load(string $html): \DOMDocument
    {
        $doc = new \DOMDocument('1.0', 'UTF-8');
        $prev = libxml_use_internal_errors(true);
        $doc->loadHTML('<?xml encoding="utf-8"?><div id="keren-root">' . $html . '</div>', LIBXML_HTML_NOIMPLIED | LIBXML_HTML_NODEFDTD | LIBXML_NONET);
        libxml_clear_errors();
        libxml_use_internal_errors($prev);
        return $doc;
    }

    private function sanitize(\DOMNode $node): void
    {
        foreach (iterator_to_array($node->childNodes) as $child) {
            if ($child instanceof \DOMComment || $child instanceof \DOMProcessingInstruction) {
                $node->removeChild($child);
                continue;
            }
            if (!$child instanceof \DOMElement) {
                continue;
            }
            $tag = strtolower($child->tagName);

            if (in_array($tag, self::DROP, true)) {
                $node->removeChild($child);
                continue;
            }
            if ($tag === 'iframe') {
                $this->replaceIframe($child);
                continue;
            }
            if ($tag === 'h1') {
                $child = $this->rename($child, 'h2');
                $tag = 'h2';
            } elseif (in_array($tag, ['h5', 'h6'], true)) {
                $child = $this->rename($child, 'h4');
                $tag = 'h4';
            }

            $this->sanitize($child);

            if (!isset(self::ALLOWED[$tag])) {
                // Keep the content, lose the element. A block wrapper (div, section, table row) becomes a paragraph
                // break only when it holds loose text; a wrapper of blocks just disappears.
                $this->unwrap($child, in_array($tag, self::BLOCKS, true));
                continue;
            }
            $this->filterAttributes($child, self::ALLOWED[$tag]);
        }
    }

    private function filterAttributes(\DOMElement $el, array $keep): void
    {
        foreach (iterator_to_array($el->attributes) as $attr) {
            if (!in_array($attr->name, $keep, true)) {
                $el->removeAttribute($attr->name);
            }
        }
        foreach (['href', 'src'] as $name) {
            if ($el->hasAttribute($name)) {
                $url = $this->absolute(trim($el->getAttribute($name)));
                if ($url === null) {
                    $el->removeAttribute($name);
                } else {
                    $el->setAttribute($name, $url);
                }
            }
        }
        if ($el->tagName === 'img' && !$el->hasAttribute('src')) {
            $el->parentNode->removeChild($el);
        }
    }

    /** Only http(s) and mailto survive; site-relative links get the site's address. */
    private function absolute(string $url): ?string
    {
        if ($url === '') {
            return null;
        }
        if (str_starts_with($url, '//')) {
            return 'https:' . $url;
        }
        if (str_starts_with($url, '/')) {
            return rtrim($this->siteUrl, '/') . $url;
        }
        if (preg_match('#^(https?:|mailto:)#i', $url)) {
            return $url;
        }
        if (str_starts_with($url, '#')) {
            return null;
        }
        return preg_match('#^[a-z][a-z0-9+.-]*:#i', $url) ? null : rtrim($this->siteUrl, '/') . '/' . $url;
    }

    /** A YouTube embed becomes a link the app can open (or play); any other iframe is dropped. */
    private function replaceIframe(\DOMElement $el): void
    {
        $id = Youtube::idFromUrl($el->getAttribute('src'));
        if ($id === null) {
            $el->parentNode->removeChild($el);
            return;
        }
        $doc = $el->ownerDocument;
        $p = $doc->createElement('p');
        $a = $doc->createElement('a', 'צפייה ביוטיוב');
        $a->setAttribute('href', 'https://www.youtube.com/watch?v=' . $id);
        $p->appendChild($a);
        $el->parentNode->replaceChild($p, $el);
    }

    private function rename(\DOMElement $el, string $tag): \DOMElement
    {
        $new = $el->ownerDocument->createElement($tag);
        while ($el->firstChild) {
            $new->appendChild($el->firstChild);
        }
        $el->parentNode->replaceChild($new, $el);
        return $new;
    }

    private function unwrap(\DOMElement $el, bool $isBlock): void
    {
        $parent = $el->parentNode;
        $doc = $el->ownerDocument;
        $hasLooseText = false;
        foreach ($el->childNodes as $c) {
            if (($c instanceof \DOMText && trim($c->textContent) !== '') || ($c instanceof \DOMElement && !in_array(strtolower($c->tagName), self::BLOCKS, true))) {
                $hasLooseText = true;
                break;
            }
        }
        if ($isBlock && $hasLooseText && strtolower($parent->nodeName) !== 'p') {
            $p = $doc->createElement('p');
            while ($el->firstChild) {
                $p->appendChild($el->firstChild);
            }
            $parent->replaceChild($p, $el);
            return;
        }
        while ($el->firstChild) {
            $parent->insertBefore($el->firstChild, $el);
        }
        $parent->removeChild($el);
    }

    /** Paragraphs and list items with no text and no image (WordPress leaves many &nbsp; paragraphs). */
    private function dropEmpty(\DOMNode $node): void
    {
        foreach (iterator_to_array($node->childNodes) as $child) {
            if (!$child instanceof \DOMElement) {
                continue;
            }
            $this->dropEmpty($child);
            $tag = $child->tagName;
            if (in_array($tag, ['p', 'li', 'h2', 'h3', 'h4', 'blockquote', 'strong', 'em', 'b', 'i', 'a', 'figure'], true)) {
                $text = trim(str_replace("\u{00A0}", ' ', $child->textContent));
                if ($text === '' && $child->getElementsByTagName('img')->length === 0) {
                    $node->removeChild($child);
                }
            }
        }
    }

    /** Plain text for reading aloud: one paragraph per line pair, no markup. */
    private function text(\DOMNode $root): string
    {
        $out = '';
        $walk = function (\DOMNode $n) use (&$walk, &$out) {
            foreach ($n->childNodes as $c) {
                if ($c instanceof \DOMText) {
                    $out .= $c->textContent;
                } elseif ($c instanceof \DOMElement) {
                    $tag = $c->tagName;
                    if ($tag === 'br') {
                        $out .= "\n";
                        continue;
                    }
                    if ($tag === 'img') {
                        continue;
                    }
                    $block = in_array($tag, self::BLOCKS, true) || in_array($tag, ['h2', 'h3', 'h4'], true);
                    if ($block) {
                        $out .= "\n\n";
                    }
                    if ($tag === 'li') {
                        $out .= '• ';
                    }
                    $walk($c);
                    if ($block) {
                        $out .= "\n\n";
                    }
                }
            }
        };
        $walk($root);
        $out = str_replace(["\r\n", "\r", "\u{00A0}"], ["\n", "\n", ' '], $out);   // old posts have Windows line ends
        $out = preg_replace('/[ \t]+/u', ' ', $out);
        $out = preg_replace('/ *\n */u', "\n", $out);
        $out = preg_replace("/\n{3,}/", "\n\n", $out);
        return trim($out);
    }
}

final class Youtube
{
    public static function idFromUrl(string $url): ?string
    {
        if (preg_match('~(?:youtube(?:-nocookie)?\.com/(?:watch\?(?:.*&)?v=|embed/|shorts/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})~', $url, $m)) {
            return $m[1];
        }
        return null;
    }
}
