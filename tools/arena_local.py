#!/usr/bin/env python3
"""
Shipfight: avaliador local (Etapa 0).

Implementa o harness da seção 8 da especificação. Envia os casos de teste ao
programa do jogador por stdin/stdout em JSON Lines e compara as respostas.
É o protótipo do que a Etapa 1 vai reimplementar em Java (arena-core): o
comportamento daqui é a referência do contrato (ADRs 0016, 0018 e 0019).

Comandos:
  run       roda testes PÚBLICOS e mostra o que era esperado em cada falha
  evaluate  roda os testes OCULTOS de uma rodada (cumulativo 1..N) e dá o placar
  score     pontuação de uma partida inteira (uma submissão por rodada)
  validate  valida o kit (reference 100%, starter falha em cada caso novo etc.)

Segurança (regra 7 do briefing): `evaluate` e `score` exigem --docker (o
código roda num container sem rede e com limites) ou --trusted (você garante que
o código é seu ou do kit). `run` e `validate` rodam localmente porque são feitos
para o seu próprio código e para o código do kit.

Dependências: biblioteca padrão. Os comandos que leem o kit.yaml precisam do
PyYAML (python -m pip install pyyaml).
"""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import os
import queue
import shutil
import stat
import subprocess
import sys
import tempfile
import threading
import time
import uuid
import zipfile
from collections import Counter
from dataclasses import dataclass
from fractions import Fraction
from pathlib import Path, PurePosixPath

HARNESS_VERSION = "0.1.0"
MAX_RESTARTS = 3
# Folga para o processo/container subir, somada ao timeout do caso no aquecimento.
# Pequena de propósito: um programa travado na inicialização não pode gastar o tempo total.
BOOT_ALLOWANCE_S = {"local": 1.0, "docker": 3.0}
STDERR_LIMIT_BYTES = 64 * 1024
MAX_UNCOMPRESSED_BYTES = 1024 * 1024
REFERENCE_TIME_BUDGET = Fraction(1, 10)  # a reference usa no máximo 10% do timeout do caso
DEFAULT_DOCKER_IMAGE = "python:3.12-slim"

# Variáveis que removem fontes ocultas de não determinismo (ADR 0016).
PYTHON_ENV = {
    "PYTHONUNBUFFERED": "1",
    "PYTHONDONTWRITEBYTECODE": "1",
    "PYTHONHASHSEED": "0",
    "PYTHONUTF8": "1",
}

DEFAULT_LIMITS = {
    "total_timeout_ms": 20000,
    "case_timeout_ms": 2000,
    "memory_mb": 256,
    "cpus": 0.5,
    "pids": 64,
    "max_output_bytes": 65536,
    "max_submission_bytes": 262144,
    "max_files": 20,
    "allowed_extensions": [".py", ".md", ".txt"],
}
DEFAULT_ENTRYPOINT = ["python", "-u", "main.py"]

PASSED = "PASSED"
FAILED = "FAILED"
TIMEOUT = "TIMEOUT"
CRASHED = "CRASHED"
INVALID_OUTPUT = "INVALID_OUTPUT"
RUNNER_ABORTED = "RUNNER_ABORTED"
# Falhas que deixam o processo num estado desconhecido: o container é destruído.
RESTART_STATUSES = {TIMEOUT, CRASHED, INVALID_OUTPUT}


class ArenaError(Exception):
    """Erro de uso ou kit inválido: o script para com uma mensagem clara."""


class SubmissionRejected(ArenaError):
    """Submissão recusada na validação, antes de qualquer execução."""

    def __init__(self, code: str, message: str):
        super().__init__(f"{code}: {message}")
        self.code = code


# --------------------------------------------------------------------------- #
# Casos de teste
# --------------------------------------------------------------------------- #

@dataclass(frozen=True)
class TestCase:
    name: str
    round: int
    steps: tuple
    origin: str  # "arquivo:linha", para mensagens de erro


def load_cases(path: Path) -> list[TestCase]:
    if not path.is_file():
        raise ArenaError(f"arquivo de testes não encontrado: {path}")
    cases = []
    text = path.read_bytes().decode("utf-8")
    for number, raw in enumerate(text.split("\n"), start=1):
        raw = raw.rstrip("\r")
        if not raw.strip():
            continue
        origin = f"{path.name}:{number}"
        try:
            obj = json.loads(raw)
        except json.JSONDecodeError as error:
            raise ArenaError(f"{origin}: JSON inválido ({error.msg})") from None
        cases.append(_parse_case(obj, origin))
    return cases


