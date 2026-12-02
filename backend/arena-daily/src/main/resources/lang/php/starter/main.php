<?php
// Lê um comando JSON por linha e responde uma linha JSON. Você não precisa mudar este arquivo.
declare(strict_types=1);
require __DIR__ . '/solution.php';

while (($line = fgets(STDIN)) !== false) {
    if (trim($line) === '') {
        continue;
    }
    $message = json_decode($line);
    $reply = ['id' => $message->id ?? null, 'ok' => true];
    try {
        if ($message->op === 'reset') {
            reset_state();
        } else {
            $reply['data'] = handle($message->op, $message->args ?? new stdClass());
        }
    } catch (BusinessError $error) {
        $reply = ['id' => $message->id ?? null, 'ok' => false, 'error' => $error->getMessage()];
    }
    fwrite(STDOUT, json_encode($reply, JSON_UNESCAPED_UNICODE) . "\n");
}
