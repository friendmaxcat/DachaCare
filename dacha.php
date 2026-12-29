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

// --- ИИ: ключи провайдеров хранятся ТОЛЬКО на сервере, в приложение не передаются ---
// Основной провайдер — Groq (НЕ x.ai): https://console.groq.com/keys
const GROQ_API_URL = 'https://api.groq.com/openai/v1';
const GROQ_API_KEY = ''; // можно задать здесь или в панели администратора (dacha_settings.grok_api_key)
const GROQ_MODELS = ['llama-3.3-70b-versatile', 'llama-3.1-8b-instant', 'meta-llama/llama-4-scout-17b-16e-instruct'];
const GROQ_VISION_MODELS = ['meta-llama/llama-4-scout-17b-16e-instruct', 'llama-3.2-90b-vision-preview'];
// Резервный провайдер (pubex5), если Groq не отвечает или ключ отклонён.
const PUBAI_API_URL = 'https://pbai.gt.tc/index.php?v1';
const PUBAI_MODEL = 'pubex5';
const PUBAI_API_KEY = 'pubai_d431a5babbe412e7942b52f96566e237a870dd804afa2300';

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

function get_setting(mysqli $db, $key, $default = '')
{
    $st = q($db, 'SELECT v FROM dacha_settings WHERE k = ?', 's', [$key]);
    $st->bind_result($v);
    $value = $st->fetch() ? $v : $default;
    $st->close();
    return $value;
}