def _parse_case(obj, origin: str) -> TestCase:
    if not isinstance(obj, dict):
        raise ArenaError(f"{origin}: cada linha precisa ser um objeto JSON")
    name, number, steps = obj.get("name"), obj.get("round"), obj.get("steps")
    if not isinstance(name, str) or not name:
        raise ArenaError(f"{origin}: campo 'name' ausente ou vazio")
    if type(number) is not int:
        raise ArenaError(f"{origin}: campo 'round' precisa ser inteiro")
    if not isinstance(steps, list) or not steps:
        raise ArenaError(f"{origin}: campo 'steps' precisa ser uma lista não vazia")
    for index, step in enumerate(steps, start=1):
        if not (isinstance(step, dict) and isinstance(step.get("send"), dict)
                and isinstance(step.get("expect"), dict)):
            raise ArenaError(f"{origin}: step {index} precisa de 'send' e 'expect' (objetos)")
        send = step["send"]
        if not isinstance(send.get("op"), str):
            raise ArenaError(f"{origin}: step {index} sem 'op'")
        if "id" in send:
            raise ArenaError(f"{origin}: step {index} tem 'id'; o harness numera as mensagens")
        if send["op"] == "reset":
            raise ArenaError(f"{origin}: step {index} envia 'reset'; o harness já faz isso antes de cada caso")
    return TestCase(name, number, tuple(steps), origin)


def matches(expected, actual) -> bool:
    """Comparação da seção 8.3 / ADR 0019.

    Objeto: as chaves de `expected` existem e casam (extras são ignoradas).
    Lista: mesmo tamanho e ordem. Número: por valor (1 == 1.0). Resto: exato.
    """
    if isinstance(expected, dict):
        return isinstance(actual, dict) and all(
            key in actual and matches(value, actual[key]) for key, value in expected.items())
    if isinstance(expected, list):
        return (isinstance(actual, list) and len(actual) == len(expected)
                and all(matches(e, a) for e, a in zip(expected, actual)))
    # bool é subclasse de int em Python: trate antes dos números.
    if isinstance(expected, bool) or expected is None:
        return type(actual) is type(expected) and actual == expected
    if isinstance(expected, (int, float)):
        return isinstance(actual, (int, float)) and not isinstance(actual, bool) and actual == expected
    return isinstance(actual, str) and actual == expected


# --------------------------------------------------------------------------- #
# Processo do jogador
# --------------------------------------------------------------------------- #

_EOF = object()
_TOO_LONG = object()


class ProtocolFailure(Exception):
    def __init__(self, status: str, detail: str):
        super().__init__(detail)
        self.status = status
        self.detail = detail


