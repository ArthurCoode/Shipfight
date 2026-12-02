import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Lê um comando JSON por linha e responde uma linha JSON. Você não precisa mudar este arquivo. */
public class Main {
    @SuppressWarnings("unchecked")
    public static void main(String[] unused) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintStream out = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        Solution solution = new Solution();
        for (String line = in.readLine(); line != null; line = in.readLine()) {
            if (line.isBlank()) {
                continue;
            }
            Map<String, Object> message = (Map<String, Object>) Json.parse(line);
            Map<String, Object> reply = new LinkedHashMap<>();
            reply.put("id", message.get("id"));
            try {
                Object data = null;
                boolean reset = "reset".equals(message.get("op"));
                if (reset) {
                    solution.reset();
                } else {
                    Object args = message.get("args");
                    data = solution.handle((String) message.get("op"), args == null ? Map.of() : (Map<String, Object>) args);
                }
                reply.put("ok", true);
                if (!reset) {
                    reply.put("data", data);
                }
            } catch (BusinessError error) {
                reply.put("ok", false);
                reply.put("error", error.getMessage());
            }
            out.println(Json.write(reply));
        }
    }
}
