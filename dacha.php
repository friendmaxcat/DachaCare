<?php
/**
 * DachaCare — серверный API входа/регистрации, подписки и админ-панели.
 * URL: https://pubcraft.gt.tc/dacha.php
 * Хостинг: InfinityFree (MySQL + PHP), база создаётся автоматически при первом запросе.
 *
 * Все запросы — POST с JSON {"action": "...", ...} (допускаются и обычные POST-поля).
 * Ответ всегда JSON: {"ok": true, ...} либо {"ok": false, "error": "..."}.
 */
header('Content-Type: application/json; charset=utf-8');
header('Access-Control-Allow-Origin: *');
header('Access-Control-Allow-Methods: GET, POST, OPTIONS');
header('Access-Control-Allow-Headers: Content-Type');
if (($_SERVER['REQUEST_METHOD'] ?? '') === 'OPTIONS') {
    echo json_encode(['ok' => true]);
    exit;
}

// --- Настройки подключения к MySQL (InfinityFree) ---
// MySQL Hostname берётся в панели хостинга (MySQL Databases). Если он отличается —
// укажите его первым в DB_HOSTS и при необходимости поменяйте DB_NAME.
const DB_HOSTS = [
    'sql306.infinityfree.com',
    '127.0.0.1',
    'localhost'
];
const DB_USER = 'if0_43730949';
const DB_PASS = 'xz2013zx';
const DB_NAME = 'if0_43730949_dacha';
const DB_CANDIDATES = [
    'if0_43730949_dacha',
    'if0_43730949_dachacare',
    'if0_43730949_main',
    'if0_43730949_pubcraft',
    'if0_43730949',
    'dacha'
];

const ADMIN_LOGIN = 'PublicCat';
const PAYMENT_CARD = '2200150268588719';
const DEFAULT_PRICE = '500';
const SUB_DAYS = 30;
const TOKEN_TTL = 0; // 0 = токены не истекают

function out($data, $status = 200)
{
    http_response_code($status);
    echo json_encode($data, JSON_UNESCAPED_UNICODE);
    exit;
}
function ok($extra = [])
{
    out(array_merge(['ok' => true], $extra));
}
function fail($msg, $status = 400)
{
    out(['ok' => false, 'error' => (string)$msg], $status);
}
function now_ms()
{
    return (int)(microtime(true) * 1000);
}

function connect_db()
{
    mysqli_report(MYSQLI_REPORT_OFF);
    $last = '';
    $names = array_unique(array_merge([DB_NAME], DB_CANDIDATES));
    foreach (DB_HOSTS as $host) {
        foreach ($names as $name) {
            $m = mysqli_init();
            @mysqli_options($m, MYSQLI_OPT_CONNECT_TIMEOUT, 2);
            if (@mysqli_real_connect($m, $host, DB_USER, DB_PASS, $name)) {
                $m->set_charset('utf8mb4');
                return [$m, $name, $host];
            }
            $last = $m->connect_error;
            $m->close();
        }
        // Пробуем подключиться без выбора базы и создать её
        $m = mysqli_init();
        @mysqli_options($m, MYSQLI_OPT_CONNECT_TIMEOUT, 2);
        if (@mysqli_real_connect($m, $host, DB_USER, DB_PASS)) {
            $m->set_charset('utf8mb4');
            if (@$m->query('CREATE DATABASE IF NOT EXISTS `' . DB_NAME . '` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci')) {
                if (@$m->select_db(DB_NAME)) {
                    return [$m, DB_NAME, $host];
                }
            }
            $last = $m->error;
        }
        $m->close();
    }
    fail('Не удалось подключиться к MySQL: ' . $last, 500);
}

list($db, $dbName, $dbHost) = connect_db();

function q(mysqli $db, $sql, $types = '', $params = [])
{
    $st = $db->prepare($sql);
    if (!$st) {
        fail('Ошибка SQL: ' . $db->error, 500);
    }
    if ($types !== '' && count($params) > 0) {
        $st->bind_param($types, ...$params);
    }
    if (!$st->execute()) {
        fail('Ошибка SQL: ' . $st->error, 500);
    }
    return $st;
}

