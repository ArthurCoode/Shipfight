import java.util.Map;

/**
 * Sua solução. O stdout é só para respostas: para depurar, use System.err.
 * Valores JSON: Map<String, Object>, List<Object>, String, Long, Double, Boolean e null.
 */
public class Solution {

    /** Zera todo o estado. É chamado antes de cada caso de teste. */
    public void reset() {
    }

    /** Executa a operação e devolve o valor de "data". args pode não ter todas as chaves. */
    public Object handle(String op, Map<String, Object> args) {
        throw new BusinessError("UNKNOWN_OP");
    }
}
