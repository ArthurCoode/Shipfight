/** Erro de regra de negócio: throw new BusinessError("CODIGO"). */
public class BusinessError extends RuntimeException {
    public BusinessError(String code) {
        super(code);
    }
}
