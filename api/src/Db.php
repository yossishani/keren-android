<?php
namespace Keren;

/**
 * The one database connection, shared by the WordPress adapter (WordPress's tables) and AppStore (the app's own
 * `keren_app_*` tables, which outlive WordPress). On the server the login is read out of wp-config.php
 * (config 'wp_config'), so the password lives in one place; locally it comes from the 'db' block.
 */
final class Db
{
    private static ?self $one = null;

    private function __construct(public \PDO $pdo, public string $wpPrefix)
    {
    }

    public static function get(array $config): self
    {
        if (self::$one) {
            return self::$one;
        }
        $db = $config['db'];
        if (!empty($config['wp_config'])) {
            $db = array_merge($db, self::readWpConfig($config['wp_config']));
        }
        $host = $db['host'];
        $port = $db['port'] ?? 3306;
        if (preg_match('/^(.+):(\d+)$/', $host, $m)) {   // wp-config allows "host:port"
            [$host, $port] = [$m[1], (int) $m[2]];
        }
        $pdo = new \PDO(
            "mysql:host=$host;port=$port;dbname={$db['name']};charset=utf8mb4",
            $db['user'],
            $db['pass'],
            [\PDO::ATTR_ERRMODE => \PDO::ERRMODE_EXCEPTION, \PDO::ATTR_DEFAULT_FETCH_MODE => \PDO::FETCH_ASSOC, \PDO::ATTR_EMULATE_PREPARES => false],
        );
        $pdo->exec("SET time_zone = '+00:00'");          // stored times are UTC; the API prints them in Asia/Jerusalem
        return self::$one = new self($pdo, $db['prefix']);
    }

    /** DB_NAME / DB_USER / DB_PASSWORD / DB_HOST and $table_prefix, read as text (wp-config.php is not run). */
    private static function readWpConfig(string $path): array
    {
        $src = @file_get_contents($path);
        if ($src === false) {
            throw new \RuntimeException('Cannot read wp-config.php');
        }
        $get = function (string $const) use ($src): ?string {
            return preg_match("/define\(\s*['\"]" . $const . "['\"]\s*,\s*(['\"])(.*?)\\1\s*\)/s", $src, $m) ? stripcslashes($m[2]) : null;
        };
        $out = array_filter([
            'name' => $get('DB_NAME'),
            'user' => $get('DB_USER'),
            'pass' => $get('DB_PASSWORD'),
            'host' => $get('DB_HOST'),
        ], fn($v) => $v !== null);
        if (preg_match('/\$table_prefix\s*=\s*([\'"])(.*?)\1/', $src, $m)) {
            $out['prefix'] = $m[2];
        }
        return $out;
    }

    /**
     * A secret derived from WordPress's AUTH_KEY: the token the yossishani.com MCP uses for writes
     * (`sha256('keren-app-api|' . AUTH_KEY)`, computed the same way there - see yossishani/p/mcp/keren-app.php).
     * Nothing to configure or copy; rotating WordPress's salts rotates it. Null without a readable wp-config.php.
     */
    public static function wpDerivedToken(?string $wpConfig, string $purpose): ?string
    {
        if (!$wpConfig) {
            return null;
        }
        $src = @file_get_contents($wpConfig);
        if ($src === false || !preg_match("/define\\(\\s*['\"]AUTH_KEY['\"]\\s*,\\s*'((?:[^'\\\\]|\\\\.)*)'/", $src, $m)) {
            return null;
        }
        return hash('sha256', $purpose . '|' . stripcslashes($m[1]));
    }
}