function init_schema(mysqli $db)
{
    $db->query('CREATE TABLE IF NOT EXISTS dacha_users (
        id INT AUTO_INCREMENT PRIMARY KEY,
        login VARCHAR(64) NOT NULL UNIQUE,
        password_hash VARCHAR(255) NOT NULL,
        role VARCHAR(16) NOT NULL DEFAULT \'user\',
        region VARCHAR(255) NOT NULL DEFAULT \'\',
        subscription_until BIGINT NOT NULL DEFAULT 0,
        created_at BIGINT NOT NULL DEFAULT 0
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci');

    $db->query('CREATE TABLE IF NOT EXISTS dacha_sessions (
        token VARCHAR(64) PRIMARY KEY,
        user_id INT NOT NULL,
        created_at BIGINT NOT NULL DEFAULT 0
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci');

    $db->query('CREATE TABLE IF NOT EXISTS dacha_requests (
        id INT AUTO_INCREMENT PRIMARY KEY,
        user_id INT NOT NULL,
        amount VARCHAR(32) NOT NULL DEFAULT \'\',
        card VARCHAR(32) NOT NULL DEFAULT \'\',
        comment VARCHAR(500) NOT NULL DEFAULT \'\',
        status VARCHAR(16) NOT NULL DEFAULT \'pending\',
        created_at BIGINT NOT NULL DEFAULT 0,
        reviewed_at BIGINT NOT NULL DEFAULT 0
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci');

    $db->query('CREATE TABLE IF NOT EXISTS dacha_settings (
        k VARCHAR(64) PRIMARY KEY,
        v VARCHAR(255) NOT NULL DEFAULT \'\'
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci');

    $st = $db->prepare('INSERT IGNORE INTO dacha_settings (k, v) VALUES (?, ?)');
    $k = 'subscription_price';
    $v = DEFAULT_PRICE;
    $st->bind_param('ss', $k, $v);
    $st->execute();
    $st->close();
}
init_schema($db);

function get_price(mysqli $db)
{
    $st = q($db, 'SELECT v FROM dacha_settings WHERE k = ?', 's', ['subscription_price']);
    $st->bind_result($v);
    $price = $st->fetch() ? $v : DEFAULT_PRICE;
    $st->close();
    return $price !== '' ? $price : DEFAULT_PRICE;
}

function get_grok_key(mysqli $db)
{
    $st = q($db, 'SELECT v FROM dacha_settings WHERE k = ?', 's', ['grok_api_key']);
    $st->bind_result($v);
    $key = $st->fetch() ? trim((string)$v) : '';
    $st->close();
    return $key;
}

function user_row($row)
{
    if (!$row) {
        return null;
    }
    return [
        'id' => (int)$row['id'],
        'login' => $row['login'],
        'role' => $row['role'],
        'region' => $row['region'],
        'subscription_until' => (int)$row['subscription_until'],
        'created_at' => (int)$row['created_at'],
        'is_admin' => ($row['role'] === 'admin'),
        'active' => ($row['role'] === 'admin' || (int)$row['subscription_until'] > now_ms())
    ];
}

function fetch_user_by_id(mysqli $db, $id)
{
    $st = q($db, 'SELECT * FROM dacha_users WHERE id = ?', 'i', [$id]);
    $res = $st->get_result();
    $row = $res ? $res->fetch_assoc() : null;
    $st->close();
    return $row;
}

function fetch_user_by_login(mysqli $db, $login)
{
    $st = q($db, 'SELECT * FROM dacha_users WHERE login = ?', 's', [$login]);
    $res = $st->get_result();
    $row = $res ? $res->fetch_assoc() : null;
    $st->close();
    return $row;
}

function new_token(mysqli $db, $userId)
{
    $token = bin2hex(random_bytes(24));
    $st = q($db, 'INSERT INTO dacha_sessions (token, user_id, created_at) VALUES (?, ?, ?)',
        'sii', [$token, (int)$userId, now_ms()]);
    $st->close();
    return $token;
}

function require_token(mysqli $db, $in)
{
    $token = trim((string)($in['token'] ?? ''));
    if ($token === '') {
        fail('Требуется вход в аккаунт', 401);
    }
    $st = q($db, 'SELECT user_id, created_at FROM dacha_sessions WHERE token = ?', 's', [$token]);
    $st->bind_result($userId, $created);
    if (!$st->fetch()) {
        $st->close();
        fail('Сессия истекла, войдите снова', 401);
    }
    $st->close();
    if (TOKEN_TTL > 0 && (now_ms() - (int)$created) > TOKEN_TTL * 1000) {
        q($db, 'DELETE FROM dacha_sessions WHERE token = ?', 's', [$token])->close();
        fail('Сессия истекла, войдите снова', 401);
    }
    $row = fetch_user_by_id($db, $userId);
    if (!$row) {
        fail('Пользователь не найден', 401);
    }
    return user_row($row);
}

function require_admin(mysqli $db, $in)
{
    $user = require_token($db, $in);
    if (!$user['is_admin']) {
        fail('Доступ только для администратора', 403);
    }
    return $user;
}

function request_row($row)
{
    return [
        'id' => (int)$row['id'],
        'user_id' => (int)$row['user_id'],
        'user_login' => $row['user_login'] ?? '',
        'amount' => $row['amount'],
        'card' => $row['card'],
        'comment' => $row['comment'],
        'status' => $row['status'],
        'created_at' => (int)$row['created_at'],
        'reviewed_at' => (int)$row['reviewed_at']
    ];
}

// --- Входные данные ---
$in = is_array($_POST) ? $_POST : [];
$raw = @file_get_contents('php://input');
if ($raw !== false && $raw !== '') {
    $decoded = json_decode($raw, true);
    if (is_array($decoded)) {
        $in = array_merge($in, $decoded);
    }
}
$action = trim((string)($in['action'] ?? $_GET['action'] ?? ''));

try {
switch ($action) {
    case 'ping':
    case 'diag':
        ok([
            'database' => $dbName,
            'host' => $dbHost,
            'server_time' => now_ms(),
            'price' => get_price($db),
            'card' => PAYMENT_CARD,
            'users' => (int)$db->query('SELECT COUNT(*) FROM dacha_users')->fetch_row()[0],
            'requests' => (int)$db->query('SELECT COUNT(*) FROM dacha_requests')->fetch_row()[0]
        ]);

    case 'register':
        $login = trim((string)($in['login'] ?? ''));
        $password = (string)($in['password'] ?? '');
        if (mb_strlen($login, 'UTF-8') < 2 || mb_strlen($login, 'UTF-8') > 32) {
            fail('Логин должен содержать от 2 до 32 символов');
        }
        if (strlen($password) < 4) {
            fail('Пароль должен содержать не менее 4 символов');
        }
        if (fetch_user_by_login($db, $login)) {
            fail('Такой логин уже занят', 409);
        }
        $role = ($login === ADMIN_LOGIN) ? 'admin' : 'user';
        $hash = password_hash($password, PASSWORD_DEFAULT);
        $st = q($db, 'INSERT INTO dacha_users (login, password_hash, role, region, subscription_until, created_at)
            VALUES (?, ?, ?, "", 0, ?)', 'sssi', [$login, $hash, $role, now_ms()]);
        $id = (int)$db->insert_id;
        $st->close();
        $token = new_token($db, $id);
        ok([
            'token' => $token,
            'user' => user_row(fetch_user_by_id($db, $id)),
            'price' => get_price($db),
            'card' => PAYMENT_CARD,
            'grok_key' => get_grok_key($db)
        ]);

    case 'login':
        $login = trim((string)($in['login'] ?? ''));
        $password = (string)($in['password'] ?? '');
        $row = fetch_user_by_login($db, $login);
        if (!$row || !password_verify($password, $row['password_hash'])) {
            fail('Неверный логин или пароль', 401);
        }
        $token = new_token($db, (int)$row['id']);
        ok([
            'token' => $token,
            'user' => user_row(fetch_user_by_id($db, (int)$row['id'])),
            'price' => get_price($db),
            'card' => PAYMENT_CARD,
            'grok_key' => get_grok_key($db)
        ]);

    case 'me':
    case 'check':
        $user = require_token($db, $in);
        ok([
            'user' => $user,
            'price' => get_price($db),
            'card' => PAYMENT_CARD,
            'days' => SUB_DAYS,
            'grok_key' => get_grok_key($db)
        ]);

    case 'logout':
        $token = trim((string)($in['token'] ?? ''));
        if ($token !== '') {
            q($db, 'DELETE FROM dacha_sessions WHERE token = ?', 's', [$token])->close();
        }
        ok();

    case 'set_region':
        $user = require_token($db, $in);
        $region = mb_substr(trim((string)($in['region'] ?? '')), 0, 200, 'UTF-8');
        q($db, 'UPDATE dacha_users SET region = ? WHERE id = ?', 'si', [$region, $user['id']])->close();
        ok(['user' => user_row(fetch_user_by_id($db, $user['id']))]);

    case 'get_price':
        ok(['price' => get_price($db), 'card' => PAYMENT_CARD, 'days' => SUB_DAYS]);

    case 'set_price':
        require_admin($db, $in);
        $price = mb_substr(trim((string)($in['price'] ?? '')), 0, 32, 'UTF-8');
        if ($price === '') {
            fail('Укажите сумму подписки');
        }
        q($db, 'INSERT INTO dacha_settings (k, v) VALUES (\'subscription_price\', ?)
            ON DUPLICATE KEY UPDATE v = VALUES(v)', 's', [$price])->close();
        ok(['price' => $price]);

    case 'get_grok_key':
        require_token($db, $in);
        ok(['grok_key' => get_grok_key($db)]);

    case 'set_grok_key':
        require_admin($db, $in);
        $key = trim((string)($in['key'] ?? ''));
        if ($key !== '' && !preg_match('/^gsk_[A-Za-z0-9_-]{10,}$/', $key)) {
            fail('Некорректный формат ключа Grok (должен начинаться с gsk_)');
        }
        q($db, 'INSERT INTO dacha_settings (k, v) VALUES (\'grok_api_key\', ?)
            ON DUPLICATE KEY UPDATE v = VALUES(v)', 's', [$key])->close();
        ok(['grok_key' => $key]);

    case 'request_subscription':
        $user = require_token($db, $in);
        if ($user['active']) {
            fail('Подписка уже активна');
        }
        $comment = mb_substr(trim((string)($in['comment'] ?? '')), 0, 500, 'UTF-8');
        $price = get_price($db);
        q($db, 'INSERT INTO dacha_requests (user_id, amount, card, comment, status, created_at, reviewed_at)
            VALUES (?, ?, ?, ?, \'pending\', ?, 0)', 'isssi',
            [$user['id'], $price, PAYMENT_CARD, $comment, now_ms()])->close();
        ok(['id' => (int)$db->insert_id, 'amount' => $price, 'card' => PAYMENT_CARD, 'status' => 'pending']);

    case 'my_requests':
        $user = require_token($db, $in);
        $st = q($db, 'SELECT r.*, u.login AS user_login FROM dacha_requests r
            JOIN dacha_users u ON u.id = r.user_id
            WHERE r.user_id = ? ORDER BY r.created_at DESC', 'i', [$user['id']]);
        $res = $st->get_result();
        $list = [];
        while ($res && ($row = $res->fetch_assoc())) {
            $list[] = request_row($row);
        }
        $st->close();
        ok(['requests' => $list]);

    case 'list_requests':
        require_admin($db, $in);
        $status = trim((string)($in['status'] ?? ''));
        $sql = 'SELECT r.*, u.login AS user_login FROM dacha_requests r
            JOIN dacha_users u ON u.id = r.user_id';
        $params = [];
        $types = '';
        if ($status !== '' && in_array($status, ['pending', 'approved', 'rejected'], true)) {
            $sql .= ' WHERE r.status = ?';
            $types = 's';
            $params[] = $status;
        }
        $sql .= ' ORDER BY r.created_at DESC';
        $st = q($db, $sql, $types, $params);
        $res = $st->get_result();
        $list = [];
        while ($res && ($row = $res->fetch_assoc())) {
            $list[] = request_row($row);
        }
        $st->close();
        ok(['requests' => $list]);

    case 'review_request':
        require_admin($db, $in);
        $id = (int)($in['id'] ?? 0);
        $approve = !empty($in['approve']) && $in['approve'] !== 'false' && $in['approve'] !== '0';
        $st = q($db, 'SELECT * FROM dacha_requests WHERE id = ?', 'i', [$id]);
        $res = $st->get_result();
        $req = $res ? $res->fetch_assoc() : null;
        $st->close();
        if (!$req) {
            fail('Заявка не найдена', 404);
        }
        $status = $approve ? 'approved' : 'rejected';
        $now = now_ms();
        q($db, 'UPDATE dacha_requests SET status = ?, reviewed_at = ? WHERE id = ?',
            'sii', [$status, $now, $id])->close();
        if ($approve) {
            $target = fetch_user_by_id($db, (int)$req['user_id']);
            if ($target) {
                $base = max((int)$target['subscription_until'], $now);
                $until = $base + SUB_DAYS * 24 * 60 * 60 * 1000;
                q($db, 'UPDATE dacha_users SET subscription_until = ? WHERE id = ?',
                    'ii', [$until, (int)$req['user_id']])->close();
            }
        }
        ok(['status' => $status, 'id' => $id]);

    default:
        fail('Неизвестное действие: ' . $action);
}
} catch (Throwable $e) {
    fail('Ошибка сервера PHP: ' . $e->getMessage(), 500);
}
