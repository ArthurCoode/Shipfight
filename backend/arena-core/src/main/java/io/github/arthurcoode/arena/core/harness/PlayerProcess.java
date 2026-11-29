package io.github.arthurcoode.arena.core.harness;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.arthurcoode.arena.core.json.Json;
import io.github.arthurcoode.arena.core.json.JsonMatcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Um processo do jogador em execução (local agora; num container a partir da Etapa 2).
 *
 * <p>Três armadilhas de pipes tratadas aqui (ADR 0018):
 * <ol>
 *   <li><b>stderr não drenado trava o programa.</b> O pipe tem buffer de ~64 KB. Se ninguém
 *       lê, o programa bloqueia no {@code write} e parece um TIMEOUT. Uma thread dedicada
 *       lê o stderr o tempo todo, guarda os primeiros 64 KB e descarta o resto.</li>
 *   <li><b>{@code readLine()} não tem limite.</b> Um programa que imprime 100 MB sem quebra
 *       de linha derrubaria o worker por falta de memória. Aqui o stdout é lido em blocos e
 *       uma linha maior que {@code maxLineBytes} vira {@link CaseStatus#INVALID_OUTPUT}.</li>
 *   <li><b>Parar de ler depois do limite também trava.</b> O escritor bloqueia no pipe cheio
 *       (no Docker, até o {@code docker kill} chega a travar). Por isso, depois do limite, a
 *       thread continua drenando e descartando.</li>
 * </ol>
 *
 * <p>As leituras acontecem em threads próprias e as linhas chegam por uma fila. Assim o
 * harness consegue esperar a resposta com prazo ({@code poll} com timeout), o que uma
 * leitura bloqueante direta não permite.
 */
public final class PlayerProcess implements AutoCloseable {

    public static final int STDERR_LIMIT_BYTES = 64 * 1024;

    private static final Object EOF = new Object();
    private static final Object TOO_LONG = new Object();
    private static final int CHUNK_BYTES = 64 * 1024;
    private static final int PREVIEW_CHARS = 80;

    private final Process process;
    private final int maxLineBytes;
    private final Runnable killHook;
    private final BlockingQueue<Object> lines = new LinkedBlockingQueue<>();
    private final ByteArrayOutputStream stderr = new ByteArrayOutputStream();
    private long nextId;

    /**
     * @param killHook ação extra ao matar (ex.: {@code docker kill}, porque matar o cliente
     *                 {@code docker run} não para o container). Pode ser {@code null}.
     */
    public PlayerProcess(Process process, int maxLineBytes, Runnable killHook) {
        this.process = process;
        this.maxLineBytes = maxLineBytes;
        this.killHook = killHook;
        Thread.ofPlatform().daemon().name("arena-stdout-" + process.pid()).start(this::readStdout);
        Thread.ofPlatform().daemon().name("arena-stderr-" + process.pid()).start(this::drainStderr);
    }

    /** Par mensagem enviada / resposta recebida. */
    public record Exchange(ObjectNode sent, ObjectNode response) {
    }

    /**
     * Envia um comando e espera a resposta até {@code deadlineNanos} (valor de
     * {@link System#nanoTime()}).
     */
    public Exchange request(ObjectNode payload, long deadlineNanos) throws ProtocolFailure {
        long id = ++nextId;
        ObjectNode message = Json.MAPPER.createObjectNode();
        message.put("id", id);
        message.setAll(payload);
        byte[] data = (Json.write(message) + "\n").getBytes(StandardCharsets.UTF_8);
        try {
            OutputStream stdin = process.getOutputStream();
            stdin.write(data);
            stdin.flush();
        } catch (IOException e) {
            throw new ProtocolFailure(CaseStatus.CRASHED, "o processo encerrou antes de receber o comando");
        }

        long remaining = deadlineNanos - System.nanoTime();
        if (remaining <= 0) {
            throw new ProtocolFailure(CaseStatus.TIMEOUT, "prazo esgotado");
        }
        Object item;
        try {
            item = lines.poll(remaining, TimeUnit.NANOSECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ProtocolFailure(CaseStatus.TIMEOUT, "avaliação interrompida");
        }
        if (item == null) {
            throw new ProtocolFailure(CaseStatus.TIMEOUT, "sem resposta dentro do prazo");
        }
        if (item == EOF) {
            throw new ProtocolFailure(CaseStatus.CRASHED, "o processo encerrou (veja o stderr)");
        }
        if (item == TOO_LONG) {
            throw new ProtocolFailure(CaseStatus.INVALID_OUTPUT,
                    "linha maior que " + maxLineBytes + " bytes no stdout");
        }
        return new Exchange(message, parseResponse(stripTrailingCarriageReturns((byte[]) item), id));
    }

    private ObjectNode parseResponse(byte[] line, long expectedId) throws ProtocolFailure {
        String text;
        try {
            // Decodificação ESTRITA: byte inválido é erro, não '?'. (new String(...) trocaria em silêncio.)
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(line))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new ProtocolFailure(CaseStatus.INVALID_OUTPUT, "saída não é UTF-8 válido: " + preview(line));
        }
        if (text.isBlank()) {
            throw new ProtocolFailure(CaseStatus.INVALID_OUTPUT, "linha vazia no stdout");
        }
        JsonNode response;
        try {
            response = Json.MAPPER.readTree(text);
        } catch (JsonProcessingException e) {
            throw new ProtocolFailure(CaseStatus.INVALID_OUTPUT, "saída não é JSON: " + preview(line));
        }
        if (response == null || !response.isObject()) {
            throw new ProtocolFailure(CaseStatus.INVALID_OUTPUT, "a resposta precisa ser um objeto JSON");
        }
        JsonNode responseId = response.get("id");
        if (responseId == null || !responseId.isNumber()
                || !JsonMatcher.numericEquals(responseId, Json.MAPPER.getNodeFactory().numberNode(expectedId))) {
            throw new ProtocolFailure(CaseStatus.INVALID_OUTPUT, "resposta com id "
                    + (responseId == null ? "ausente" : Json.compact(responseId)) + "; esperado " + expectedId);
        }
        return (ObjectNode) response;
    }

    private void readStdout() {
        InputStream stdout = process.getInputStream();
        byte[] chunk = new byte[CHUNK_BYTES];
        LineBuffer buffer = new LineBuffer();
        try {
            int read;
            while ((read = stdout.read(chunk)) != -1) {
                buffer.append(chunk, read);
                byte[] line;
                while ((line = buffer.pollLine()) != null) {
                    if (line.length > maxLineBytes) {
                        overflow(stdout, chunk);
                        return;
                    }
                    lines.add(line);
                }
                if (buffer.pending() > maxLineBytes) {
                    overflow(stdout, chunk);
                    return;
                }
            }
        } catch (IOException ignored) {
            // pipe fechado: tratado como fim de stream
        }
        lines.add(EOF);
    }

    private void overflow(InputStream stdout, byte[] chunk) {
        lines.add(TOO_LONG);
        try {
            while (stdout.read(chunk) != -1) {
                // descarta: só mantém o pipe fluindo até o processo ser destruído
            }
        } catch (IOException ignored) {
            // processo destruído
        }
    }

    private void drainStderr() {
        InputStream err = process.getErrorStream();
        byte[] chunk = new byte[CHUNK_BYTES];
        try {
            int read;
            while ((read = err.read(chunk)) != -1) {
                synchronized (stderr) {
                    int room = STDERR_LIMIT_BYTES - stderr.size();
                    if (room > 0) {
                        stderr.write(chunk, 0, Math.min(read, room));
                    }
                }
            }
        } catch (IOException ignored) {
            // processo destruído
        }
    }

    public String stderrText() {
        synchronized (stderr) {
            return stderr.toString(StandardCharsets.UTF_8);
        }
    }

    /** Destrói o processo imediatamente. */
    public void kill() {
        if (killHook != null) {
            try {
                killHook.run();
            } catch (RuntimeException ignored) {
                // melhor esforço: o destroyForcibly abaixo ainda roda
            }
        }
        process.destroyForcibly();
        waitFor(10);
    }

    /** Encerramento normal: fecha o stdin (o programa recebe EOF e sai) e espera um pouco. */
    @Override
    public void close() {
        try {
            process.getOutputStream().close();
        } catch (IOException ignored) {
            // já fechado
        }
        if (!waitFor(3)) {
            kill();
        }
    }

    private boolean waitFor(int seconds) {
        try {
            return process.waitFor(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static byte[] stripTrailingCarriageReturns(byte[] line) {
        int end = line.length;
        while (end > 0 && line[end - 1] == '\r') {
            end--;
        }
        return end == line.length ? line : Arrays.copyOf(line, end);
    }

    private static String preview(byte[] line) {
        String text = new String(line, 0, Math.min(line.length, PREVIEW_CHARS * 4), StandardCharsets.UTF_8);
        return "'" + (text.length() > PREVIEW_CHARS ? text.substring(0, PREVIEW_CHARS) : text) + "'";
    }

    /** Buffer de bytes que entrega linhas completas (até '\n') sem copiar o resto a cada linha. */
    private static final class LineBuffer {
        private byte[] data = new byte[CHUNK_BYTES];
        private int start;
        private int end;

        void append(byte[] source, int length) {
            if (end + length > data.length) {
                int pending = end - start;
                if (pending + length > data.length) {
                    data = Arrays.copyOfRange(data, start, start + Math.max(data.length * 2, pending + length));
                } else {
                    System.arraycopy(data, start, data, 0, pending);
                }
                start = 0;
                end = pending;
            }
            System.arraycopy(source, 0, data, end, length);
            end += length;
        }

        byte[] pollLine() {
            for (int i = start; i < end; i++) {
                if (data[i] == '\n') {
                    byte[] line = Arrays.copyOfRange(data, start, i);
                    start = i + 1;
                    return line;
                }
            }
            return null;
        }

        int pending() {
            return end - start;
        }
    }
}
