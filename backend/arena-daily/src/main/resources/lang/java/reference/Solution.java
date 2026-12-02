import java.util.Map;
import java.util.Set;

public class Solution {
    @SuppressWarnings("unchecked")
    private final Engine engine = new Engine((Map<String, Object>) Json.parse(__PROGRAM__), 99, Set.of());

    public void reset() {
        engine.reset();
    }

    public Object handle(String op, Map<String, Object> args) {
        Map<String, Object> answer = engine.call(op, args);
        if (!(Boolean) answer.get("ok")) {
            throw new BusinessError((String) answer.get("error"));
        }
        return answer.get("data");
    }
}