function set_setting(mysqli $db, $key, $value)
{
    q($db, 'INSERT INTO dacha_settings (k, v) VALUES (?, ?)
        ON DUPLICATE KEY UPDATE v = VALUES(v)', 'ss', [$key, $value])->close();
}

function ai_keys(mysqli $db)
{
    return [
        'groq' => trim((string)(get_setting($db, 'grok_api_key', (string)(getenv('GROQ_API_KEY') ?: GROQ_API_KEY)))),
        'pubai' => trim((string)(getenv('PUBAI_API_KEY') ?: PUBAI_API_KEY)),
        'groq_model' => trim((string)get_setting($db, 'groq_model', GROQ_MODELS[0])) ?: GROQ_MODELS[0],
    ];
}

function ai_status_payload(mysqli $db)
{
    $keys = ai_keys($db);
    return [
        'groq_configured' => $keys['groq'] !== '',
        'fallback_configured' => $keys['pubai'] !== '',
        'groq_model' => $keys['groq_model'],
        'fallback_model' => PUBAI_MODEL,
    ];
}

/** POST JSON с Authorization: Bearer. Возвращает [HTTP-код, тело ответа]. */
function http_post_json($url, $headers, $payload, $timeout = 28)
{
    $json = json_encode($payload, JSON_UNESCAPED_UNICODE);
    if (function_exists('curl_init')) {
        $lastErr = '';
        for ($attempt = 1; $attempt <= 2; $attempt++) {
            $ch = curl_init($url);
            curl_setopt_array($ch, [
                CURLOPT_POST => true,
                CURLOPT_POSTFIELDS => $json,
                CURLOPT_HTTPHEADER => $headers,
                CURLOPT_RETURNTRANSFER => true,
                CURLOPT_TIMEOUT => $timeout,
                CURLOPT_CONNECTTIMEOUT => 8,
                CURLOPT_USERAGENT => 'DachaCare/1.0',
                CURLOPT_SSL_VERIFYPEER => true,
            ]);
            $body = curl_exec($ch);
            $code = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
            $err = curl_error($ch);
            curl_close($ch);
            if ($body !== false) {
                return [$code, $body];
            }
            $lastErr = $err;
        }
        throw new RuntimeException('сбой соединения: ' . $lastErr);
    }
    $ctx = stream_context_create(['http' => [
        'method' => 'POST',
        'header' => implode("\r\n", $headers) . "\r\nContent-Length: " . strlen($json),
        'content' => $json,
        'timeout' => $timeout,
        'ignore_errors' => true,
    ]]);
    $body = @file_get_contents($url, false, $ctx);
    if ($body === false) {
        throw new RuntimeException('сбой соединения');
    }
    $code = 0;
    if (isset($http_response_header[0]) && preg_match('/\s(\d{3})\s/', $http_response_header[0], $m)) {
        $code = (int)$m[1];
    }
    return [$code, $body];
}

/**
 * Запрос к Groq (OpenAI-совместимый API, НЕ x.ai).
 * При 401/403 (ключ отклонён) сразу переключаемся на резервный провайдер.
 */
function ask_groq($key, $preferredModel, $messages, $hasImage, $temperature)
{
    $models = $hasImage
        ? array_merge(GROQ_VISION_MODELS, GROQ_MODELS)
        : array_merge([$preferredModel], GROQ_MODELS);
    $models = array_values(array_unique($models));
    $lastError = 'Groq недоступен';
    foreach ($models as $model) {
        $payload = [
            'model' => $model,
            'messages' => $messages,
            'temperature' => $temperature,
            'max_tokens' => 1400,
        ];
        [$code, $body] = http_post_json(
            GROQ_API_URL . '/chat/completions',
            ['Authorization: Bearer ' . $key, 'Content-Type: application/json'],
            $payload,
            35
        );
        $data = json_decode($body, true);
        if ($code >= 200 && $code < 300 && is_array($data)) {
            $msg = $data['choices'][0]['message'] ?? [];
            $answer = trim((string)($msg['content'] ?? ''));
            if ($answer === '') {
                $answer = trim((string)($msg['reasoning_content'] ?? ''));
            }
            if ($answer !== '') {
                return [
                    'answer' => $answer,
                    'provider' => 'groq',
                    'model' => (string)($data['model'] ?? $model),
                    'citations' => [],
                ];
            }
            $lastError = 'Groq: пустой ответ';
            continue;
        }
        $detail = is_array($data) && isset($data['error']['message'])
            ? $data['error']['message']
            : ('HTTP ' . $code . ' ' . mb_substr((string)$body, 0, 160, 'UTF-8'));
        $lastError = 'Groq: ' . $detail;
        // Ключ отклонён или закончился — нет смысла перебирать модели.
        if ($code === 401 || $code === 403) {
            throw new RuntimeException($lastError);
        }
        if ($code >= 400 && $code <= 404) {
            continue;
        }
        break;
    }
    throw new RuntimeException($lastError);
}

/** Резервный провайдер: https://pbai.gt.tc/index.php?v1, модель pubex5. */
function ask_pubai($key, $message, $history)
{
    $payload = ['model' => PUBAI_MODEL, 'message' => $message];
    if (!empty($history)) {
        $payload['history'] = $history;
    }
    [$code, $body] = http_post_json(
        PUBAI_API_URL,
        ['Authorization: Bearer ' . $key, 'Content-Type: application/json'],
        $payload,
        35
    );
    $data = json_decode($body, true);
    if ($code < 200 || $code >= 300 || !is_array($data)) {
        $detail = is_array($data) ? (string)($data['error'] ?? $data['message'] ?? '') : '';
        throw new RuntimeException('Резервный ИИ: HTTP ' . $code . ($detail !== '' ? ' — ' . $detail : ' ' . mb_substr((string)$body, 0, 160, 'UTF-8')));
    }
    $answer = trim((string)($data['answer'] ?? ''));
    if ($answer === '') {
        throw new RuntimeException('Резервный ИИ: пустой ответ');
    }
    return [
        'answer' => $answer,
        'provider' => 'pubai',
        'model' => (string)($data['model'] ?? PUBAI_MODEL),
        'citations' => [],
    ];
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
            'grok_key' => '' // ключ используется только на сервере, в приложение не передаётся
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
            'grok_key' => '' // ключ используется только на сервере, в приложение не передаётся
        ]);

    case 'me':
    case 'check':
        $user = require_token($db, $in);
        ok([
            'user' => $user,
            'price' => get_price($db),
            'card' => PAYMENT_CARD,
            'days' => SUB_DAYS,
            'grok_key' => '' // ключ используется только на сервере, в приложение не передаётся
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
    case 'ai_status':
        require_token($db, $in);
        // Сам ключ никогда не передаётся в приложение — только признак его наличия.
        ok(ai_status_payload($db));

    case 'set_grok_key':
        require_admin($db, $in);
        $key = trim((string)($in['key'] ?? ''));
        if ($key !== '' && !preg_match('/^gsk_[A-Za-z0-9_-]{10,}$/', $key)) {
            fail('Некорректный формат ключа Groq (должен начинаться с gsk_)');
        }
        set_setting($db, 'grok_api_key', $key);
        $model = trim((string)($in['model'] ?? ''));
        if ($model !== '') {
            set_setting($db, 'groq_model', mb_substr($model, 0, 100, 'UTF-8'));
        }
        ok(ai_status_payload($db));

    case 'ai_chat':
        require_token($db, $in);
        $message = mb_substr(trim((string)($in['message'] ?? '')), 0, 8000, 'UTF-8');
        if ($message === '') {
            fail('Введите сообщение');
        }
        $system = mb_substr(trim((string)($in['system'] ?? '')), 0, 4000, 'UTF-8');
        $image = trim((string)($in['image_base64'] ?? ''));
        if (strlen($image) > 3000000) {
            fail('Фото слишком большое');
        }
        $temperature = is_numeric($in['temperature'] ?? null)
            ? max(0, min(1.5, (float)$in['temperature']))
            : 0.3;
        $history = [];
        $rawHistory = $in['history'] ?? [];
        if (is_string($rawHistory)) {
            $decoded = json_decode($rawHistory, true);
            $rawHistory = is_array($decoded) ? $decoded : [];
        }
        if (is_array($rawHistory)) {
            foreach ($rawHistory as $item) {
                if (is_array($item) && count($item) >= 2) {
                    $q = mb_substr(trim((string)($item[0] ?? '')), 0, 2000, 'UTF-8');
                    $a = mb_substr(trim((string)($item[1] ?? '')), 0, 2000, 'UTF-8');
                    if ($q !== '' && $a !== '') {
                        $history[] = [$q, $a];
                    }
                }
            }
            $history = array_slice($history, -8);
        }
        $messages = [];
        if ($system !== '') {
            $messages[] = ['role' => 'system', 'content' => $system];
        }
        foreach ($history as $pair) {
            $messages[] = ['role' => 'user', 'content' => $pair[0]];
            $messages[] = ['role' => 'assistant', 'content' => $pair[1]];
        }
        if ($image !== '') {
            $messages[] = ['role' => 'user', 'content' => [
                ['type' => 'text', 'text' => $message],
                ['type' => 'image_url', 'image_url' => ['url' => 'data:image/jpeg;base64,' . $image]],
            ]];
        } else {
            $messages[] = ['role' => 'user', 'content' => $message];
        }
        $keys = ai_keys($db);
        $errors = [];
        // Основной провайдер — Groq, при сбое автоматически резервный (pubex5).
        if ($keys['groq'] !== '') {
            try {
                $res = ask_groq($keys['groq'], $keys['groq_model'], $messages, $image !== '', $temperature);
                ok(['ms' => round((microtime(true) - $_SERVER['REQUEST_TIME_FLOAT']) * 1000)] + $res);
            } catch (Throwable $e) {
                $errors[] = $e->getMessage();
            }
        } else {
            $errors[] = 'Groq: ключ не настроен администратором';
        }
        if ($keys['pubai'] !== '') {
            $pubMessage = ($system !== '' ? $system . "\n\n" : '') . $message;
            if ($image !== '') {
                $pubMessage .= "\n\n[К приложенному фото: резервный текстовый ИИ не видит изображение, ответьте по описанию.]";
            }
            try {
                $res = ask_pubai($keys['pubai'], $pubMessage, $history);
                ok(['ms' => round((microtime(true) - $_SERVER['REQUEST_TIME_FLOAT']) * 1000)] + $res);
            } catch (Throwable $e) {
                $errors[] = $e->getMessage();
            }
        } else {
            $errors[] = 'Резервный ИИ: ключ не настроен';
        }
        fail('ИИ временно недоступен: ' . implode('; ', $errors), 502);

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
