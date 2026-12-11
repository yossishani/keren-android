<?php
namespace Keren;

/** An error with an HTTP status, turned into a JSON body by the router. */
class ApiError extends \RuntimeException
{
    public function __construct(public int $status, string $message, public ?array $details = null)
    {
        parent::__construct($message);
    }
}

final class Http
{
    /** Send `{"data": …}` with an ETag, answering 304 when the app already has this version. */
    public static function json(mixed $data, int $status = 200, int $maxAge = 60, array $meta = []): never
    {
        $body = ['data' => $data];
        if ($meta) {
            $body['meta'] = $meta;
        }
        $json = json_encode($body, JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES | JSON_INVALID_UTF8_SUBSTITUTE);
        $etag = '"' . substr(sha1($json), 0, 20) . '"';

        http_response_code($status);
        header('Content-Type: application/json; charset=utf-8');
        header('Access-Control-Allow-Origin: *');
        if ($status === 200 && ($_SERVER['REQUEST_METHOD'] ?? 'GET') === 'GET') {
            header('ETag: ' . $etag);
            header('Cache-Control: public, max-age=' . $maxAge);
            if (trim($_SERVER['HTTP_IF_NONE_MATCH'] ?? '') === $etag) {
                http_response_code(304);
                exit;
            }
        } else {
            header('Cache-Control: no-store');
        }
        echo $json;
        exit;
    }

    public static function error(int $status, string $message, ?array $details = null): never
    {
        $err = ['status' => $status, 'message' => $message];
        if ($details) {
            $err['details'] = $details;
        }
        http_response_code($status);
        header('Content-Type: application/json; charset=utf-8');
        header('Access-Control-Allow-Origin: *');
        header('Cache-Control: no-store');
        echo json_encode(['error' => $err], JSON_UNESCAPED_UNICODE | JSON_UNESCAPED_SLASHES);
        exit;
    }

    /** The request body as an array (JSON). */
    public static function body(): array
    {
        $raw = file_get_contents('php://input') ?: '';
        if ($raw === '') {
            return [];
        }
        $data = json_decode($raw, true);
        if (!is_array($data)) {
            throw new ApiError(400, 'The body must be a JSON object');
        }
        return $data;
    }

    /**
     * Writes need `Authorization: Bearer <token>`: config's admin_token, or (on the server) the one derived from
     * WordPress's AUTH_KEY that the yossishani.com MCP sends. With neither, writes are off.
     */
    public static function requireAdmin(array $config): void
    {
        static $tokens = null;
        $tokens ??= array_values(array_filter([
            (string) ($config['admin_token'] ?? ''),
            (string) Db::wpDerivedToken($config['wp_config'] ?? null, 'keren-app-api'),
        ], fn($t) => strlen($t) >= 20));
        $header = $_SERVER['HTTP_AUTHORIZATION'] ?? $_SERVER['REDIRECT_HTTP_AUTHORIZATION'] ?? '';
        $given = preg_match('/^Bearer\s+(\S+)$/i', $header, $m) ? $m[1] : '';
        if ($given !== '') {
            foreach ($tokens as $t) {
                if (hash_equals($t, $given)) {
                    return;
                }
            }
        }
        throw new ApiError(401, 'A valid admin token is required');
    }

    public static function intParam(string $name, int $default, int $min, int $max): int
    {
        $v = $_GET[$name] ?? null;
        if ($v === null || $v === '') {
            return $default;
        }
        if (!preg_match('/^-?\d+$/', (string) $v)) {
            throw new ApiError(400, "Parameter '$name' must be a whole number");
        }
        return max($min, min($max, (int) $v));
    }
}
