<?php
// Sua solução. O stdout é só para respostas: para depurar, use fwrite(STDERR, ...).
declare(strict_types=1);

/** Erro de regra de negócio: throw new BusinessError('CODIGO'). */
class BusinessError extends Exception
{
}

/** Zera todo o estado. É chamado antes de cada caso de teste. */
function reset_state(): void
{
}

/** Executa a operação e devolve o valor de "data". Use $args->nome ?? null: a chave pode não vir. */
function handle(string $op, object $args): mixed
{
    throw new BusinessError('UNKNOWN_OP');
}
