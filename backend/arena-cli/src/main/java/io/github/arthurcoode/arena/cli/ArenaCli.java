package io.github.arthurcoode.arena.cli;

import io.github.arthurcoode.arena.core.ArenaException;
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
        description = "Avaliador local da Arena (Etapa 1).",
        subcommands = {EvaluateCommand.class, ScoreCommand.class, ValidateCommand.class})
public final class ArenaCli implements Runnable {

    public static final int EXIT_USAGE = 2;

    @CommandLine.Spec
    CommandLine.Model.CommandSpec spec;

    @Override
    public void run() {
        spec.commandLine().usage(spec.commandLine().getOut());
    }

    public static CommandLine commandLine() {
        CommandLine commandLine = new CommandLine(new ArenaCli());
        commandLine.setExecutionExceptionHandler((exception, cmd, parseResult) -> {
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
