package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.ArenaException;
import io.github.arthurcoode.arena.core.submission.SubmissionRejectedException;
import picocli.CommandLine;
import picocli.CommandLine.Command;

import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;

/**
 * Ponto de entrada: {@code arena evaluate | score | validate}.
 *
 * <p>Erros esperados ({@link ArenaException}: kit inválido, pasta sem main.py...) viram uma
 * linha de mensagem e código de saída 2, sem stack trace.
 */
@Command(name = "arena",
        mixinStandardHelpOptions = true,
        version = "arena-cli 0.1.0",
        description = "Avaliador da Arena: roda submissões no sandbox (Docker + gVisor).",
        subcommands = {EvaluateCommand.class, ScoreCommand.class, ValidateCommand.class})
public final class ArenaCli implements Runnable {

    public static final int EXIT_USAGE = 2;
    /** Mesmo código do avaliador Python para submissão recusada. */
    public static final int EXIT_REJECTED = 3;

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    public static CommandLine commandLine() {
        CommandLine commandLine = new CommandLine(new ArenaCli());
        commandLine.setExecutionExceptionHandler((exception, cmd, parseResult) -> {
            if (exception instanceof SubmissionRejectedException) {
                cmd.getErr().println("submissão rejeitada: " + exception.getMessage());
                return EXIT_REJECTED;
            }
            if (exception instanceof ArenaException) {
                cmd.getErr().println("erro: " + exception.getMessage());
                return EXIT_USAGE;
            }
            throw exception;
        });
        return commandLine;
    }

    public static void main(String[] args) {
        // UTF-8 explícito: no Windows o console usaria a code page local e "ã" sairia quebrado.
        CommandLine commandLine = commandLine()
                .setOut(new PrintWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8), true))
                .setErr(new PrintWriter(new OutputStreamWriter(System.err, StandardCharsets.UTF_8), true));
        System.exit(commandLine.execute(args));
    }
}
