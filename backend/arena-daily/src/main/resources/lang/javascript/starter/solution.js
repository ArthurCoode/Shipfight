// Sua solução. O stdout é só para respostas: para depurar, use console.error.

/** Erro de regra de negócio: throw new BusinessError('CODIGO'). */
export class BusinessError extends Error {
  code
  constructor(code) {
    super(code)
    this.code = code
  }
}

/** Zera todo o estado. É chamado antes de cada caso de teste. */
export function reset() {}

/** Executa a operação e devolve o valor de "data". args pode não ter todas as chaves. */
export function handle(op, args) {
  throw new BusinessError('UNKNOWN_OP')
}
