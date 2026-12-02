"""Sua solução. O stdout é só para respostas: para depurar, use print(..., file=sys.stderr)."""


class BusinessError(Exception):
    """Erro de regra de negócio: raise BusinessError("CODIGO")."""

    def __init__(self, code):
        super().__init__(code)
        self.code = code


def reset():
    """Zera todo o estado. É chamado antes de cada caso de teste."""


def handle(op, args):
    """Executa a operação e devolve o valor de "data". args é um dict e pode não ter todas as chaves."""
    raise BusinessError("UNKNOWN_OP")