class PlayerProcess:
    """Um processo do jogador, local ou dentro de um container.

    Duas armadilhas de pipes tratadas aqui (ADR 0018):
      - o stderr é drenado numa thread própria. Se ninguém lê, o buffer do pipe
        enche e o programa trava, gerando um TIMEOUT falso;
      - o stdout é lido com limite de tamanho por linha, para que um programa que
        imprime 100 MB não derrube o avaliador por falta de memória.
    """

    def __init__(self, command, cwd, env, max_output_bytes: int, container_name: str | None):
        self._container = container_name
        self._max_line = max_output_bytes
        self._lines: queue.Queue = queue.Queue()
        self._stderr = bytearray()
        self._stderr_lock = threading.Lock()
        self._next_id = 0
        try:
            self._proc = subprocess.Popen(
                command, cwd=cwd, env=env, bufsize=0,
                stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        except FileNotFoundError as error:
            raise ArenaError(f"não foi possível iniciar {command[0]!r}: {error}") from None
        threading.Thread(target=self._read_stdout, daemon=True).start()
        threading.Thread(target=self._drain_stderr, daemon=True).start()

    def _read_stdout(self):
        buffer = bytearray()
        stream = self._proc.stdout
        try:
            while True:
                chunk = stream.read(65536)
                if not chunk:
                    break
                buffer += chunk
                while (newline := buffer.find(b"\n")) >= 0:
                    line = bytes(buffer[:newline])
                    del buffer[:newline + 1]
                    if len(line) > self._max_line:
                        return self._overflow(stream)
                    self._lines.put(line)
                if len(buffer) > self._max_line:
                    return self._overflow(stream)
        except (OSError, ValueError):
            pass
        self._lines.put(_EOF)

    def _overflow(self, stream):
        """Sinaliza a linha grande demais e continua DRENANDO o stdout, descartando.

        Se pararmos de ler, o pipe enche e o escritor bloqueia. Com o Docker, o
        próprio `docker kill` chega a travar esperando esse stream.
        """
        self._lines.put(_TOO_LONG)
        try:
            while stream.read(65536):
                pass
        except (OSError, ValueError):
            pass

    def _drain_stderr(self):
        stream = self._proc.stderr
        try:
            while chunk := stream.read(65536):
                with self._stderr_lock:
                    room = STDERR_LIMIT_BYTES - len(self._stderr)
                    if room > 0:
                        self._stderr += chunk[:room]
        except (OSError, ValueError):
            pass

    def stderr_text(self) -> str:
        with self._stderr_lock:
            return self._stderr.decode("utf-8", errors="replace")

    def request(self, payload: dict, deadline: float) -> tuple[dict, dict]:
        self._next_id += 1
        message_id = self._next_id
        message = {"id": message_id, **payload}
        data = (json.dumps(message, ensure_ascii=False) + "\n").encode("utf-8")
        try:
            self._proc.stdin.write(data)
            self._proc.stdin.flush()
        except (OSError, ValueError):
            raise ProtocolFailure(CRASHED, "o processo encerrou antes de receber o comando") from None

        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise ProtocolFailure(TIMEOUT, "prazo esgotado")
        try:
            item = self._lines.get(timeout=remaining)
        except queue.Empty:
            raise ProtocolFailure(TIMEOUT, "sem resposta dentro do prazo") from None
        if item is _EOF:
            raise ProtocolFailure(CRASHED, "o processo encerrou (veja o stderr)")
        if item is _TOO_LONG:
            raise ProtocolFailure(INVALID_OUTPUT, f"linha maior que {self._max_line} bytes no stdout")

        text = item.rstrip(b"\r")
        if not text.strip():
            raise ProtocolFailure(INVALID_OUTPUT, "linha vazia no stdout")
        try:
            response = json.loads(text.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError):
            preview = text[:80].decode("utf-8", errors="replace")
            raise ProtocolFailure(INVALID_OUTPUT, f"saída não é JSON: {preview!r}") from None
        if not isinstance(response, dict):
            raise ProtocolFailure(INVALID_OUTPUT, "a resposta precisa ser um objeto JSON")
        response_id = response.get("id")
        if isinstance(response_id, bool) or response_id != message_id:
            raise ProtocolFailure(
                INVALID_OUTPUT, f"resposta com id {response_id!r}; esperado {message_id}")
        return message, response

    def kill(self):
        if self._container:
            # Matar o processo `docker run` NÃO para o container: é preciso docker kill.
            for command in (["docker", "kill", self._container], ["docker", "rm", "-f", self._container]):
                try:
                    subprocess.run(command, capture_output=True, timeout=15, check=False)
                    break
                except subprocess.TimeoutExpired:
                    continue
        try:
            self._proc.kill()
        except OSError:
            pass
        self._wait(10)

    def close(self):
        try:
            self._proc.stdin.close()  # EOF no stdin: o programa do kit encerra sozinho
        except OSError:
            pass
        if not self._wait(3):
            self.kill()

    def _wait(self, seconds: float) -> bool:
        try:
            self._proc.wait(timeout=seconds)
            return True
        except subprocess.TimeoutExpired:
            return False


@dataclass
class Launcher:
    """Sabe subir o programa do jogador: localmente ou num container isolado."""

    program_dir: Path
    limits: dict
    entrypoint: list
    docker: bool = False
    image: str = DEFAULT_DOCKER_IMAGE
    gvisor: bool = False

    def start(self) -> PlayerProcess:
        if not (self.program_dir / "main.py").is_file():
            raise ArenaError(f"main.py não encontrado em {self.program_dir}")
        max_output = self.limits["max_output_bytes"]
        if not self.docker:
            command = [sys.executable, *self.entrypoint[1:]]
            env = {**os.environ, **PYTHON_ENV}
            return PlayerProcess(command, self.program_dir, env, max_output, None)
        name = f"arena-local-{uuid.uuid4().hex[:12]}"
        return PlayerProcess(self._docker_command(name), None, None, max_output, name)

    def _docker_command(self, name: str) -> list[str]:
        memory = f"{self.limits['memory_mb']}m"
        command = ["docker", "run", "--rm", "-i"]
        if self.gvisor:
            command.append("--runtime=runsc")
        command += [
            "--network=none",
            "--read-only",
            "--tmpfs", "/tmp:rw,size=16m,noexec",
            f"--memory={memory}", f"--memory-swap={memory}",
            f"--cpus={self.limits['cpus']}",
            f"--pids-limit={self.limits['pids']}",
            "--cap-drop=ALL",
            "--security-opt=no-new-privileges",
            "--user=10001:10001",
            "--ulimit", "nofile=64:64",
            "-v", f"{self.program_dir.resolve()}:/app:ro",
            "-w", "/app",
            "--name", name,
            "--label", "arena.local=true",
        ]
        for key, value in PYTHON_ENV.items():
            command += ["-e", f"{key}={value}"]
        return command + [self.image, *self.entrypoint]

    def describe(self) -> str:
        if self.docker:
            runtime = "gVisor (runsc)" if self.gvisor else "runc, sem gVisor"
            return f"docker {self.image} [{runtime}]"
        return f"local, python {sys.version.split()[0]} (sem sandbox)"


def ensure_docker(image: str):
    info = subprocess.run(["docker", "info", "--format", "{{.ServerVersion}}"],
                          capture_output=True, text=True, check=False)
    if info.returncode != 0:
        raise ArenaError("Docker não está disponível. Abra o Docker Desktop e tente de novo.")
    inspect = subprocess.run(["docker", "image", "inspect", image], capture_output=True, check=False)
    if inspect.returncode != 0:
        print(f"Baixando a imagem {image} (só na primeira vez)...", file=sys.stderr)
        if subprocess.run(["docker", "pull", image], check=False).returncode != 0:
            raise ArenaError(f"não foi possível baixar a imagem {image}")


# --------------------------------------------------------------------------- #
# Execução dos casos
# --------------------------------------------------------------------------- #

@dataclass
class CaseResult:
    name: str
    round: int
    status: str
    duration_ms: int
    detail: str | None = None


def run_cases(cases: list[TestCase], launcher: Launcher) -> tuple[list[CaseResult], str]:
    """Roda os casos em ordem num único processo, reiniciando-o quando ele quebra.

    Regras da seção 8.3: reset antes de cada caso; o prazo `case_timeout_ms` vale
    para o caso inteiro; no máximo 3 reinícios, depois RUNNER_ABORTED; o tempo
    total (`total_timeout_ms`) corta o que sobrar.
    """
    limits = launcher.limits
    case_timeout = limits["case_timeout_ms"] / 1000
    startup_timeout = case_timeout + BOOT_ALLOWANCE_S["docker" if launcher.docker else "local"]
    total_deadline = time.monotonic() + limits["total_timeout_ms"] / 1000
    restarts_left = MAX_RESTARTS
    process: PlayerProcess | None = None
    abort_reason: str | None = None
    results: list[CaseResult] = []
    stderr_log: list[str] = []

    def discard_process():
        nonlocal process
        stderr_log.append(process.stderr_text())
        process.kill()
        process = None

    try:
        for case in cases:
            if abort_reason is None and time.monotonic() >= total_deadline:
                abort_reason = "tempo total da avaliação esgotado"
            if abort_reason:
                results.append(CaseResult(case.name, case.round, RUNNER_ABORTED, 0, abort_reason))
                continue

            started = time.monotonic()
            try:
                if process is None:
                    process = launcher.start()
                    # Aquecimento: a subida do processo/container não consome o prazo do caso.
                    _, response = process.request(
                        {"op": "reset"}, min(time.monotonic() + startup_timeout, total_deadline))
                    if not matches({"ok": True}, response):
                        raise ProtocolFailure(FAILED, 'o comando reset não respondeu {"ok": true}')
                    started = time.monotonic()
                status, detail = _run_case(process, case, min(started + case_timeout, total_deadline))
            except ProtocolFailure as failure:
                status, detail = failure.status, failure.detail

            duration_ms = int((time.monotonic() - started) * 1000)
            results.append(CaseResult(case.name, case.round, status, duration_ms, detail))

            if status in RESTART_STATUSES:
                discard_process()
                if time.monotonic() >= total_deadline:
                    abort_reason = "tempo total da avaliação esgotado"
                elif restarts_left == 0:
                    abort_reason = f"limite de {MAX_RESTARTS} reinícios atingido"
                else:
                    restarts_left -= 1
    finally:
        if process is not None:
            stderr_log.append(process.stderr_text())
            process.close()

    stderr = "".join(stderr_log)
    return results, stderr[:STDERR_LIMIT_BYTES]


def _run_case(process: PlayerProcess, case: TestCase, deadline: float) -> tuple[str, str | None]:
    _, response = process.request({"op": "reset"}, deadline)
    if not matches({"ok": True}, response):
        return FAILED, 'o comando reset não respondeu {"ok": true}'
    for index, step in enumerate(case.steps, start=1):
        try:
            sent, response = process.request(step["send"], deadline)
        except ProtocolFailure as failure:
            raise ProtocolFailure(failure.status, f"step {index}: {failure.detail}") from None
        if not matches(step["expect"], response):
            return FAILED, (f"step {index}\n"
                            f"    enviado:  {_compact(sent)}\n"
                            f"    esperado: {_compact(step['expect'])}\n"
                            f"    recebido: {_compact(response)}")
    return PASSED, None


def _compact(value) -> str:
    text = json.dumps(value, ensure_ascii=False)
    return text if len(text) <= 300 else text[:300] + "…"


# --------------------------------------------------------------------------- #
# Kit, submissão e pontuação
# --------------------------------------------------------------------------- #

@dataclass
class Kit:
    root: Path
    config: dict

    @property
    def limits(self) -> dict:
        return self.config["limits"]

    @property
    def entrypoint(self) -> list:
        return self.config["entrypoint"]

    @property
    def rounds(self) -> list[dict]:
        return self.config["rounds"]

    def round(self, number: int) -> dict:
        for item in self.rounds:
            if item["number"] == number:
                return item
        raise ArenaError(f"o kit não tem rodada {number}")

    def weight(self, number: int) -> Fraction:
        # Fraction a partir do TEXTO: 1.5 vira exatamente 3/2, sem ponto flutuante.
        return Fraction(str(self.round(number)["weight"]))

    def tests_file(self, kind: str, number: int) -> Path:
        return self.root / "tests" / kind / f"round-{number}.jsonl"

    def cases(self, kind: str, number: int) -> list[TestCase]:
        return load_cases(self.tests_file(kind, number))

    def hidden_up_to(self, number: int) -> list[TestCase]:
        """Avaliação cumulativa (seção 7.2): a rodada N usa os ocultos de 1..N."""
        self.round(number)
        return [case for n in range(1, number + 1) for case in self.cases("hidden", n)]

    def hidden_hash(self) -> str:
        return tree_sha256(self.root / "tests" / "hidden")


def load_kit(path: Path) -> Kit:
    try:
        import yaml
    except ImportError:
        raise ArenaError("para ler o kit.yaml instale o PyYAML: python -m pip install pyyaml") from None
    kit_file = path / "kit.yaml"
    if not kit_file.is_file():
        raise ArenaError(f"kit.yaml não encontrado em {path}")
    config = yaml.safe_load(kit_file.read_text(encoding="utf-8"))
    if not isinstance(config, dict):
        raise ArenaError("kit.yaml inválido")

    missing = [key for key in ("id", "version", "title", "language", "runtime_image",
                               "entrypoint", "limits", "rounds") if key not in config]
    if missing:
        raise ArenaError(f"kit.yaml sem os campos: {', '.join(missing)}")
    entrypoint = config["entrypoint"]
    if not (isinstance(entrypoint, list) and entrypoint and all(isinstance(x, str) for x in entrypoint)):
        raise ArenaError("kit.yaml: 'entrypoint' precisa ser uma lista de strings")
    missing_limits = [key for key in DEFAULT_LIMITS if key not in (config["limits"] or {})]
    if missing_limits:
        raise ArenaError(f"kit.yaml: limits sem {', '.join(missing_limits)}")
    rounds = config["rounds"]
    if not isinstance(rounds, list) or not rounds:
        raise ArenaError("kit.yaml: 'rounds' precisa ser uma lista não vazia")
    for expected_number, item in enumerate(rounds, start=1):
        if item.get("number") != expected_number:
            raise ArenaError(f"kit.yaml: rodadas precisam ser numeradas 1..N em ordem (achei {item.get('number')!r})")
        if Fraction(str(item.get("weight", 0))) <= 0:
            raise ArenaError(f"kit.yaml: rodada {expected_number} precisa de weight > 0")
    return Kit(path, config)


def tree_sha256(root: Path) -> str:
    """Hash estável de uma pasta: caminho relativo + conteúdo, em ordem fixa."""
    digest = hashlib.sha256()
    files = sorted((p for p in root.rglob("*") if p.is_file() and "__pycache__" not in p.parts),
                   key=lambda p: p.relative_to(root).as_posix())
    for file in files:
        relative = file.relative_to(root).as_posix().encode("utf-8")
        content = file.read_bytes()
        digest.update(f"{len(relative)}:".encode() + relative + f"{len(content)}:".encode() + content)
    return digest.hexdigest()


def extract_submission(zip_path: Path, limits: dict, destination: Path) -> str:
    """Valida o zip (seção 11.3 + ADR 0018) e extrai. Retorna o sha256 do zip."""
    raw = zip_path.read_bytes()
    if len(raw) > limits["max_submission_bytes"]:
        raise SubmissionRejected("TOO_LARGE", f"zip com {len(raw)} bytes; limite {limits['max_submission_bytes']}")
    sha256 = hashlib.sha256(raw).hexdigest()
    try:
        archive = zipfile.ZipFile(io.BytesIO(raw))
        infos = archive.infolist()
    except zipfile.BadZipFile:
        raise SubmissionRejected("INVALID_ZIP", "o arquivo não é um zip válido") from None

    entries = []
    seen = set()
    for info in infos:
        name = info.filename
        if "\\" in name:
            raise SubmissionRejected("INVALID_PATH", f"caminho com '\\': {name}")
        if name.endswith("/"):
            continue  # entrada de diretório
        if (info.external_attr >> 16) & 0o170000 == stat.S_IFLNK:
            raise SubmissionRejected("SYMLINK", f"links simbólicos não são permitidos: {name}")
        path = PurePosixPath(name)
        if path.is_absolute() or ".." in path.parts or (path.parts and ":" in path.parts[0]):
            raise SubmissionRejected("INVALID_PATH", f"caminho não permitido: {name}")
        if name in seen:
            raise SubmissionRejected("DUPLICATE_ENTRY", f"entrada repetida: {name}")
        seen.add(name)
        entries.append((info, path))
    if not entries:
        raise SubmissionRejected("EMPTY", "o zip está vazio")

    # Normalização: aceita main.py na raiz OU dentro de uma única pasta raiz.
    if not any(path == PurePosixPath("main.py") for _, path in entries):
        tops = {path.parts[0] for _, path in entries}
        nested = all(len(path.parts) > 1 for _, path in entries)
        if len(tops) == 1 and nested and any(path.parts[1:] == ("main.py",) for _, path in entries):
            entries = [(info, PurePosixPath(*path.parts[1:])) for info, path in entries]
        else:
            raise SubmissionRejected("MISSING_MAIN", "main.py precisa estar na raiz do zip (ou numa única pasta raiz)")

    if len(entries) > limits["max_files"]:
        raise SubmissionRejected("TOO_MANY_FILES", f"{len(entries)} arquivos; limite {limits['max_files']}")
    allowed = {ext.lower() for ext in limits["allowed_extensions"]}
    for _, path in entries:
        if path.suffix.lower() not in allowed:
            hint = " (apague a pasta __pycache__ antes de compactar)" if "__pycache__" in path.parts else ""
            raise SubmissionRejected("EXTENSION_NOT_ALLOWED", f"{path}{hint}")

    total = 0
    for info, path in entries:
        target = destination.joinpath(*path.parts)
        target.parent.mkdir(parents=True, exist_ok=True)
        try:
            with archive.open(info) as source:
                # Lê no máximo o que falta para o limite + 1: zip bomb não chega a encher a memória.
                data = source.read(MAX_UNCOMPRESSED_BYTES - total + 1)
        except (zipfile.BadZipFile, RuntimeError, NotImplementedError):
            raise SubmissionRejected("INVALID_ZIP", f"não foi possível ler {path}") from None
        total += len(data)
        if total > MAX_UNCOMPRESSED_BYTES:
            raise SubmissionRejected("UNCOMPRESSED_TOO_LARGE", f"mais de {MAX_UNCOMPRESSED_BYTES} bytes descompactados")
        target.write_bytes(data)
    return sha256


class PreparedProgram:
    """Pasta pronta para rodar. Zips são validados e extraídos numa pasta temporária."""

    def __init__(self, source: Path, limits: dict):
        self.source = source
        self.limits = limits
        self._temp: Path | None = None

    def __enter__(self) -> tuple[Path, str]:
        if self.source.is_dir():
            if not (self.source / "main.py").is_file():
                raise SubmissionRejected("MISSING_MAIN", f"main.py não encontrado em {self.source}")
            return self.source, tree_sha256(self.source)
        if self.source.suffix.lower() == ".zip" and self.source.is_file():
            self._temp = Path(tempfile.mkdtemp(prefix="arena-job-"))
            sha256 = extract_submission(self.source, self.limits, self._temp)
            return self._temp, sha256
        raise ArenaError(f"--program precisa ser uma pasta ou um .zip: {self.source}")

    def __exit__(self, *exc):
        if self._temp is not None:
            shutil.rmtree(self._temp, ignore_errors=True)  # apagado com sucesso ou falha


def round_points(weight: Fraction, passed: int, total: int) -> Fraction:
    """Seção 10.1, com aritmética exata. Arredondar só no final."""
    if total == 0:
        return Fraction(0)
    return 100 * weight * Fraction(passed, total)


def round_half_up(value: Fraction) -> str:
    """Arredonda para 2 casas com HALF_UP (valores >= 0)."""
    cents = value * 100
    rounded = (cents + Fraction(1, 2)).__floor__()
    return f"{rounded // 100}.{rounded % 100:02d}"


# --------------------------------------------------------------------------- #
# Comandos
# --------------------------------------------------------------------------- #

def _launcher(args, program_dir: Path, limits: dict, entrypoint: list) -> Launcher:
    docker = getattr(args, "docker", False)
    launcher = Launcher(program_dir, limits, entrypoint, docker=docker,
                        image=getattr(args, "image", DEFAULT_DOCKER_IMAGE),
                        gvisor=getattr(args, "gvisor", False))
    if docker:
        ensure_docker(launcher.image)
        if not launcher.gvisor:
            print("aviso: container com runtime padrão (runc), SEM gVisor. Serve para o piloto; "
                  "não serve para produção.", file=sys.stderr)
    return launcher


def _print_results(results: list[CaseResult], show_detail: bool):
    width = max((len(r.name) for r in results), default=10)
    for result in results:
        print(f"  {result.status:<15} {result.name:<{width}}  r{result.round}  {result.duration_ms:>5} ms")
        if show_detail and result.detail and result.status != PASSED:
            for line in result.detail.splitlines():
                print(f"      {line}")


def cmd_run(args) -> int:
    kit = load_kit(Path(args.kit)) if args.kit else None
    limits = dict(kit.limits if kit else DEFAULT_LIMITS)
    if args.case_timeout_ms:
        limits["case_timeout_ms"] = args.case_timeout_ms
    entrypoint = kit.entrypoint if kit else DEFAULT_ENTRYPOINT
    cases = [case for file in args.tests for case in load_cases(Path(file))]

    with PreparedProgram(Path(args.program), limits) as (program_dir, _):
        launcher = _launcher(args, program_dir, limits, entrypoint)
        results, stderr = run_cases(cases, launcher)

    passed = sum(r.status == PASSED for r in results)
    print(f"\nTestes públicos: {passed}/{len(results)} aprovados ({launcher.describe()})\n")
    _print_results(results, show_detail=True)
    if stderr.strip():
        print("\n--- stderr do seu programa ---")
        print(stderr[-4000:])
    return 0 if passed == len(results) else 1


def _evaluate(kit: Kit, number: int, program: Path, args) -> dict:
    with PreparedProgram(program, kit.limits) as (program_dir, submission_sha):
        launcher = _launcher(args, program_dir, kit.limits, kit.entrypoint)
        results, stderr = run_cases(kit.hidden_up_to(number), launcher)
    passed = sum(r.status == PASSED for r in results)
    return {
        "round": number,
        "results": results,
        "passed": passed,
        "total": len(results),
        "points": round_points(kit.weight(number), passed, len(results)),
        "stderr": stderr,
        "submission_sha256": submission_sha,
        "runtime": launcher.describe(),
    }


def _print_metadata(kit: Kit, evaluation: dict):
    print(f"  kit: {kit.config['id']} {kit.config['version']} | harness: {HARNESS_VERSION}")
    print(f"  hidden_tests_hash: {kit.hidden_hash()}")
    print(f"  submission_sha256: {evaluation['submission_sha256']}")
    print(f"  runtime: {evaluation['runtime']}")


def cmd_evaluate(args) -> int:
    kit = load_kit(Path(args.kit))
    evaluation = _evaluate(kit, args.round, Path(args.program), args)
    print(f"\nRodada {args.round} — testes ocultos das rodadas 1..{args.round}\n")
    # Seção 11.5: para o jogador, só o NOME do caso e o tipo de falha. Nada de esperado/recebido.
    _print_results(evaluation["results"], show_detail=False)
    print(f"\n  Aprovados: {evaluation['passed']}/{evaluation['total']}")
    print(f"  Pontos da rodada {args.round}: {round_half_up(evaluation['points'])} "
          f"(peso {kit.round(args.round)['weight']})")
    _print_metadata(kit, evaluation)
    if args.show_stderr and evaluation["stderr"].strip():
        print("\n--- stderr (uso do organizador) ---")
        print(evaluation["stderr"][-4000:])
    return 0


def cmd_score(args) -> int:
    kit = load_kit(Path(args.kit))
    programs = {1: args.round1, 2: args.round2, 3: args.round3}
    total = Fraction(0)
    maximum = Fraction(0)
    print()
    for item in kit.rounds:
        number = item["number"]
        maximum += round_points(kit.weight(number), 1, 1)
        program = programs.get(number)
        if program is None:
            print(f"  Rodada {number}: sem submissão válida → 0.00")
            continue
        evaluation = _evaluate(kit, number, Path(program), args)
        total += evaluation["points"]
        print(f"  Rodada {number}: {evaluation['passed']}/{evaluation['total']} → "
              f"{round_half_up(evaluation['points'])}")
    print(f"\n  Pontuação final: {round_half_up(total)} / {round_half_up(maximum)}")
    return 0


def cmd_validate(args) -> int:
    kit = load_kit(Path(args.kit))
    limits, root = kit.limits, kit.root
    problems: list[str] = []
    numbers = [item["number"] for item in kit.rounds]
    print(f"\nValidando o kit {kit.config['id']} {kit.config['version']}\n")

    for relative in ["starter/main.py", "reference/main.py",
                     *[f"spec/round-{n}.md" for n in numbers]]:
        if not (root / relative).is_file():
            problems.append(f"arquivo ausente: {relative}")

    public = {n: kit.cases("public", n) for n in numbers}
    hidden = {n: kit.cases("hidden", n) for n in numbers}
    for kind, groups in (("public", public), ("hidden", hidden)):
        for number, cases in groups.items():
            for case in cases:
                if case.round != number:
                    problems.append(f"{case.origin}: round={case.round}, mas está no arquivo da rodada {number}")
    names = Counter(case.name for groups in (public, hidden) for cases in groups.values() for case in cases)
    problems += [f"nome de caso repetido: {name}" for name, count in names.items() if count > 1]
    for number in numbers:
        print(f"  rodada {number}: {len(public[number])} públicos, {len(hidden[number])} ocultos")

    # 1. reference passa em 100% dos ocultos, com folga de tempo e de forma determinística.
    reference = Launcher(root / "reference", limits, kit.entrypoint)
    all_hidden = kit.hidden_up_to(numbers[-1])
    runs = [run_cases(all_hidden, reference)[0] for _ in range(3)]
    budget_ms = limits["case_timeout_ms"] * REFERENCE_TIME_BUDGET
    for result in runs[0]:
        if result.status != PASSED:
            problems.append(f"reference falha em {result.name}: {result.status}\n      {result.detail}")
        elif result.duration_ms > budget_ms:
            problems.append(f"reference lenta em {result.name}: {result.duration_ms} ms > {float(budget_ms):.0f} ms")
    signatures = [[(r.name, r.status) for r in run] for run in runs]
    if any(signature != signatures[0] for signature in signatures):
        problems.append("reference NÃO é determinística: resultados diferentes em 3 execuções")
    reference_public, _ = run_cases([c for n in numbers for c in public[n]], reference)
    problems += [f"reference falha no teste público {r.name}: {r.status}"
                 for r in reference_public if r.status != PASSED]
    print(f"  reference: {sum(r.status == PASSED for r in runs[0])}/{len(all_hidden)} ocultos, "
          f"mais lento {max(r.duration_ms for r in runs[0])} ms (limite {float(budget_ms):.0f} ms)")

    # 2. cada caso oculto NOVO de cada rodada falha no starter.
    starter = Launcher(root / "starter", limits, kit.entrypoint)
    for number in numbers:
        results, _ = run_cases(hidden[number], starter)
        problems += [f"caso novo da rodada {number} passa no starter: {r.name}"
                     for r in results if r.status == PASSED]

    # 3. pontuação esperada do starter (documentada no README do kit).
    starter_total = Fraction(0)
    for number in numbers:
        results, _ = run_cases(kit.hidden_up_to(number), starter)
        starter_total += round_points(kit.weight(number), sum(r.status == PASSED for r in results), len(results))
    maximum = sum(round_points(kit.weight(n), 1, 1) for n in numbers)
    print(f"  starter: {round_half_up(starter_total)} / {round_half_up(maximum)} pontos")
    print(f"  hidden_tests_hash: {kit.hidden_hash()}")

    if problems:
        print(f"\n{len(problems)} problema(s):")
        for problem in problems:
            print(f"  - {problem}")
        return 1
    print("\nKit válido.")
    return 0


def main(argv=None) -> int:
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding="utf-8", errors="replace")
        except (AttributeError, ValueError):
            pass

    parser = argparse.ArgumentParser(prog="arena_local", description="Avaliador local do Shipfight (Etapa 0).")
    sub = parser.add_subparsers(dest="command", required=True)

    def add_docker_options(p, required_choice: bool):
        group = p.add_mutually_exclusive_group(required=required_choice)
        group.add_argument("--docker", action="store_true",
                           help="roda o programa num container sem rede e com limites")
        if required_choice:
            group.add_argument("--trusted", action="store_true",
                               help="roda localmente: só para código seu ou do kit")
        p.add_argument("--image", default=DEFAULT_DOCKER_IMAGE, help="imagem do container")
        p.add_argument("--gvisor", action="store_true", help="usa --runtime=runsc (Linux com gVisor)")

    p = sub.add_parser("run", help="roda testes públicos e mostra o diff das falhas")
    p.add_argument("--program", required=True, help="pasta (ou .zip) com o main.py")
    p.add_argument("--tests", required=True, nargs="+", help="um ou mais arquivos .jsonl")
    p.add_argument("--kit", help="pasta do kit (para usar os limites do kit.yaml)")
    p.add_argument("--case-timeout-ms", type=int, help="sobrescreve o timeout por caso")
    add_docker_options(p, required_choice=False)
    p.set_defaults(func=cmd_run)

    p = sub.add_parser("evaluate", help="roda os testes ocultos de uma rodada (cumulativo)")
    p.add_argument("--kit", required=True)
    p.add_argument("--round", required=True, type=int)
    p.add_argument("--program", required=True, help="pasta ou .zip da submissão")
    p.add_argument("--show-stderr", action="store_true", help="mostra o stderr (só para o organizador)")
    add_docker_options(p, required_choice=True)
    p.set_defaults(func=cmd_evaluate)

    p = sub.add_parser("score", help="pontuação de uma partida (uma submissão por rodada)")
    p.add_argument("--kit", required=True)
    for number in (1, 2, 3):
        p.add_argument(f"--round{number}", help=f"submissão da rodada {number} (pasta ou .zip)")
    add_docker_options(p, required_choice=True)
    p.set_defaults(func=cmd_score)

    p = sub.add_parser("validate", help="valida o kit")
    p.add_argument("--kit", required=True)
    p.set_defaults(func=cmd_validate)

    args = parser.parse_args(argv)
    try:
        return args.func(args)
    except SubmissionRejected as error:
        print(f"submissão rejeitada: {error}", file=sys.stderr)
        return 3
    except ArenaError as error:
        print(f"erro: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
